// CrossStudio 1.1 fill search. Original project code; it shares no code with the Crosshare solver
// and is not used by the frozen Standard path, whose requests still run through WitnessFinder.
//
// The search is an exact constraint search over word slots with typed-array domains:
//   - every open square keeps the set of letters still possible there, and every slot the set of
//     words still possible; changing one narrows the other until nothing more follows;
//   - the slot with the fewest words relative to how often it has caused dead ends is filled next
//     (dom/wdeg), with words tried in an order that weighs crossing flexibility, word quality and
//     letters the fill still lacks;
//   - when every word tried for a slot fails, the search returns to the most recent earlier choice
//     that contributed to those failures (conflict-directed backjumping), not merely the last one;
//   - a run that stalls restarts with a new order.
// Requirements are constraints of the search itself, not a repair applied afterwards:
//   - pangram: a letter no remaining square can hold ends a branch, and a letter only one square
//     can hold is placed there; optional seeds place the rarest letters first where the lists give
//     them the most room;
//   - repeats: a word that shares a clear word family with an answer already in the grid is not
//     chosen, and a forced answer that would repeat one ends the branch.
// Proof: ordinary runs try a bounded number of words per slot and may use seeds, so their failure
// proves nothing. Only a complete run (no seeds, every word, chronological backtracking) that ends
// without a fill is reported as proof that none exists.
const Fill2=(()=>{
  const ALL26=0x3ffffff;
  const e0=(search,a)=>search.posStart[a+1]-search.posStart[a];
  const pop32=v=>{v-=(v>>>1)&0x55555555;v=(v&0x33333333)+((v>>>2)&0x33333333);return(((v+(v>>>4))&0x0F0F0F0F)*0x01010101)>>>24;};

  // Words of one length: letters, per position and letter bitsets, and a 0-100 quality value.
  // Words are ordered by quality (best first), so low indexes are the better words.
  class Lexicon {
    constructor(entries){
      const groups=new Map();
      for(const [word,quality] of entries){const n=word.length;if(!groups.has(n))groups.set(n,[]);groups.get(n).push([word,quality|0]);}
      this.byLen=new Map();this.size=0;
      for(const [L,list] of groups){this.byLen.set(L,Lexicon.build(L,list));this.size+=list.length;}
    }
    // The tables for one word length: words by value (highest first), and for each position and
    // letter the set of words that have it there.
    static build(L,list){
      list.sort((x,y)=>y[1]-x[1]||(x[0]<y[0]?-1:x[0]>y[0]?1:0));
      const n=list.length,W=(n+31)>>>5;
      const words=new Array(n),quality=new Uint8Array(n),letters=new Uint8Array(n*L),masks=new Uint32Array(L*26*W),index=new Map(),letterSet=new Int32Array(n);
      for(let i=0;i<n;i++){
        const w=list[i][0];words[i]=w;quality[i]=Math.max(0,Math.min(100,list[i][1]));index.set(w,i);
        let set=0;
        for(let p=0;p<L;p++){const c=w.charCodeAt(p)-65;letters[i*L+p]=c;masks[(p*26+c)*W+(i>>>5)]|=1<<(i&31);set|=1<<c;}
        letterSet[i]=set;
      }
      const full=new Uint32Array(W);for(let i=0;i<n;i++)full[i>>>5]|=1<<(i&31);
      return {L,n,W,words,quality,letters,masks,index,full,letterSet};
    }
    // This lexicon plus a few more words, for one request (a required word outside the wordlist).
    // Only the lengths that gain a word are rebuilt; the rest are shared.
    withExtra(entries){
      const add=entries.filter(e=>/^[A-Z]+$/.test(e[0])&&!this.has(e[0]));
      if(!add.length)return this;
      const out=Object.create(Lexicon.prototype);out.byLen=new Map(this.byLen);out.size=this.size;
      const groups=new Map();
      for(const [word,quality] of add){if(!groups.has(word.length))groups.set(word.length,new Map());groups.get(word.length).set(word,quality|0);}
      for(const [L,extra] of groups){
        const d=this.byLen.get(L),list=Array.from(extra.entries());
        if(d)for(let i=0;i<d.n;i++)list.push([d.words[i],d.quality[i]]);
        out.byLen.set(L,Lexicon.build(L,list));out.size+=extra.size;
      }
      return out;
    }
    get(L){return this.byLen.get(L)||null;}
    has(word){const d=this.byLen.get(word.length);return !!d&&d.index.has(word);}
    qualityOf(word){const d=this.byLen.get(word.length);if(!d)return null;const i=d.index.get(word);return i===undefined?null:d.quality[i];}
  }

  // Luby restart sequence: 1,1,2,1,1,2,4,...
  function luby(i){let k=1;while((1<<k)-1<i)k++;while(i!==(1<<k)-1){i-=(1<<(k-1))-1;k=1;while((1<<k)-1<i)k++;}return 1<<(k-1);}

  // Propagation work (word-list chunks read) between two looks at the clock inside a step.
  const WORK_SLICE=20000;

  class FillSearch {
    // cells: '.' block, ' ' open, otherwise a fixed token (one letter, or a rebus of several).
    // slots: slotsFor() output. opts:
    //   random        seeded generator
    //   needLetters   26-bit mask of letters every fill must contain (0 for no pangram constraint)
    //   wantLetters   letters to favour and seed without making them a requirement
    //   keysOf        word -> iterable of clear repeat-family keys, or null to check exact repeats only
    //   allowed       Set of words and family keys the constructor allowed to repeat
    //   seedLetters   letters to place first, rarest first (a heuristic; '' for none)
    //   homes         Map letter -> [[square, room], ...] from a home ranking (startHomes), best
    //                 first: where to place a seed letter. Without it seeds go by crossing counts.
    //   qualityWeight weight of word quality in the candidate order
    //   letterBonus   candidate-order bonus per letter the fill still lacks
    //   warm          a previous fill, used only as the first word tried in each slot
    //   avoid         Set of words the search may not choose
    //   restartBase   backtracks before the first restart
    //   cap           words tried per slot in an ordinary run
    //   complete      true: one complete run only (every word, no seeds), able to end in a proof
    //   domainLimit   Map slot index -> Uint32Array bitset the slot's words must come from
    //   required      [{word, slots:[slot indexes]}]: each word must fill one of its slots
    //   accept        (solution, search) -> false to reject a complete fill and keep searching
    constructor(lex,width,height,cells,slots,opts={}){
      this.lex=lex;this.width=width;this.height=height;this.cells=cells;this.slots=slots;this.opts=opts;
      this.random=opts.random||Math.random;
      this.need=opts.needLetters|0;this.want=(opts.wantLetters|0)|this.need;this.keysOf=opts.keysOf||null;this.allowed=opts.allowed||new Set();
      this.avoid=opts.avoid||null;
      this.qualityWeight=opts.qualityWeight===undefined?0.12:opts.qualityWeight;
      this.letterBonus=opts.letterBonus===undefined?2.5:opts.letterBonus;
      this.cap=opts.cap||8;this.tryLimit=opts.tryLimit||8;this.restartBase=opts.restartBase||40;this.completeOnly=opts.complete===true;
      this.seedPlan=String(opts.seedLetters||'');
      this.scarce=opts.scarce===undefined?0:Number(opts.scarce);this.bonusBuf=new Float64Array(26);
      this.proofEvery=opts.proofEvery|0;this.lastDead=-1;this.probes=0;this.probeJumps=0;
      this.lookahead=opts.lookahead|0;this.lookaheadMin=opts.lookaheadMin||2;this.lookaheadQuality=opts.lookaheadQuality===undefined?1:opts.lookaheadQuality;this.inLookahead=false;this.lookaheadDead=0;
      this.useProbe=opts.probe===true;this.useLast=opts.lastConflict===true;
      this.slotOrder=opts.slotOrder|0;this.degreePower=opts.degreePower===undefined?1:opts.degreePower;
      this.kind='fill2';this.completed=false;this.solution=null;this.exhausted=false;this.proof=false;
      this.nodes=0;this.backtracks=0;this.restarts=0;this.candidateVisits=0;this.jumps=0;this.failReason=null;
      // Propagation work done, in word-list chunks read. step() looks at the clock after a fixed
      // amount of it, so the time between two looks does not grow with the size of the word lists.
      this.work=0;
      this.build();
    }

    build(){
      const {slots,cells,lex}=this;const S=slots.length,N=cells.length;
      this.S=S;
      this.cellMask=new Int32Array(N);
      let fixedLetters=0;
      for(let i=0;i<N;i++){
        const t=cells[i];this.cellMask[i]=t==='.'?0:t===' '?ALL26:t.length===1?1<<(t.charCodeAt(0)-65):0;
        // Letters supplied by fixed tokens (a rebus token counts every letter it holds).
        if(t!=='.'&&t!==' ')for(let k=0;k<t.length;k++)fixedLetters|=1<<(t.charCodeAt(k)-65);
      }
      this.fixedLetters=fixedLetters;
      this.len=new Int32Array(S);this.data=new Array(S);this.W=new Int32Array(S);this.domOff=new Int32Array(S);
      this.fixed=new Uint8Array(S);this.fixedWord=new Array(S).fill(null);
      this.posStart=new Int32Array(S+1);
      const posCell=[],posOff=[],posCross=[],posCrossOff=[];
      const cellRefs=new Map();
      let total=0,maxW=1;
      for(let a=0;a<S;a++){
        const s=slots[a],L=s.expandedLength||s.cells.length;
        this.len[a]=L;const d=lex.get(L);this.data[a]=d;
        const pattern=s.cells.map(i=>cells[i]).join('');
        if(!pattern.includes(' ')){this.fixed[a]=1;this.fixedWord[a]=pattern;}
        this.W[a]=d?d.W:1;this.domOff[a]=total;total+=this.W[a];if(this.W[a]>maxW)maxW=this.W[a];
        this.posStart[a]=posCell.length;
        s.cells.forEach((cell,p)=>{
          if(cells[cell]!==' ')return;
          const off=s.offsets?s.offsets[p]:p;
          posCell.push(cell);posOff.push(off);posCross.push(-1);posCrossOff.push(-1);
          if(!cellRefs.has(cell))cellRefs.set(cell,[]);
          cellRefs.get(cell).push([a,off,posCell.length-1]);
        });
      }
      this.posStart[S]=posCell.length;
      for(const refs of cellRefs.values())if(refs.length===2){
        const [[a,oa,ka],[b,ob,kb]]=refs;
        posCross[ka]=b;posCrossOff[ka]=ob;posCross[kb]=a;posCrossOff[kb]=oa;
      }
      this.posCell=Int32Array.from(posCell);this.posOff=Int32Array.from(posOff);
      this.posCross=Int32Array.from(posCross);this.posCrossOff=Int32Array.from(posCrossOff);
      // The two slots through each open square, for seeding and the pangram constraint.
      this.cellSlotA=new Int32Array(N).fill(-1);this.cellOffA=new Int32Array(N);this.cellSlotB=new Int32Array(N).fill(-1);this.cellOffB=new Int32Array(N);
      for(const [cell,refs] of cellRefs){this.cellSlotA[cell]=refs[0][0];this.cellOffA[cell]=refs[0][1];if(refs[1]){this.cellSlotB[cell]=refs[1][0];this.cellOffB[cell]=refs[1][1];}}
      this.openCells=Int32Array.from(cellRefs.keys());
      this.dom=new Uint32Array(total);this.cnt=new Int32Array(S);this.assigned=new Uint8Array(S);
      this.weight=new Float64Array(S).fill(1);
      // Reasons: for each slot, the decision depths whose choices narrowed it (a bitset over depth).
      this.R=((S+40)>>>5)+1;this.reason=new Uint32Array(S*this.R);this.conflict=new Uint32Array(this.R);this.depth=-1;
      // Active chunks: for each slot, the indexes of the 32-word chunks that still hold a word,
      // kept as a sparse set so work follows the words left, not the size of the word list.
      this.act=new Int32Array(total);this.actN=new Int32Array(S);
      // Trail: per slot and level its counters and reasons; per changed chunk its old value.
      this.save=new Uint32Array(Math.max(4096,S*(this.R+3)*8));this.saveTop=0;
      this.tSlot=[];this.tOff=[];
      this.wIdx=new Int32Array(1<<14);this.wVal=new Uint32Array(1<<14);this.wTop=0;
      this.tCell=[];this.tMask=[];this.tKeys=[];
      this.stamp=new Int32Array(S).fill(-1);this.cellStamp=new Int32Array(N).fill(-1);this.level=0;
      // Slots waiting to be revised. The one with the fewest words is taken first: a slot about
      // to run out is found before work is spent on slots with thousands of words.
      this.queue=new Int32Array(S+1);this.inQueue=new Uint8Array(S);this.qSize=0;
      this.activeKeys=new Map();this.usedWords=new Map();
      // The answer that holds each word and each family key in use (answers settled by the
      // search only; a fixed answer depends on no decision), so a repeat can be blamed on the
      // decisions that put that answer there instead of on every decision.
      this.wordOwner=new Map();this.keyOwner=new Map();
      this.scratch=new Int32Array(64);this.tmp=new Uint32Array(maxW);
      // Per (slot, offset, letter) crossing counts, valid for the slot's current domain version.
      this.version=new Int32Array(S).fill(1);this.ccVer=new Int32Array(S*32*26);this.ccVal=new Int32Array(S*32*26);
      this.res=new Int32Array(S*32*26);
      this.infeasible=false;
      for(let a=0;a<S;a++){
        if(this.fixed[a]){this.cnt[a]=1;this.assigned[a]=1;continue;}
        const d=this.data[a];
        if(!d){this.cnt[a]=0;this.infeasible=true;this.failReason={type:'no_words',slot:a};continue;}
        const off=this.domOff[a],W=d.W;
        this.dom.set(d.full,off);
        const limit=this.opts.domainLimit&&this.opts.domainLimit.get(a);
        if(limit)for(let k=0;k<W;k++)this.dom[off+k]&=limit[k];
        const s=slots[a];
        s.cells.forEach((cell,p)=>{
          const t=cells[cell];if(t===' ')return;
          const o=s.offsets?s.offsets[p]:p;
          for(let j=0;j<t.length;j++){const m=((o+j)*26+(t.charCodeAt(j)-65))*W;for(let k=0;k<W;k++)this.dom[off+k]&=d.masks[m+k];}
        });
        if(this.avoid&&this.avoid.size)for(const w of this.avoid){if(w.length!==this.len[a])continue;const id=d.index.get(w);if(id!==undefined)this.dom[off+(id>>>5)]&=~(1<<(id&31));}
        {let m=0;for(let w=0;w<W;w++)if(this.dom[off+w])this.act[off+m++]=w;this.actN[a]=m;}
        this.cnt[a]=this.count(a);
        if(this.cnt[a]===0&&!this.infeasible){this.infeasible=true;this.failReason={type:'no_candidates',slot:a};}
      }
      // Fixed answers: no other slot may repeat them, and their families are in use.
      for(let a=0;a<S;a++)if(this.fixed[a])this.noteFixed(a);
      this.required=(this.opts.required||[]).map(r=>({word:r.word,slots:r.slots.slice()}));
      this.rootReady=false;this.frames=[];this.restartLimit=0;this.runBacktracks=0;this.descend=true;
      // Phase memory: the word each slot last held (and held in the fullest partial fill so far).
      // A restart tries those words first, so it keeps what worked and reorders the rest.
      this.phase=new Int32Array(S).fill(-1);this.bestPhase=new Int32Array(S).fill(-1);this.bestDepth=0;
      this.usePhase=this.opts.phase|0;this.diverse=this.opts.diverse|0;
      this.warmIds=null;
      if(this.opts.warm&&this.opts.warm.length===cells.length){
        this.warmIds=new Int32Array(S).fill(-1);
        for(let a=0;a<S;a++){if(this.fixed[a]||!this.data[a])continue;const w=slots[a].cells.map(i=>this.opts.warm[i]).join('');const id=this.data[a].index.get(w);if(id!==undefined)this.warmIds[a]=id;}
      }
    }

    count(a){
      const dom=this.dom,off=this.domOff[a],act=this.act,m=this.actN[a];let n=0;
      for(let i=0;i<m;i++){let v=dom[off+act[off+i]];if(v){v-=(v>>>1)&0x55555555;v=(v&0x33333333)+((v>>>2)&0x33333333);n+=(((v+(v>>>4))&0x0F0F0F0F)*0x01010101)>>>24;}}
      return n;
    }
    // The slot's remaining word ids, written to out (grown as needed); returns [array, count].
    listIds(a){
      const dom=this.dom,off=this.domOff[a],act=this.act,m=this.actN[a];
      if(this.scratch.length<this.cnt[a])this.scratch=new Int32Array(this.cnt[a]*2);
      const ids=this.scratch;let n=0;
      for(let i=0;i<m;i++){const w=act[off+i];let v=dom[off+w];while(v){ids[n++]=w*32+31-Math.clz32(v&-v);v&=v-1;}}
      return n;
    }
    trail(index,old){
      if(this.wTop===this.wIdx.length){const i=new Int32Array(this.wTop*2);i.set(this.wIdx);this.wIdx=i;const v=new Uint32Array(this.wTop*2);v.set(this.wVal);this.wVal=v;}
      this.wIdx[this.wTop]=index;this.wVal[this.wTop++]=old;
    }
    hasBit(a,id){return (this.dom[this.domOff[a]+(id>>>5)]>>>(id&31))&1;}
    singleId(a){const off=this.domOff[a],m=this.actN[a],act=this.act;for(let i=0;i<m;i++){const w=act[off+i],v=this.dom[off+w];if(v)return w*32+31-Math.clz32(v&-v);}return -1;}
    wordOf(a){return this.fixed[a]?this.fixedWord[a]:this.data[a].words[this.singleId(a)];}

    noteFixed(a){
      const w=this.fixedWord[a];
      this.usedWords.set(w,(this.usedWords.get(w)||0)+1);
      for(let b=0;b<this.S;b++){
        if(this.fixed[b]||!this.data[b]||this.len[b]!==w.length)continue;
        const id=this.data[b].index.get(w);
        if(id!==undefined&&this.hasBit(b,id)){
          this.dom[this.domOff[b]+(id>>>5)]&=~(1<<(id&31));this.cnt[b]--;
          if(this.cnt[b]===0&&!this.infeasible){this.infeasible=true;this.failReason={type:'no_candidates',slot:b};}
        }
      }
      if(this.keysOf&&!this.allowed.has(w))for(const k of this.keysOf(w)){if(this.allowed.has(k))continue;this.activeKeys.set(k,(this.activeKeys.get(k)||0)+1);}
    }

    // ---- trail ----
    saveSlot(a){
      if(this.stamp[a]===this.level)return;
      this.stamp[a]=this.level;
      const R=this.R,top=this.saveTop,need=top+R+3;
      if(need>this.save.length){const bigger=new Uint32Array(Math.max(this.save.length*2,need));bigger.set(this.save);this.save=bigger;}
      const save=this.save,reason=this.reason,o=a*R;
      save[top]=this.cnt[a];save[top+1]=this.assigned[a];save[top+2]=this.actN[a];
      for(let k=0;k<R;k++)save[top+3+k]=reason[o+k];
      this.tSlot.push(a);this.tOff.push(top);
      this.saveTop=need;
    }
    saveCell(i){
      if(this.cellStamp[i]===this.level)return;
      this.cellStamp[i]=this.level;this.tCell.push(i);this.tMask.push(this.cellMask[i]);
    }
    mark(){return {slots:this.tSlot.length,words:this.wTop,cells:this.tCell.length,keys:this.tKeys.length,save:this.saveTop};}
    undo(m){
      const R=this.R,save=this.save,reason=this.reason,dom=this.dom,wi=this.wIdx,wv=this.wVal;
      let t=this.wTop;const floor=m.words;
      while(t>floor){t--;dom[wi[t]]=wv[t];}
      this.wTop=t;
      while(this.tSlot.length>m.slots){
        const a=this.tSlot.pop(),o=this.tOff.pop(),ra=a*R;
        this.cnt[a]=save[o];this.assigned[a]=save[o+1];this.actN[a]=save[o+2];
        for(let k=0;k<R;k++)reason[ra+k]=save[o+3+k];
        this.stamp[a]=-1;this.version[a]++;
      }
      this.saveTop=m.save;
      while(this.tCell.length>m.cells){const i=this.tCell.pop();this.cellMask[i]=this.tMask.pop();this.cellStamp[i]=-1;}
      while(this.tKeys.length>m.keys){
        const k=this.tKeys.pop();
        if(typeof k==='string'){const n=this.activeKeys.get(k)-1;if(n)this.activeKeys.set(k,n);else this.activeKeys.delete(k);this.keyOwner.delete(k);}
        else{const n=this.usedWords.get(k.w)-1;if(n)this.usedWords.set(k.w,n);else this.usedWords.delete(k.w);this.wordOwner.delete(k.w);}
      }
      if(this.qSize){const q=this.queue,inQueue=this.inQueue;for(let i=this.qSize-1;i>=0;i--)inQueue[q[i]]=0;this.qSize=0;}
    }
    push(a){if(this.inQueue[a])return;this.inQueue[a]=1;this.queue[this.qSize++]=a;}

    // ---- reasons and conflicts ----
    // Slot b was narrowed because of slot a (or, with a < 0, by a grid-wide rule: every decision so far).
    blame(b,a){
      const R=this.R,r=this.reason,ob=b*R;
      if(a>=0){const oa=a*R;for(let k=0;k<R;k++)r[ob+k]|=r[oa+k];}
      else this.allDepths(r,ob);
    }
    allDepths(target,offset){
      const d=this.depth,R=this.R;
      for(let k=0;k<R;k++){const lo=k*32;target[offset+k]|=d>=lo+31?0xffffffff:d>=lo?((2<<(d-lo))-1)>>>0:0;}
    }
    // The current branch failed at slot b, narrowed last because of slot a.
    fail(b,a){
      const R=this.R,r=this.reason,c=this.conflict;
      if(b<0){c.fill(0);this.allDepths(c,0);return false;}
      this.failSlot=b;
      const ob=b*R;for(let k=0;k<R;k++)c[k]=r[ob+k];
      if(a>=0){const oa=a*R;for(let k=0;k<R;k++)c[k]|=r[oa+k];}
      this.weight[b]+=1;
      return false;
    }

    // True when word may not be placed because it repeats an answer already in the grid.
    repeats(word){
      if(this.usedWords.has(word))return true;
      if(!this.keysOf||this.allowed.has(word))return false;
      for(const k of this.keysOf(word))if(!this.allowed.has(k)&&this.activeKeys.has(k))return true;
      return false;
    }

    // The decisions behind a repeat of word: those that put the answers holding the word or one
    // of its family keys where they are. ORed into target at offset (a depth bitset).
    blameRepeat(word,target,offset){
      const R=this.R,r=this.reason;
      let h=this.wordOwner.get(word);
      if(h!==undefined){const o=h*R;for(let k=0;k<R;k++)target[offset+k]|=r[o+k];}
      if(!this.keysOf||this.allowed.has(word))return;
      for(const key of this.keysOf(word)){
        if(this.allowed.has(key))continue;
        h=this.keyOwner.get(key);
        if(h!==undefined){const o=h*R;for(let k=0;k<R;k++)target[offset+k]|=r[o+k];}
      }
    }

    // A slot whose domain became one word: no other slot may repeat it or its family.
    settle(a){
      const d=this.data[a],id=this.singleId(a),w=d.words[id];
      // A repeat involves another answer of the grid: blame the decisions behind both answers.
      if(this.repeats(w)){
        this.weight[a]+=1;
        const R=this.R,c=this.conflict,r=this.reason,o=a*R;
        for(let k=0;k<R;k++)c[k]=r[o+k];
        this.blameRepeat(w,c,0);
        return false;
      }
      this.saveSlot(a);this.assigned[a]=1;
      this.usedWords.set(w,(this.usedWords.get(w)||0)+1);this.tKeys.push({w});this.wordOwner.set(w,a);
      if(this.keysOf&&!this.allowed.has(w))for(const k of this.keysOf(w)){if(this.allowed.has(k))continue;this.activeKeys.set(k,(this.activeKeys.get(k)||0)+1);this.tKeys.push(k);this.keyOwner.set(k,a);}
      const L=this.len[a],chunk=id>>>5,bit=1<<(id&31);
      for(let b=0;b<this.S;b++){
        if(b===a||this.fixed[b]||this.len[b]!==L)continue;
        const at=this.domOff[b]+chunk,old=this.dom[at];
        if(old&bit){
          this.saveSlot(b);this.trail(at,old);this.dom[at]=old&~bit;this.cnt[b]--;this.version[b]++;this.blame(b,a);
          if(this.cnt[b]===0)return this.fail(b,a);
          this.push(b);
        }
      }
      return true;
    }

    // Narrow slot b at word offset o to a square's new letter set. next is the new set and removed
    // the letters just lost; the slot's words already agree with the old set, so only words using
    // a removed letter have to go. cause is the slot whose change narrowed the square (-1: a rule).
    narrow(b,o,next,removed,cause){
      const d=this.data[b],W=d.W,off=this.domOff[b],masks=d.masks,dom=this.dom,tmp=this.tmp,act=this.act;
      let n=this.actN[b];
      this.work+=n+8;
      let nNext=next;nNext-=(nNext>>>1)&0x55555555;nNext=(nNext&0x33333333)+((nNext>>>2)&0x33333333);nNext=(((nNext+(nNext>>>4))&0x0F0F0F0F)*0x01010101)>>>24;
      let nGone=removed;nGone-=(nGone>>>1)&0x55555555;nGone=(nGone&0x33333333)+((nGone>>>2)&0x33333333);nGone=(((nGone+(nGone>>>4))&0x0F0F0F0F)*0x01010101)>>>24;
      const allow=nNext<=nGone;
      let m=allow?next:removed,first=true,one=-1;
      // One letter (the usual case once a crossing answer is chosen) is read straight from its row.
      if((m&(m-1))===0)one=(o*26+31-Math.clz32(m))*W;
      else while(m){
        const c=31-Math.clz32(m&-m);m&=m-1;
        const base=(o*26+c)*W;
        if(first){for(let i=0;i<n;i++){const w=act[off+i];tmp[w]=masks[base+w];}first=false;}
        else for(let i=0;i<n;i++){const w=act[off+i];tmp[w]|=masks[base+w];}
      }
      let changed=false,saved=false,total=0;
      for(let i=0;i<n;i++){
        const w=act[off+i],old=dom[off+w],t=one>=0?masks[one+w]:tmp[w];
        let v=allow?old&t:old&~t;
        if(v!==old){
          if(!saved){saved=true;this.saveSlot(b);}
          changed=true;
          if(this.wTop===this.wIdx.length)this.trail(off+w,old);else{this.wIdx[this.wTop]=off+w;this.wVal[this.wTop++]=old;}
          dom[off+w]=v;
        }
        if(v){v-=(v>>>1)&0x55555555;v=(v&0x33333333)+((v>>>2)&0x33333333);total+=(((v+(v>>>4))&0x0F0F0F0F)*0x01010101)>>>24;}
        else{
          // The chunk is empty: drop it from the active set (restored with the slot's saved count).
          if(!saved){saved=true;this.saveSlot(b);}
          n--;act[off+i]=act[off+n];act[off+n]=w;i--;
        }
      }
      this.actN[b]=n;
      if(!changed)return true;
      this.cnt[b]=total;this.version[b]++;this.blame(b,cause);
      if(total===0)return this.fail(b,cause);
      this.push(b);
      return true;
    }

    // Recompute the letters slot a supports at each of its open squares and narrow the crossings.
    revise(a){
      const d=this.data[a],W=d.W,off=this.domOff[a],L=d.L,n=this.cnt[a],dom=this.dom,masks=d.masks,letters=d.letters;
      const start=this.posStart[a],end=this.posStart[a+1];
      const act=this.act,an=this.actN[a];
      this.work+=an+8;
      if(n<=32){
        // Few words: read their letters directly.
        const m=this.listIds(a),ids=this.scratch;
        for(let k=start;k<end;k++){
          const cell=this.posCell[k],o=this.posOff[k];let s=0;
          for(let j=0;j<m;j++)s|=1<<letters[ids[j]*L+o];
          const cur=this.cellMask[cell],next=cur&s;
          if(next!==cur){
            if(next===0)return this.fail(a,-1);
            this.saveCell(cell);this.cellMask[cell]=next;
            const b=this.posCross[k];
            if(b>=0&&!this.fixed[b]&&!this.narrow(b,this.posCrossOff[k],next,cur&~next,a))return false;
          }
        }
      }else{
        // Many words: test each letter's last known supporting chunk first (a residue), and scan
        // only when that support is gone.
        const res=this.res,rbase=(a<<5)*26;
        let listed=-1;
        for(let k=start;k<end;k++){
          const cell=this.posCell[k],po=this.posOff[k],o=po*26,cur=this.cellMask[cell];
          let next=0,m=cur,lost=0;
          while(m){
            const c=31-Math.clz32(m&-m);m&=m-1;
            const base=(o+c)*W,hint=res[rbase+o+c];
            if(dom[off+hint]&masks[base+hint])next|=1<<c;else lost|=1<<c;
          }
          if(lost){
            // Letters whose remembered support is gone. One scan of the slot's chunks per letter,
            // or, when that would cost more than reading every remaining word once, the words.
            let nLost=lost;nLost-=(nLost>>>1)&0x55555555;nLost=(nLost&0x33333333)+((nLost>>>2)&0x33333333);nLost=(((nLost+(nLost>>>4))&0x0F0F0F0F)*0x01010101)>>>24;
            if(nLost*an>2*n+64){
              if(listed<0)listed=this.listIds(a);
              const ids=this.scratch;
              for(let j=0;j<listed&&lost;j++){
                const id=ids[j],c=letters[id*L+po],bit=1<<c;
                if(lost&bit){lost&=~bit;next|=bit;res[rbase+o+c]=id>>>5;}
              }
            }else while(lost){
              const c=31-Math.clz32(lost&-lost);lost&=lost-1;
              const base=(o+c)*W;
              for(let i=0;i<an;i++){const w=act[off+i];if(dom[off+w]&masks[base+w]){next|=1<<c;res[rbase+o+c]=w;break;}}
            }
          }
          if(next!==cur){
            if(next===0)return this.fail(a,-1);
            this.saveCell(cell);this.cellMask[cell]=next;
            const b=this.posCross[k];
            if(b>=0&&!this.fixed[b]&&!this.narrow(b,this.posCrossOff[k],next,cur&~next,a))return false;
          }
        }
      }
      return true;
    }

    drain(){
      const queue=this.queue,cnt=this.cnt;
      while(this.qSize){
        let at=0,a=queue[0],fewest=cnt[a];
        for(let i=1,n=this.qSize;i<n;i++){const b=queue[i];if(cnt[b]<fewest){fewest=cnt[b];a=b;at=i;}}
        queue[at]=queue[--this.qSize];this.inQueue[a]=0;
        if(this.fixed[a])continue;
        if(this.cnt[a]===0)return this.fail(a,-1);
        if(this.cnt[a]===1&&!this.assigned[a]){if(!this.settle(a))return false;}
        if(!this.revise(a))return false;
      }
      return true;
    }
    propagate(){
      if(!this.drain())return false;
      return this.need?this.coverage():true;
    }

    // Pangram constraint over the letters each square can still hold.
    coverage(){
      const cells=this.openCells,mask=this.cellMask;
      for(;;){
        let covered=this.fixedLetters,once=0,twice=0;
        for(let j=0;j<cells.length;j++){
          const m=mask[cells[j]];
          if((m&(m-1))===0)covered|=m;
          else{twice|=once&m;once|=m;}
        }
        const missing=this.need&~covered;
        if(!missing)return true;
        if(missing&~once)return this.fail(-1,-1);
        let unique=missing&once&~twice;
        if(!unique)return true;
        // A letter with a single possible square is placed there.
        let forced=false;
        for(let j=0;j<cells.length&&unique;j++){
          const cell=cells[j],m=mask[cell];
          if((m&(m-1))===0)continue;
          const hit=m&unique;
          if(!hit)continue;
          if(hit&(hit-1))return this.fail(-1,-1);
          unique&=~hit;
          if(!this.setCell(cell,hit))return false;
          forced=true;
        }
        if(!forced)return true;
        if(!this.drain())return false;
      }
    }
    // Restrict a square to the given letters and narrow both slots through it (a grid-wide rule).
    setCell(cell,mask){
      const cur=this.cellMask[cell],next=cur&mask;
      if(next===0)return this.fail(-1,-1);
      if(next===cur)return true;
      this.saveCell(cell);this.cellMask[cell]=next;
      const a=this.cellSlotA[cell],b=this.cellSlotB[cell];
      if(a>=0&&!this.fixed[a]&&!this.narrow(a,this.cellOffA[cell],next,cur&~next,-1))return false;
      if(b>=0&&!this.fixed[b]&&!this.narrow(b,this.cellOffB[cell],next,cur&~next,-1))return false;
      return true;
    }

    // Number of words slot b keeps if its offset o must be letter c (cached per domain version).
    crossCount(b,o,c){
      const key=((b<<5)+o)*26+c;
      if(this.ccVer[key]===this.version[b])return this.ccVal[key];
      const d=this.data[b],W=d.W,off=this.domOff[b],base=(o*26+c)*W,dom=this.dom,masks=d.masks;
      let n=0;const act=this.act,an=this.actN[b];
      this.work+=an;
      for(let i=0;i<an;i++){const w=act[off+i];let v=dom[off+w]&masks[base+w];if(v){v-=(v>>>1)&0x55555555;v=(v&0x33333333)+((v>>>2)&0x33333333);n+=(((v+(v>>>4))&0x0F0F0F0F)*0x01010101)>>>24;}}
      this.ccVer[key]=this.version[b];this.ccVal[key]=n;
      return n;
    }

    // Letters the grid still lacks: needed, and not yet fixed in any square.
    missingLetters(){
      if(!this.want)return 0;
      let covered=this.fixedLetters;const cells=this.openCells,mask=this.cellMask;
      for(let j=0;j<cells.length;j++){const m=mask[cells[j]];if((m&(m-1))===0)covered|=m;}
      return this.want&~covered;
    }

    // Root: propagate the request once. A failure here is a proof (no seeds are involved yet).
    prepareRoot(){
      this.rootReady=true;
      if(this.infeasible)return false;
      for(let a=0;a<this.S;a++)if(!this.fixed[a])this.push(a);
      this.failSlot=-1;
      // On a contradiction, `slot` is the answer whose last candidate went: where to look in the grid.
      if(!this.propagate()){this.failReason=this.failReason||(this.need&&this.missingLetters()?{type:'letters'}:{type:'contradiction',...(this.failSlot>=0?{slot:this.failSlot}:{})});return false;}
      // Required words: each must already be a fixed answer or still fit one of its slots.
      for(const r of this.required){
        r.done=this.usedWords.has(r.word);
        r.slots=r.slots.filter(a=>!this.fixed[a]&&this.data[a]&&this.data[a].index.has(r.word)&&this.hasBit(a,this.data[a].index.get(r.word)));
        if(!r.done&&!r.slots.length){this.failReason={type:'required_unplaceable',word:r.word};return false;}
      }
      // Letters some square can still hold after the request is propagated. A letter outside this
      // set can appear in no fill, which is a proof (the root holds every fill's letters).
      let letters=this.fixedLetters;
      for(let j=0;j<this.openCells.length;j++)letters|=this.cellMask[this.openCells[j]];
      this.rootLetters=letters;
      this.rootMark=this.mark();
      return true;
    }

    // Seeding: place the letters of the seed plan first, one after another, each in an open square
    // that suits it. A heuristic only: a seed that cannot be placed is skipped, and a run that
    // fails under its seeds proves nothing. Random among the best squares, so restarts differ.
    //
    // The squares a letter may be seeded in, as [square, weight]. With a home ranking: the ranked
    // squares that can still take the letter, by the room the grid kept when the letter stood
    // there alone. Without one: by the words both crossing answers keep for it. Squares near an
    // earlier seed count less, so seeds do not fight over one corner.
    seedOptions(letter,placed){
      const c=letter.charCodeAt(0)-65,bit=1<<c,width=this.width,options=[];
      const ranked=this.opts.homes&&this.opts.homes.get(letter);
      const near=cell=>{
        const x=cell%width,y=(cell/width)|0;let d=99;
        for(const p of placed){const dist=Math.abs(p%width-x)+Math.abs(((p/width)|0)-y);if(dist<d)d=dist;}
        return d;
      };
      const usable=cell=>{
        const m=this.cellMask[cell];
        if(!(m&bit)||(m&(m-1))===0)return 0;
        const a=this.cellSlotA[cell],b=this.cellSlotB[cell];
        if(a<0||b<0)return 0;
        const na=this.fixed[a]?1:this.crossCount(a,this.cellOffA[cell],c),nb=this.fixed[b]?1:this.crossCount(b,this.cellOffB[cell],c);
        return na*nb;
      };
      if(ranked&&ranked.length){
        for(let j=0;j<ranked.length;j++){
          const cell=ranked[j][0];
          if(!usable(cell))continue;
          const d=near(cell);
          options.push([cell,ranked[j][1]-(d<4?8:d<7?3:0)]);
        }
        options.sort((x,y)=>y[1]-x[1]);
        if(options.length>8)options.length=8;
        // Room is a sum of log2 word counts: a square 1.5 bits behind the best is chosen 1/e as often.
        if(options.length){const best=options[0][1];for(const o of options)o[1]=Math.exp((o[1]-best)/1.5);}
        return options;
      }
      for(let j=0;j<this.openCells.length;j++){
        const cell=this.openCells[j],nn=usable(cell);
        if(!nn)continue;
        let score=Math.sqrt(nn);
        const d=near(cell);
        if(d<4)score*=0.15;else if(d<7)score*=0.6;
        options.push([cell,score*score]);
      }
      options.sort((x,y)=>y[1]-x[1]);
      if(options.length>10)options.length=10;
      return options;
    }
    // One seeding move: pick the squares for the next letter of the plan, or try one of them. Kept
    // to one propagation per call so that step() can look at the clock between moves.
    seedNext(){
      const st=this.seeding;
      if(!st.top){
        while(st.at<this.seedPlan.length){
          const letter=this.seedPlan[st.at++],bit=1<<(letter.charCodeAt(0)-65);
          if(!(this.missingLetters()&bit))continue;
          const options=this.seedOptions(letter,st.placed);
          if(!options.length)continue;
          st.top=options;st.bit=bit;st.tries=0;
          return;
        }
        this.seeded=st.placed.length;this.seeding=null;this.level++;
        return;
      }
      const top=st.top;
      let sum=0;for(const o of top)sum+=o[1];
      let r=this.random()*sum,pick=0;
      for(let i=0;i<top.length;i++){r-=top[i][1];if(r<=0){pick=i;break;}}
      const cell=top.splice(pick,1)[0][0];
      const m=this.mark();this.level++;
      if(this.setCell(cell,st.bit)&&this.propagate()){st.placed.push(cell);st.top=null;return;}
      this.undo(m);
      if(++st.tries>=3||!top.length)st.top=null;
    }

    beginRun(){
      this.undo(this.rootMark);this.level=1;this.frames.length=0;this.runBacktracks=0;this.descend=true;this.depth=-1;this.lastDead=-1;
      // A complete run tries every word and backs up one step at a time, so it can end in a proof.
      this.complete=this.completeOnly||(this.proofEvery>0&&this.restarts%this.proofEvery===this.proofEvery-1);
      this.restartLimit=this.completeOnly?Infinity:this.restartBase*luby(this.restarts+1)*(this.complete?4:1);
      // Which remembered words this run starts from: 1 the last run's, 2 alternately the last
      // run's and the fullest partial fill's, with every fourth run starting fresh.
      this.runPhase=null;
      if(this.usePhase&&this.restarts>0&&!this.complete){
        if(this.usePhase===1)this.runPhase=this.phase;
        else if(this.restarts%4!==3)this.runPhase=this.restarts%2?this.bestPhase:this.phase;
      }
      // Seeds are placed by step(), one move at a time (seedNext), before the first decision.
      this.seeded=0;this.seeding=this.seedPlan&&!this.complete?{at:0,placed:[],top:null,bit:0,tries:0}:null;
      if(!this.seeding)this.level++;
      // Required words with the fewest possible homes are placed first.
      this.requiredQueue=this.required.filter(r=>!r.done).sort((x,y)=>x.slots.length-y.slots.length);
    }

    chooseSlot(){
      let best=-1,bestScore=Infinity;
      const cnt=this.cnt,weight=this.weight,assigned=this.assigned;
      // The slot that last ran out of words is settled first, so the search finds out at once
      // whether the latest change cured it.
      if(this.lastDead>=0){if(!assigned[this.lastDead])return this.lastDead;this.lastDead=-1;}
      const mode=this.slotOrder,g=this.degreePower;
      if(mode===4){
        // Grow outward from what is already filled: among slots that cross a settled square the one
        // with the fewest words; with nothing filled yet, the slot with the least room per square.
        let seed=-1,seedScore=Infinity;
        const mask=this.cellMask,posCell=this.posCell,posStart=this.posStart;
        for(let a=0;a<this.S;a++){
          if(assigned[a])continue;
          let open=0,total=posStart[a+1]-posStart[a];
          for(let k=posStart[a],e=posStart[a+1];k<e;k++){const m=mask[posCell[k]];if(m&(m-1))open++;}
          const touched=open<total||this.len[a]>total;
          if(touched){const score=cnt[a]/(1+g*Math.log(weight[a]));if(score<bestScore){bestScore=score;best=a;}}
          else{const score=Math.log(cnt[a])/(total+0.5)/(1+g*Math.log(weight[a]));if(score<seedScore){seedScore=score;seed=a;}}
        }
        return best>=0?best:seed;
      }
      if(mode===5){
        // Fewest words first, weighted by how often this slot and the slots it crosses have run
        // out of words. A hard region is taken up first as a whole; inside it the tightest slot
        // still leads, because neighbours share most of their weight.
        const posCross=this.posCross,posStart=this.posStart;
        for(let a=0;a<this.S;a++){
          if(assigned[a])continue;
          let heat=weight[a];
          for(let k=posStart[a],e=posStart[a+1];k<e;k++){const b=posCross[k];if(b>=0)heat+=weight[b];}
          const score=cnt[a]/Math.pow(heat,g);
          if(score<bestScore){bestScore=score;best=a;}
        }
        return best;
      }
      for(let a=0;a<this.S;a++){
        if(assigned[a])continue;
        let score;
        if(mode===1){
          // Words left per open crossing, long and heavily crossed slots first.
          let deg=0;for(let k=this.posStart[a],e=this.posStart[a+1];k<e;k++){const b=this.posCross[k];if(b>=0&&!assigned[b])deg++;}
          score=cnt[a]/(weight[a]*Math.pow(deg+1,g));
        }else if(mode===2){
          // Information left per open square.
          let open=0;for(let k=this.posStart[a],e=this.posStart[a+1];k<e;k++){const m=this.cellMask[this.posCell[k]];if(m&(m-1))open++;}
          score=Math.log(cnt[a])/((open+0.5)*Math.pow(weight[a],g));
        }else if(mode===3){
          // Fewest words first, with a slot's failure history counted on a log scale: enough to start
          // in the hard region, never enough to outweigh the size of the choice.
          score=cnt[a]/(1+g*Math.log(weight[a]));
        }else score=cnt[a]/weight[a];
        if(score<bestScore){bestScore=score;best=a;}
      }
      return best;
    }

    // Candidate words for slot a, best first: up to 192 words ranked by crossing flexibility,
    // quality and letters the fill still lacks. An ordinary run tries only the first few.
    candidates(a){
      const d=this.data[a],W=d.W,off=this.domOff[a],L=d.L,n=this.cnt[a];
      const m=this.listIds(a),ids=this.scratch.slice(0,m);
      const K=192;
      let sample=ids,taken=null;
      if(n>K){
        // Half from the best-rated quarter (low indexes), half from anywhere, both random.
        const top=Math.max(K,Math.ceil(n*0.25));
        taken=new Set();
        let guard=0;
        while(taken.size<K/2&&guard++<K*4)taken.add(ids[Math.floor(this.random()*top)]);
        guard=0;
        while(taken.size<K&&guard++<K*8)taken.add(ids[Math.floor(this.random()*n)]);
        sample=Array.from(taken);
      }
      const missing=this.missingLetters();
      // A missing letter is worth more the fewer squares can still take it: with scarce > 0 the
      // bonus for a letter grows as its possible squares run out.
      let bonus=null;
      if(missing&&this.scarce>0){
        bonus=this.bonusBuf;bonus.fill(0);
        const cellsOpen=this.openCells,mask=this.cellMask;
        for(let j=0;j<cellsOpen.length;j++){let m=mask[cellsOpen[j]]&missing;while(m){bonus[31-Math.clz32(m&-m)]++;m&=m-1;}}
        for(let c=0;c<26;c++)bonus[c]=(missing>>>c)&1?this.letterBonus*(1+this.scarce/(1+bonus[c]/4)):0;
      }
      const start=this.posStart[a],end=this.posStart[a+1];
      const scored=[];
      const qw=this.qualityWeight,lb=this.letterBonus;
      let warm=this.warmIds?this.warmIds[a]:-1;
      // The first few decisions of a run shape everything below them. After a restart they are
      // ranked with more chance and without the remembered word, so each run starts from a
      // different combination instead of failing under the same one again.
      const shake=this.diverse>0&&this.restarts>0&&!this.complete&&this.depth<this.diverse;
      const noise=shake?0.5+Math.min(12,this.restarts):0.5;
      if(this.runPhase&&!shake){const ph=this.runPhase[a];if(ph>=0&&this.hasBit(a,ph)){warm=ph;if(taken&&!taken.has(ph)){taken.add(ph);sample.push(ph);}}}
      const R=this.R,reason=this.reason,conf=new Uint32Array(R);
      {const o=a*R;for(let k=0;k<R;k++)conf[k]=reason[o+k];}
      let repeatSkipped=false;
      for(let j=0;j<sample.length;j++){
        const id=sample[j];
        // Only exact repeats are dropped while ranking; word families are checked when a word
        // is about to be tried, so their keys are worked out for a handful of words, not hundreds.
        if(this.usedWords.has(d.words[id])){repeatSkipped=true;continue;}
        let promise=0,dead=false;
        for(let k=start;k<end;k++){
          const b=this.posCross[k];if(b<0||this.assigned[b])continue;
          const cc=this.crossCount(b,this.posCrossOff[k],d.letters[id*L+this.posOff[k]]);
          // No crossing word takes this letter: the decisions that narrowed the crossing are why.
          if(cc===0){dead=true;const o=b*R;for(let q=0;q<R;q++)conf[q]|=reason[o+q];break;}
          promise+=Math.log2(1+cc);
        }
        if(dead)continue;
        let score=promise+qw*d.quality[id]+this.random()*noise;
        if(missing){
          let gain=d.letterSet[id]&missing;
          if(gain){if(bonus){while(gain){score+=bonus[31-Math.clz32(gain&-gain)];gain&=gain-1;}}else score+=lb*pop32(gain);}
        }
        if(id===warm)score+=1e6;
        scored.push([id,score]);
      }
      scored.sort((x,y)=>y[1]-x[1]);
      // Look ahead: place each of the best few words, propagate, and rank them by the room the
      // whole grid has left afterwards. Words whose propagation fails drop out with their reasons.
      const M=this.lookahead;
      if(M>0&&scored.length>1&&!this.inLookahead&&n>=this.lookaheadMin){
        this.inLookahead=true;
        const mark=this.mark(),keepDepth=this.depth,top=scored.splice(0,M),kept=[];
        for(const entry of top){
          this.level++;
          if(this.assign(a,entry[0])){
            let room=0;const cnt=this.cnt,assigned=this.assigned;
            for(let b=0;b<this.S;b++)if(!assigned[b])room+=Math.log2(cnt[b]);
            entry[2]=room+(entry[1]-Math.floor(entry[1]))*0+qw*d.quality[entry[0]]*this.lookaheadQuality+this.random()*0.5+(entry[0]===warm?1e6:0);
            kept.push(entry);
          }else{const c=this.conflict;for(let q=0;q<R;q++)conf[q]|=c[q];this.lookaheadDead++;}
          this.undo(mark);
        }
        this.depth=keepDepth;this.inLookahead=false;
        kept.sort((x,y)=>y[2]-x[2]);
        scored.unshift(...kept);
      }
      // A word skipped as a repeat depends on an answer somewhere else in the grid: every decision.
      if(repeatSkipped)this.allDepths(conf,0);
      return {order:scored.map(x=>x[0]),ids:n>K?ids:null,taken,conf};
    }

    nextCandidate(frame){
      const words=this.data[frame.slot].words;
      if(!this.complete){
        // An ordinary run explores at most cap words per slot; words that fail in propagation at
        // once are cheap and count against the larger tryLimit instead.
        for(;;){
          if(frame.live>=this.cap||frame.tries>=this.tryLimit||frame.at>=frame.order.length)return -1;
          const id=frame.order[frame.at++];
          // A word from a family already in the grid depends on the answer that holds the family.
          if(this.keysOf&&this.repeats(words[id])){this.blameRepeat(words[id],frame.conf,0);continue;}
          frame.tries++;
          return id;
        }
      }
      while(frame.at<frame.order.length){
        const id=frame.order[frame.at++];
        if(this.keysOf&&this.repeats(words[id]))continue;
        return id;
      }
      if(!frame.ids)return -1;
      if(!frame.rest){
        // Every word outside the sample, shuffled, so a complete run is complete.
        const rest=[];for(let j=0;j<frame.ids.length;j++)if(!frame.taken.has(frame.ids[j]))rest.push(frame.ids[j]);
        for(let i=rest.length-1;i>0;i--){const j=Math.floor(this.random()*(i+1));const t=rest[i];rest[i]=rest[j];rest[j]=t;}
        frame.rest=rest;frame.restAt=0;
      }
      while(frame.restAt<frame.rest.length){
        const id=frame.rest[frame.restAt++];
        if(!this.repeats(this.data[frame.slot].words[id]))return id;
      }
      return -1;
    }

    assign(a,id){
      this.saveSlot(a);
      const off=this.domOff[a],n=this.actN[a],act=this.act,dom=this.dom,chunk=id>>>5,bit=1<<(id&31);
      for(let i=0;i<n;i++){
        const w=act[off+i],old=dom[off+w],v=w===chunk?old&bit:0;
        if(v!==old){this.trail(off+w,old);dom[off+w]=v;}
        if(w===chunk){act[off+i]=act[off];act[off]=w;}
      }
      this.actN[a]=1;this.cnt[a]=1;this.version[a]++;
      const d=this.depth;this.reason[a*this.R+(d>>>5)]|=1<<(d&31);
      this.push(a);
      return this.propagate();
    }

    // ---- letter homes ----
    // Rank the squares where each given letter could stand. For a letter and a square: place the
    // letter there alone in the otherwise untouched request, propagate, and measure the room the
    // grid keeps (the sum over open answers of log2 of their remaining words, less the same sum
    // before). The squares tried are the `keep` with the most words through both crossing
    // answers. this.homes maps each letter to [[square, room], ...], most room first. A ranking
    // only guides where seeds go; it proves nothing. Use a search made without seeds, letter
    // requirements or a repeat rule. Calling startHomes again adds letters to the same ranking.
    startHomes(letters,keep=24){
      if(!this.homes){this.homes=new Map();this.homeRooted=false;this.homeRoot=0;}
      this.homesDone=false;this.homeLetters=String(letters);this.homeKeep=keep;
      this.homeStage=0;this.homeJobs=[];this.homeAt=0;
    }
    roomNow(){
      let room=0;const cnt=this.cnt;
      for(let a=0;a<this.S;a++)if(!this.fixed[a])room+=Math.log2(cnt[a]);
      return room;
    }
    stepHomes(budgetMs){
      if(this.homesDone)return;
      const deadline=Date.now()+budgetMs;
      if(this.homeStage===0){
        this.homeStage=1;
        if((!this.rootReady&&!this.prepareRoot())||this.infeasible){this.homesDone=true;return;}
        if(!this.homeRooted){this.homeRooted=true;this.undo(this.rootMark);this.homeRoot=this.roomNow();}
        if(Date.now()>=deadline)return;
      }
      while(this.homeStage<=this.homeLetters.length){
        // The squares to try for one letter.
        const letter=this.homeLetters[this.homeStage-1],c=letter.charCodeAt(0)-65,bit=1<<c,options=[];
        this.homeStage++;
        if(c<0||c>25||this.homes.has(letter))continue;
        this.homes.set(letter,[]);
        for(let j=0;j<this.openCells.length;j++){
          const cell=this.openCells[j],m=this.cellMask[cell];
          if(!(m&bit)||(m&(m-1))===0)continue;
          const a=this.cellSlotA[cell],b=this.cellSlotB[cell];
          if(a<0||b<0)continue;
          const na=this.fixed[a]?1:this.crossCount(a,this.cellOffA[cell],c),nb=this.fixed[b]?1:this.crossCount(b,this.cellOffB[cell],c);
          if(na&&nb)options.push([cell,na*nb]);
        }
        options.sort((x,y)=>y[1]-x[1]||x[0]-y[0]);
        for(let j=0;j<options.length&&j<this.homeKeep;j++)this.homeJobs.push([letter,options[j][0]]);
        if(Date.now()>=deadline)return;
      }
      while(this.homeAt<this.homeJobs.length){
        const job=this.homeJobs[this.homeAt++],bit=1<<(job[0].charCodeAt(0)-65);
        const m=this.mark();this.level++;
        if(this.setCell(job[1],bit)&&this.propagate())this.homes.get(job[0]).push([job[1],this.roomNow()-this.homeRoot]);
        this.undo(m);
        if(Date.now()>=deadline)return;
      }
      for(const list of this.homes.values())list.sort((x,y)=>y[1]-x[1]||x[0]-y[0]);
      this.homesDone=true;
    }

    // ---- region proof ----
    // A complete search of one area, letter by letter instead of word by word. Each step fixes one
    // square of the area to one of the letters it can still hold (the square with the fewest
    // letters first) and propagates. It ends in one of two facts. Either every lettering of the
    // area contradicts itself, which proves the whole grid has no fill with this wordlist and
    // these fixed letters (regionProof), or one consistent lettering exists and nothing is proved.
    // Use a search made without seeds, letter requirements or a repeat rule, so that nothing but
    // the words and the fixed letters can cause a contradiction.
    startRegion(slotIndexes){
      this.regionDone=false;this.regionProof=false;this.regionNodes=0;this.regionStack=[];this.regionDescend=true;
      const cells=new Set();
      for(const a of slotIndexes)if(!this.fixed[a])for(const cell of this.slots[a].cells)cells.add(cell);
      this.regionCells=Array.from(cells);
      if(!this.rootReady&&!this.prepareRoot()){this.regionDone=true;this.regionProof=true;return;}
      if(this.infeasible){this.regionDone=true;this.regionProof=true;return;}
      this.undo(this.rootMark);this.level++;this.depth=0;
    }
    stepRegion(budgetMs){
      if(this.regionDone)return;
      const deadline=Date.now()+budgetMs,cells=this.regionCells,mask=this.cellMask,stack=this.regionStack;
      let ticks=0,checkAt=this.work+WORK_SLICE;
      for(;;){
        if((++ticks&7)===0||this.work>=checkAt){if(Date.now()>=deadline)return;checkAt=this.work+WORK_SLICE;}
        if(this.regionDescend){
          let best=-1,fewest=99;
          for(let j=0;j<cells.length;j++){const m=mask[cells[j]];if(m&(m-1)){const k=pop32(m);if(k<fewest){fewest=k;best=cells[j];}}}
          if(best<0){this.regionDone=true;return;}   // a consistent lettering: nothing proved
          stack.push({cell:best,left:mask[best],mark:this.mark()});
          this.regionDescend=false;
        }
        const frame=stack[stack.length-1];
        let placed=false;
        while(frame.left){
          const bit=frame.left&-frame.left;frame.left^=bit;
          this.undo(frame.mark);this.level++;this.regionNodes++;
          if(this.setCell(frame.cell,bit)&&this.propagate()){placed=true;break;}
        }
        if(placed){this.regionDescend=true;continue;}
        this.undo(frame.mark);stack.pop();
        if(!stack.length){this.regionDone=true;this.regionProof=true;return;}
      }
    }

    extract(){
      const solution=this.cells.slice();
      for(let a=0;a<this.S;a++){
        if(this.fixed[a])continue;
        const word=this.data[a].words[this.singleId(a)],s=this.slots[a];
        s.cells.forEach((cell,p)=>{const o=s.offsets?s.offsets[p]:p,w=s.widths?s.widths[p]:1;solution[cell]=word.slice(o,o+w);});
      }
      return solution;
    }

    // Advance the search for about budgetMs. Afterwards: this.solution (a fill), or this.exhausted
    // (with this.proof when a complete run tried everything), or neither (time is up; call again).
    step(budgetMs=20){
      if(this.completed)return;
      const deadline=Date.now()+budgetMs;
      if(!this.rootReady){
        if(!this.prepareRoot()){this.completed=true;this.exhausted=true;this.proof=true;return;}
        this.beginRun();
      }
      const R=this.R;
      // The clock is read every eighth move, and sooner when the moves are heavy: after WORK_SLICE
      // chunks of propagation. One move (a word tried, with its propagation) is the unit that
      // cannot be interrupted.
      let ticks=0,checkAt=this.work+WORK_SLICE;
      for(;;){
        if((++ticks&7)===0||this.work>=checkAt){if(Date.now()>=deadline)return;checkAt=this.work+WORK_SLICE;}
        if(this.seeding){this.seedNext();continue;}
        if(this.descend){
          // Next decision: a required word that is not in the grid yet, else the tightest slot.
          const before=this.requiredQueue;let made=null;
          this.depth=this.frames.length-1;
          while(this.requiredQueue.length){
            const r=this.requiredQueue[0];
            this.requiredQueue=this.requiredQueue.slice(1);
            if(this.usedWords.has(r.word))continue;
            // Homes for the word, best first: the slot whose crossing answers keep the most words
            // once the word is in. A home with a dead crossing is left out. Chance decides between
            // near-equal homes, and counts for more after each restart, so runs try different homes.
            const scored=[];
            for(const a of r.slots){
              if(this.assigned[a])continue;
              const d=this.data[a],id=d.index.get(r.word);
              if(!this.hasBit(a,id))continue;
              let promise=0,dead=false;
              for(let k=this.posStart[a],e=this.posStart[a+1];k<e;k++){
                const b=this.posCross[k];if(b<0||this.assigned[b])continue;
                const cc=this.crossCount(b,this.posCrossOff[k],d.letters[id*d.L+this.posOff[k]]);
                if(cc===0){dead=true;break;}
                promise+=Math.log2(1+cc);
              }
              if(!dead)scored.push([a,promise/Math.max(1,e0(this,a))+this.random()*(0.3+Math.min(3,this.restarts*0.3))]);
            }
            scored.sort((x,y)=>y[1]-x[1]);
            const options=scored.map(x=>x[0]);
            made={required:r,options,at:0,conf:new Uint32Array(R)};
            // Why a required word has no other home is not tracked: blame every earlier decision.
            this.allDepths(made.conf,0);
            break;
          }
          if(!made){
            const a=this.chooseSlot();
            if(a<0){
              const solution=this.extract();
              if(!this.opts.accept||this.opts.accept(solution,this)){this.solution=solution;this.completed=true;return;}
              // Rejected: a dead end that every decision shares.
              this.requiredQueue=before;this.descend=false;
              if(!this.frames.length){this.endOfTree();if(this.completed)return;continue;}
              this.allDepths(this.frames[this.frames.length-1].conf,0);
              continue;
            }
            const c=this.candidates(a);
            // Words missing from this slot were removed by the decisions in its reason set, and the
            // words dropped while ranking by the reasons candidates() collected.
            made={slot:a,order:c.order,ids:c.ids,taken:c.taken,rest:null,at:0,tries:0,live:0,conf:c.conf,direct:true,tried:[]};
          }
          made.mark=this.mark();made.queueBefore=before;made.queueAfter=this.requiredQueue;
          this.frames.push(made);this.nodes++;this.descend=false;
        }
        const depth=this.frames.length-1,frame=this.frames[depth];
        this.depth=depth;
        let ok=false;
        if(frame.required){
          while(frame.at<frame.options.length){
            const a=frame.options[frame.at++];
            this.candidateVisits++;
            this.undo(frame.mark);this.level++;
            if(this.assign(a,this.data[a].index.get(frame.required.word))){ok=true;break;}
          }
        }else{
          for(;;){
            // Back to the state before this decision first. nextCandidate() screens the next word
            // with repeats(), which must see the answers of earlier decisions only: not the word
            // tried just before in this slot, nor the answers its propagation settled. Screening
            // in the stale state skipped words, which cost fills and made a complete run claim a
            // proof it did not have.
            this.undo(frame.mark);
            const id=this.nextCandidate(frame);
            if(id<0)break;
            this.candidateVisits++;
            this.level++;
            if(this.assign(frame.slot,id)){ok=true;frame.direct=false;frame.live++;break;}
            frame.tried.push(id);
            const c=this.conflict,f=frame.conf;for(let k=0;k<R;k++)f[k]|=c[k];
            if((++ticks&7)===0||this.work>=checkAt){if(Date.now()>=deadline)return;checkAt=this.work+WORK_SLICE;}
          }
        }
        if(ok){
          this.requiredQueue=frame.queueAfter;this.descend=true;
          if(this.usePhase&&!frame.required){
            this.phase[frame.slot]=this.singleId(frame.slot);
            if(depth+1>this.bestDepth){
              this.bestDepth=depth+1;
              for(let b=0;b<this.S;b++)if(!this.fixed[b])this.bestPhase[b]=this.assigned[b]||this.cnt[b]===1?this.singleId(b):-1;
            }
          }
          continue;
        }
        // Every word tried here failed.
        this.undo(frame.mark);
        if(!frame.required)this.weight[frame.slot]+=0.5;
        this.backtracks++;this.runBacktracks++;
        // Return to the most recent earlier decision that contributed (one step in a complete run).
        const conf=frame.conf;
        let target=depth-1;
        if(!frame.required&&this.useLast)this.lastDead=frame.slot;
        if(!frame.required&&frame.direct&&this.useProbe&&depth>0){
          target=this.probeBack(depth,frame);
          if(target<depth-1)this.probeJumps++;
        }else if(!this.complete){
          target=-1;
          for(let k=R-1;k>=0&&target<0;k--){
            let v=conf[k];
            // Only depths below this frame count.
            if(k===(depth>>>5))v&=((1<<(depth&31))-1)>>>0;else if(k>(depth>>>5))v=0;
            if(v)target=k*32+31-Math.clz32(v);
          }
          if(target>=0&&target<depth-1)this.jumps++;
        }
        if(target<0){
          this.frames.length=0;this.requiredQueue=frame.queueBefore;
          this.endOfTree();if(this.completed)return;continue;
        }
        const upper=this.frames[target];
        this.requiredQueue=this.frames[target+1].queueBefore;
        this.frames.length=target+1;
        for(let k=0;k<R;k++)upper.conf[k]|=conf[k];
        if(this.runBacktracks>=this.restartLimit){this.restarts++;this.beginRun();}
      }
    }

    // Slot a ran out of words without any of them surviving propagation. Undo earlier decisions one
    // at a time, most recent first, and test the slot again: the first decision whose removal lets
    // the slot take a word is the one to change. Decisions the failure cannot depend on are skipped
    // without a test in ordinary runs. Returns the depth to resume at, or -1 when the slot is dead
    // with no decisions at all.
    probeBack(depth,frame){
      const a=frame.slot,conf=frame.conf;
      for(let j=depth-1;j>=0;j--){
        if(!this.complete&&!((conf[j>>>5]>>>(j&31))&1))continue;
        const fj=this.frames[j];
        this.undo(fj.mark);
        this.probes++;
        if(this.alive(a,frame,fj.mark))return j;
      }
      return -1;
    }
    // True when slot a can take at least one word in the current state without propagation failing.
    alive(a,frame,mark){
      const tried=frame.tried;
      const test=id=>{
        if(!this.hasBit(a,id)||this.repeats(this.data[a].words[id]))return false;
        this.level++;this.depth=this.frames.length;
        const ok=this.assign(a,id);
        this.undo(mark);
        return ok;
      };
      for(let i=0;i<tried.length;i++)if(test(tried[i]))return true;
      const seen=new Set(tried);
      if(this.complete){
        const m=this.listIds(a),ids=Array.from(this.scratch.subarray(0,m));
        for(let i=0;i<ids.length;i++)if(!seen.has(ids[i])&&test(ids[i]))return true;
        return false;
      }
      const c=this.candidates(a);let extra=0;
      for(let i=0;i<c.order.length&&extra<this.tryLimit;i++){
        if(seen.has(c.order[i]))continue;
        extra++;
        if(test(c.order[i]))return true;
      }
      return false;
    }

    // The tree under this run's root is used up.
    endOfTree(){
      if(this.complete){this.completed=true;this.exhausted=true;this.proof=true;return;}
      // An ordinary run is bounded and possibly seeded, so its end proves nothing: go again.
      this.restarts++;this.beginRun();
    }
  }
  return {Lexicon,FillSearch,pop32,ALL26};
})();
