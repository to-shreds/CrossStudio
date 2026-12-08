// Original layout generation around a theme (CrossStudio 1.0). New rotationally symmetric block
// patterns are built around the theme answers' exact lengths: the answers become fixed-length rails,
// then symmetric black-square pairs are added while every answer keeps at least three squares, the
// grid stays connected, long open runs are broken up and the word count stays in range. Structure is
// checked here; whether a layout can be filled is decided only by the real filler afterwards.
class ThemeLayoutGenerator {
  // count(pattern) returns how many words in the active list fit a pattern (' ' for an open square),
  // so a layout whose crossings cannot hold any word is rejected before the filler sees it.
  constructor(args,words,random,count) {
    this.n=Number(args.width||args.size);
    if(![15,21].includes(this.n))throw Error('Generated layouts must be 15 × 15 or 21 × 21.');
    const range=Array.isArray(args.wordRange)?args.wordRange.map(Number):(this.n===15?[68,78]:[130,140]);
    if(!(range[0]>=20&&range[1]>=range[0]&&range[1]<=200))throw Error('Choose a sensible word-count range.');
    this.range=range;this.cap=Number(args.lengthCap)||(this.n===15?9:11);this.maxBlocks=this.n===15?42:84;this.threeLimit=this.n===15?24:50;this.random=random;this.words=words;
    this.position=args.revealerPosition||'either';this.direction=['across','down','either'].includes(args.generateDirection)?args.generateDirection:'across';
    this.pairsOnly=args.requireThemeSymmetry===true;
    this.limit=Math.max(1,Math.min(24,Number(args.generateLayouts)||10));
    this.maxTries=Math.max(this.limit,Math.min(400,Number(args.generateTries)||120));
    this.tries=0;this.made=0;this.seen=new Set();this.rejected={};this.count=count||null;this.counts=new Map();
    // Known layouts of the same size (optional, such as the catalog): a new layout that matches one of
    // them under rotation or reflection is not offered as new.
    this.known=new Set((Array.isArray(args.knownLayouts)?args.knownLayouts:[]).filter(l=>l&&Array.isArray(l.rows)&&l.rows.length===this.n)
      .slice(0,1000).flatMap(l=>this.variants(l.rows.map(String)).map(v=>v.join(''))));
    const tooLong=words.filter(w=>w.length>this.n);
    if(tooLong.length)throw Error('A theme answer is longer than the grid: '+tooLong.map(w=>w.answer).join(', ')+'.');
  }
  get done(){return this.made>=this.limit||this.tries>=this.maxTries;}
  // The eight rotations and reflections of a layout, as rows of '#' and '.'; all keep 180° symmetry.
  variants(rows) {
    let g=rows.map(r=>r.split(''));const out=[];
    for(let k=0;k<4;k++){g=g[0].map((_,x)=>g.map(r=>r[x]).reverse());out.push(g.map(r=>r.join('')),g.map(r=>r.slice().reverse().join('')));}
    return out;
  }
  reject(reason){this.rejected[reason]=(this.rejected[reason]||0)+1;return null;}
  pick(list){return list[Math.floor(this.random()*list.length)];}
  // Rails: rows and offsets for every theme answer. Equal lengths pair symmetrically; one unpaired
  // answer of the right parity takes the middle row; a revealer goes in the middle or at the bottom
  // right as asked. Rows (with their mirrors) stay off the two outer rows, and the rows are chosen
  // to keep theme answers as far apart as possible: close rows make short crossings carry two theme
  // letters, and an answer one row from the edge pins the last letters of every crossing beside it.
  rails() {
    const n=this.n,mid=(n-1)/2,specs=[];let middle=null;
    const pending=this.words.slice().sort((a,b)=>b.length-a.length||a.index-b.index);
    const take=(w)=>{const i=pending.indexOf(w);if(i>=0)pending.splice(i,1);};
    const lowRow=Math.max(0,n-1-Math.ceil(n*0.65));   // top-half row whose mirror is in the lower third
    const revealer=pending.find(w=>w.revealer);
    if(revealer){
      take(revealer);
      const middleOk=(n-revealer.length)%2===0&&this.position!=='bottomRight';
      if(middleOk&&(this.position==='center'||this.random()<0.5))middle=revealer;
      else if(this.position==='center')return this.reject('a revealer of that length cannot sit in the middle row');
      else{
        // Bottom right: the revealer ends at the right edge in the lower third. A theme answer of the
        // same length can take the symmetric top-left slot; otherwise that slot gets ordinary fill.
        const twin=pending.find(w=>w.length===revealer.length);if(twin)take(twin);
        specs.push({maxRow:lowRow,offset:0,word:twin||null,partner:revealer});
      }
    }
    while(pending.length){
      const w=pending.shift(),twin=pending.find(x=>x.length===w.length);
      if(twin){take(twin);specs.push({maxRow:mid-1,offset:null,word:w,partner:twin});continue;}
      if(!middle&&(n-w.length)%2===0){middle=w;continue;}
      if(this.pairsOnly)return this.reject('an answer has no same-length partner for a symmetric pair');
      specs.push({maxRow:mid-1,offset:null,word:w,partner:null});
    }
    if(specs.length>mid-2)return this.reject('too many theme answers for separate rows');
    const fixedRows=middle?[mid]:[];let bestGap=-1,choices=[];
    const search=(k,rows)=>{
      if(k===specs.length){
        const all=fixedRows.concat(rows.flatMap(r=>[r,n-1-r]));let gap=n;
        for(let a=0;a<all.length;a++)for(let b=a+1;b<all.length;b++)gap=Math.min(gap,Math.abs(all[a]-all[b]));
        if(gap>bestGap){bestGap=gap;choices=[rows.slice()];}else if(gap===bestGap)choices.push(rows.slice());
        return;
      }
      for(let r=2;r<=specs[k].maxRow;r++)if(!rows.includes(r)){rows.push(r);search(k+1,rows);rows.pop();}
    };
    search(0,[]);
    if(bestGap<2)return this.reject(specs.some(s=>s.partner&&s.partner.revealer)?'no room for the revealer at the bottom right':'too many theme answers for separate rows');
    const rows=this.pick(choices),rails=[];
    if(middle)rails.push({row:mid,offset:(n-middle.length)/2,word:middle,partner:null});
    specs.forEach((s,k)=>{const L=(s.word||s.partner).length;rails.push({row:rows[k],offset:s.offset===null?Math.floor(this.random()*(n-L+1)):s.offset,word:s.word,partner:s.partner});});
    return rails;
  }
  place(rails) {
    const n=this.n,cells=new Array(n*n).fill(' '),fixed=new Set(),themeCells=[],letters=new Map(),ends=new Set();
    const lay=(r,o,L,word)=>{
      for(let c=o;c<o+L;c++){const i=r*n+c;if(cells[i]==='.')return false;fixed.add(i);}
      for(const c of [o-1,o+L])if(c>=0&&c<n){const i=r*n+c;if(fixed.has(i))return false;cells[i]='.';cells[n*n-1-i]='.';ends.add(i);ends.add(n*n-1-i);}
      if(word){
        themeCells.push({word,cells:Array.from({length:L},(_,k)=>r*n+o+k)});
        // Known letters for the crossing check. A rebus square carries its whole token, so the
        // crossing answer through it must contain every letter of the token at that point.
        for(let k=0;k<L;k++)letters.set(r*n+o+k,word.tokens?word.tokens[k]:word.answer[k]);
      }
      return true;
    };
    for(const rail of rails){
      const L=(rail.word||rail.partner).length;
      if(!lay(rail.row,rail.offset,L,rail.word))return this.reject('theme rails overlap');
      if(rail.row!==(n-1)/2&&!lay(n-1-rail.row,n-rail.offset-L,L,rail.partner))return this.reject('theme rails overlap');
    }
    for(const i of fixed)if(cells[i]==='.'||cells[n*n-1-i]==='.')return this.reject('theme rails overlap');
    // Open runs too short to hold an answer (beside a rail, or cut off by its end squares) become
    // black squares with their partners, repeated until none is left.
    for(let changed=true,guard=0;changed&&guard<n*n;guard++){
      changed=false;
      for(const run of this.runs(cells))if(run.length<3&&!run.some(j=>fixed.has(j))){for(const j of run){cells[j]='.';cells[n*n-1-j]='.';}changed=true;}
    }
    for(const i of fixed)if(cells[i]==='.')return this.reject('theme rails overlap');
    return {cells,fixed,themeCells,letters,ends};
  }
  // Words that fit one run, given the theme letters it crosses; null when the run holds no theme
  // letter or is itself a theme answer (nothing to check). A rebus token widens the pattern.
  fits(run,letters) {
    if(!this.count)return null;
    let known=0;const pattern=run.map(i=>{const c=letters.get(i);if(c)known++;return c||' ';}).join('');
    if(!known||known===run.length)return null;
    if(!this.counts.has(pattern)){if(this.counts.size>50000)this.counts.clear();this.counts.set(pattern,this.count(pattern));}
    return this.counts.get(pattern);
  }
  runs(cells) {
    const n=this.n,out=[];
    for(const down of [false,true])for(let a=0;a<n;a++){
      let run=[];
      for(let b=0;b<=n;b++){const i=down?b*n+a:a*n+b;if(b<n&&cells[i]!=='.')run.push(i);else{if(run.length)out.push(run);run=[];}}
    }
    return out;
  }
  blockRuns(cells) {
    const n=this.n;let worst=0,cost=0;
    for(const down of [false,true])for(let a=0;a<n;a++){
      let run=0;
      for(let b=0;b<=n;b++){const i=down?b*n+a:a*n+b;if(b<n&&cells[i]==='.')run++;else{if(run>3)cost+=8*(run-3);worst=Math.max(worst,run);run=0;}}
    }
    return {worst,cost};
  }
  // Score of a candidate pattern; lower is better. Hard faults (short or unchecked answers, a split
  // grid, crossings with no possible word) cost far more than style faults, so the search below
  // first removes them and then improves word count, open runs, black-square shape and crossings.
  measure(cells,fixed,letters) {
    const n=this.n,runs=this.runs(cells);let style=0,shorts=0,dead=0,threes=0,loose=0;
    for(const r of runs){
      if(r.length<3){shorts+=3-r.length;continue;}
      if(r.length===3)threes++;
      if(r.length>this.cap&&!r.every(j=>fixed.has(j))){loose++;style+=(r.length-this.cap)**2*4;}
      const k=this.fits(r,letters);
      if(k===0)dead++;else if(k!==null)style+=k<4?16:k<12?8:k<40?3:0;
    }
    // Long answers directly beside a theme answer form a stack whose crossings all carry theme letters;
    // those are much harder to fill than their single-slot counts suggest.
    // Two long answers side by side (a stack) are also hard with a familiar-word vocabulary.
    const longAt=new Map();
    for(const r of runs){
      if(r.length<6||r[1]-r[0]!==1)continue;
      const theme=letters.has(r[0])&&letters.has(r[r.length-1]);
      if(!theme){let beside=0;for(const j of r)if(letters.has(j-n)||letters.has(j+n))beside++;if(beside>=4)style+=8*(r.length-4);}
      if(r.length>=7)for(const j of r)longAt.set(j,theme);
    }
    for(const [j,theme] of longAt)if(longAt.has(j+n)&&!(theme&&longAt.get(j+n)))style+=2;
    const parts=this.components(cells),words=runs.length,blocks=cells.filter(c=>c==='.').length;
    const bars=this.blockRuns(cells);style+=bars.cost;
    let clumps=0;for(let y=0;y<n-1;y++)for(let x=0;x<n-1;x++){const i=y*n+x;if(cells[i]==='.'&&cells[i+1]==='.'&&cells[i+n]==='.'&&cells[i+n+1]==='.')clumps++;}
    style+=clumps*3+threes*1.6+Math.max(0,threes-this.threeLimit)*10;
    const under=Math.max(0,this.range[0]-words),over=Math.max(0,words-this.range[1]),extra=Math.max(0,blocks-this.maxBlocks);
    const hard=shorts*120+(parts-1)*150+dead*60+under*25+over*25+extra*25;
    style+=Math.abs(words-this.target)*2;
    return {score:hard+style,hard,shorts,parts,dead,words,blocks,threes,loose,worstBar:bars.worst,runs};
  }
  components(cells) {
    const n=this.n,seen=new Uint8Array(cells.length);let parts=0;
    for(let s=0;s<cells.length;s++){
      if(cells[s]==='.'||seen[s])continue;parts++;seen[s]=1;const todo=[s];
      while(todo.length){const i=todo.pop(),x=i%n;for(const j of [x>0?i-1:-1,x<n-1?i+1:-1,i-n,i+n])if(j>=0&&j<cells.length&&cells[j]!=='.'&&!seen[j]){seen[j]=1;todo.push(j);}}
    }
    return Math.max(1,parts);
  }
  // One attempt: rails, then a bounded annealing search over symmetric black-square pairs (the
  // theme squares and the squares that end each theme answer never change). Returns a layout, or
  // null with the reason recorded.
  // Synchronous form for tools and tests.
  next() {const it=this.attempt();let r;do r=it.next();while(!r.done);return r.value;}
  // The search yields every few hundred moves so a caller can stop or hand back control.
  *attempt() {
    if(this.done)return null;
    this.tries++;
    const rails=this.rails();if(!rails)return null;
    const placed=this.place(rails);if(!placed)return null;
    const {fixed,letters,ends}=placed,n=this.n,N=n*n,half=Math.floor(N/2);
    let cells=placed.cells.slice();
    const movable=[];for(let i=0;i<=half;i++)if(!fixed.has(i)&&!fixed.has(N-1-i)&&!ends.has(i)&&!ends.has(N-1-i))movable.push(i);
    if(!movable.length)return this.reject('the theme answers leave no room for black squares');
    const canMove=new Uint8Array(N);for(const i of movable)canMove[i]=1;
    this.target=this.range[0]+Math.floor(this.random()*(this.range[1]-this.range[0]+1));
    const toggle=(c,i)=>{const v=c[i]==='.'?' ':'.';c[i]=v;c[N-1-i]=v;};
    // Start near a typical density from the rails alone, then anneal.
    const goal=Math.round(this.maxBlocks*0.88);let temp=12;
    for(let guard=0;guard<N&&cells.filter(c=>c==='.').length<goal;guard++){const i=this.pick(movable);if(cells[i]!=='.')toggle(cells,i);}
    let cur=this.measure(cells,fixed,letters),best={cells:cells.slice(),m:cur};
    const steps=n===15?3500:6000;let lastGain=0;const cool=Math.pow(0.3/temp,1/steps);
    for(let step=0;step<steps;step++,temp*=cool){
      if(step%200===199)yield null;
      // Some moves aim at a crossing that cannot be filled or an answer that is too short.
      let i=-1;
      if((cur.dead||cur.shorts)&&this.random()<0.4){
        const near=[];for(const r of cur.runs)if(r.length<3||this.fits(r,letters)===0)for(const j of r){const k=Math.min(j,N-1-j);if(canMove[k])near.push(k);}
        if(near.length)i=this.pick(near);
      }
      if(i<0)i=this.pick(movable);
      toggle(cells,i);
      const m=this.measure(cells,fixed,letters);
      if(m.score<=cur.score||this.random()<Math.exp((cur.score-m.score)/temp)){cur=m;if(m.score<best.m.score){best={cells:cells.slice(),m};lastGain=step;}}
      else toggle(cells,i);
      if(best.m.hard===0&&step-lastGain>700)break;   // settled: no better pattern for a while
    }
    cells=best.cells;const m=best.m;
    if(m.shorts)return this.reject('some answers would be shorter than three letters');
    if(m.parts>1)return this.reject('the black squares would split the grid');
    if(m.dead)return this.reject('a crossing answer would have no word in the list');
    if(m.words<this.range[0]||m.words>this.range[1])return this.reject('word count out of range');
    if(m.blocks>this.maxBlocks)return this.reject('too many black squares');
    if(m.loose)return this.reject('long open runs remain');
    if(m.threes>this.threeLimit)return this.reject('too many three-letter answers');
    if(m.worstBar>3)return this.reject('black-square bars longer than three');
    // Down layouts are the across construction reflected on the main diagonal.
    const down=this.direction==='down'||this.direction==='either'&&this.random()<0.5;
    let out=cells;const T=i=>(i%n)*n+Math.floor(i/n);
    if(down)out=cells.map((_,i)=>cells[T(i)]);
    const plan=placed.themeCells.map(t=>({index:t.word.index,cells:down?t.cells.map(T):t.cells.slice()}));
    const key=out.join('');if(this.seen.has(key))return this.reject('duplicate pattern');
    const rows=[];for(let y=0;y<n;y++)rows.push(out.slice(y*n,(y+1)*n).map(c=>c==='.'?'#':'.').join(''));
    if(this.known.has(rows.join('')))return this.reject('same as a catalog layout');
    this.seen.add(key);this.made++;
    return {id:'generated-'+n+'-'+this.made,name:'New '+n+' × '+n+' layout '+this.made,width:n,height:n,rows,generated:true,plan};
  }
}
