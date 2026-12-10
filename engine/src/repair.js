// Repair workshop. When the constructor's typed letters leave no fill, or the search stalls,
// propose the smallest changes to letters that are not protected. Each proposal carries a
// complete fill that a separate check below verifies before it is offered. Nothing is applied
// here: the app shows the proposal and changes the puzzle only after the constructor approves.
class RepairPlanner {
  constructor(args) {
    if(!allWords.size)throw Error('Load the dictionary first.');
    this.revision=Number(args.revision);this.started=Date.now();
    if(!Number.isSafeInteger(this.revision)||this.revision<0)throw Error('A nonnegative revision is required.');
    const width=Number(args.width),height=Number(args.height);
    if(!Number.isInteger(width)||!Number.isInteger(height)||width<3||height<3||width>21||height>21)throw Error('Grid dimensions must be between 3 and 21.');
    const minScore=args.minScore===undefined?50:Number(args.minScore);
    if(!Number.isFinite(minScore)||minScore<0||minScore>100)throw Error('Invalid minimum score.');
    this.width=width;this.height=height;this.cells=normalizeCells(args.cells,width,height);
    const requested=Array.isArray(args.protectedCells)?args.protectedCells.map(Number):[];
    for(const i of requested)if(!Number.isInteger(i)||i<0||i>=this.cells.length||this.cells[i]==='.')throw Error('A protected square must be an open square of this grid.');
    // Only typed squares need protection; a protected blank square is filled like any other.
    this.protected=Array.from(new Set(requested)).filter(i=>this.cells[i]!==' ').sort((a,b)=>a-b);
    const protectedSet=new Set(this.protected);
    this.maxChanges=Math.max(1,Math.min(2,Number(args.maxChanges)||2));
    this.maxProposals=Math.max(1,Math.min(8,Number(args.maxProposals)||3));
    // A Sunday-sized grid needs longer to refill than a daily one before an attempt counts as unsettled.
    this.perAttemptMs=Math.max(100,Math.min(30000,Number(args.perAttemptMs)||(width*height>225?6000:2500)));
    this.budgetMs=Math.max(100,Math.min(120000,Number(args.budgetMs)||20000));
    this.seed=Number(args.seed)||1;
    this.warm=Array.isArray(args.warmSolution)&&args.warmSolution.length===this.cells.length?args.warmSolution.map(String):null;
    this.profile={minScore,banned:args.banned||[],familiarOnly:args.familiarOnly===true,...(args.profile==='curated'?{profile:'curated'}:{}),
      ...(args.advanced===true?{advanced:true}:{}),...(args.ratings?{ratings:args.ratings}:{})};
    this.advanced=args.advanced===true;
    // Disclosure only: each proposal says whether its fill meets the personal requirements.
    // The repair ranking (fewest changes first) does not change.
    this.policy=args.policy?normalizePolicy(args.policy):null;
    if(this.policy&&this.policy.duplication!=='off'&&!qualityModel)throw Error('Repeated-word checks need the word-quality inputs, which have not been loaded.');
    ensureProfile(minScore,this.profile.banned,profileGate(this.profile),this.advanced,args.ratings||null);
    this.state='searching';this.serial=0;this.proposals=[];this.seen=new Set();this.attempts=0;this.singlesTried=0;this.pairsTried=0;this.retries=0;this.unsettled=[];
    this.provenImpossible=0;this.unresolved=0;this.rejected=0;this.fillableAsIs=null;this.active=null;this.reason=null;this.diagnostics=[];
    this.slots=slotsFor(width,height,this.cells);
    if(this.slots.some(s=>s.cells.length<3)||!connected(width,height,this.cells)){
      this.entries=[];this.bottlenecks=[];this.queue=[];this.totalPairs=0;this.state='invalid_grid';
      this.diagnostics.push({type:'invalid_grid',message:'Repair needs a valid grid: every answer at least three squares and all open squares connected.'});
      return;
    }
    // A fixed rebus is a deliberate multi-letter choice, so repair changes single typed letters only.
    const releasable=i=>this.cells[i]!==' '&&this.cells[i].length===1&&!protectedSet.has(i);
    this.entries=this.slots.map(slot=>({slot,released:slot.cells.filter(releasable)})).filter(e=>e.released.length);
    this.bottlenecks=this.rankBottlenecks();
    // The unchanged grid is tried once first, unless the caller already knows it has no fill.
    this.queue=(args.skipAsIs===true?[]:[[]]).concat(this.entries.map((_,i)=>[i]));
    this.totalPairs=this.maxChanges>1?Math.min(this.entries.length,PAIR_POOL)*(Math.min(this.entries.length,PAIR_POOL)-1)/2:0;
    if(!this.entries.length){
      this.state='nothing_to_change';
      this.diagnostics.push({type:'everything_protected',message:'Every typed letter is protected. Allow repair to change an answer, then search again.'});
    }
  }
  // Candidate domains and crossing dependencies decide the order: releasing an answer that gives
  // an empty or tight crossing slot its candidates back is tried first, and fewer letters first.
  candidatesFor(slot,cells) {
    const pattern=slot.cells.map(i=>cells[i]).join('');
    if(!pattern.includes(' '))return null;
    return WordDB.numMatches(slot.expandedLength,WordDB.matchingBitmap(pattern));
  }
  rankBottlenecks() {
    const counts=new Map();
    const fixedWords=new Map();
    for(const slot of this.slots){
      const n=this.candidatesFor(slot,this.cells);
      if(n!==null)counts.set(slot.index,n);
      else{const word=slot.pattern;fixedWords.set(word,(fixedWords.get(word)||[]).concat(slot.index));}
    }
    const duplicated=new Set();for(const list of fixedWords.values())if(list.length>1)for(const i of list)duplicated.add(i);
    const byCell=new Map();for(const slot of this.slots)for(const i of slot.cells){if(!byCell.has(i))byCell.set(i,[]);byCell.get(i).push(slot);}
    for(const entry of this.entries){
      const affected=new Set();for(const i of entry.released)for(const slot of byCell.get(i))affected.add(slot);
      const released=new Set(entry.released);const cells=this.cells.map((c,i)=>released.has(i)?' ':c);
      let before=Infinity,after=Infinity,clears=duplicated.has(entry.slot.index);
      for(const slot of affected){
        if(counts.has(slot.index))before=Math.min(before,counts.get(slot.index));
        else if(duplicated.has(slot.index))clears=true;
        const n=this.candidatesFor(slot,cells);if(n!==null)after=Math.min(after,n);
      }
      entry.rank=[before===0&&after>0||clears?0:1,before,entry.released.length,-after,entry.slot.index];
    }
    this.entries.sort((a,b)=>{for(let k=0;k<a.rank.length;k++)if(a.rank[k]!==b.rank[k])return a.rank[k]<b.rank[k]?-1:1;return 0;});
    return this.slots.filter(s=>counts.has(s.index)).map(s=>({number:s.number,direction:s.direction,pattern:s.pattern,candidates:counts.get(s.index)}))
      .sort((a,b)=>a.candidates-b.candidates||a.number-b.number||a.direction-b.direction).slice(0,5);
  }
  pairs() {
    const pool=Math.min(this.entries.length,PAIR_POOL),list=[];
    for(let a=0;a<pool;a++)for(let b=a+1;b<pool;b++)list.push([a,b]);
    return list.sort((x,y)=>x[0]+x[1]-(y[0]+y[1])||x[0]-y[0]);
  }
  begin(set) {
    const released=new Set();for(const e of set)for(const i of this.entries[e].released)released.add(i);
    const cells=this.cells.map((c,i)=>released.has(i)?' ':c);
    this.attempts++;if(set.retry)this.retries++;else if(set.length===1)this.singlesTried++;else if(set.length===2)this.pairsTried++;
    this.active={set,released,started:Date.now()};
    // The warm fill is a disposable hint; an empty one keeps earlier attempts from leaking in.
    this.consume(start({revision:this.revision,width:this.width,height:this.height,cells,warmSolution:this.warm||[],
      ...this.profile,seed:this.seed+this.attempts,reroll:false},true));
  }
  consume(snap) {
    if(snap.solution){this.offer(snap);this.end();}
    else if(!snap.searching){if(snap.state==='impossible')this.provenImpossible++;else this.unsettle();this.end();}
    else if(Date.now()-this.active.started>=this.perAttemptMs){this.unsettle();this.end();}
  }
  // An unsettled single change gets one more try with a fresh seed before any pair: fill times on a
  // large grid are heavy-tailed, so a second seed often settles quickly what the first could not.
  unsettle(){this.unresolved++;const set=this.active.set;if(set.length===1&&!set.retry){const again=[set[0]];again.retry=true;this.unsettled.push(again);}}
  end(){runner=null;this.active=null;}
  offer(snap) {
    const solution=snap.solution,verdict=this.verify(solution);
    if(!verdict.valid){this.rejected++;this.diagnostics.push({type:'invalid_result',message:'A repair fill failed the separate check and was discarded.',details:verdict.failures});return;}
    const changedCells=[];for(let i=0;i<solution.length;i++)if(this.cells[i]!==' '&&this.cells[i]!=='.'&&solution[i]!==this.cells[i])changedCells.push(i);
    if(!changedCells.length){this.fillableAsIs={solution:solution.slice(),validation:snap.validation};return;}
    const key=changedCells.map(i=>i+':'+solution[i]).join('|');
    if(this.seen.has(key))return;
    this.seen.add(key);
    const changed=new Set(changedCells);
    const changes=this.slots.filter(s=>s.cells.some(i=>changed.has(i))).map(s=>({number:s.number,direction:s.direction,cells:s.cells.slice(),
      before:s.cells.map(i=>this.cells[i]===' '?'·':this.cells[i]).join(''),after:s.cells.map(i=>solution[i]).join(''),
      changedCells:s.cells.filter(i=>changed.has(i))}));
    if(this.advanced)for(const c of changes)if(eligible.has(c.after))c.quality=qualityOf(c.after);
    const proposal={id:'repair-'+(++this.serial),revision:this.revision,changes,changedCells,
      protectedCells:this.protected.slice(),released:Array.from(this.active.released).sort((a,b)=>a-b),solution:solution.slice(),
      disruption:{letters:changedCells.length,answers:changes.length},validation:snap.validation,verification:verdict,verified:true};
    // Changed squares stay typed letters, so they count as the constructor's own answers.
    if(this.policy)proposal.policy=evaluatePolicy(solution,{cells:this.cells.map((c,i)=>c===' '||c==='.'?c:solution[i]),slots:this.slots,policy:this.policy});
    this.proposals.push(proposal);
    const quality=p=>this.advanced?(p.validation.averageQuality||0):(p.validation.averageWordScore||0);
    this.proposals.sort((a,b)=>a.disruption.letters-b.disruption.letters||a.disruption.answers-b.disruption.answers||quality(b)-quality(a));
    this.proposals.forEach((p,i)=>{p.rank=i+1;});
  }
  // Written separately from the search and its validator: entries are rebuilt from the proposed
  // fill itself, and every protected and every other kept letter is compared with the request.
  verify(solution) {
    const failures=[],w=this.width,h=this.height,cells=this.cells,released=this.active.released;
    if(!Array.isArray(solution)||solution.length!==cells.length)return {valid:false,failures:['wrong-size']};
    for(let i=0;i<cells.length;i++){
      const want=cells[i],got=solution[i];
      if(want==='.'){if(got!=='.')failures.push('block-changed:'+i);continue;}
      if(typeof got!=='string'||!/^[A-Z]+$/.test(got))failures.push('incomplete:'+i);
      else if(released.has(i)){if(got.length!==1)failures.push('width:'+i);}
      else if(want!==' '){if(got!==want)failures.push(this.protected.includes(i)?'protected-changed:'+i:'kept-letter-changed:'+i);}
      else if(got.length!==1)failures.push('width:'+i);
    }
    if(failures.length)return {valid:false,failures};
    const words=[];
    const run=(start,dx,dy)=>{const out=[];let x=start%w,y=Math.floor(start/w);while(x<w&&y<h&&cells[y*w+x]!=='.'){out.push(y*w+x);x+=dx;y+=dy;}return out;};
    for(let i=0;i<cells.length;i++){
      if(cells[i]==='.')continue;const x=i%w,y=Math.floor(i/w);
      if(x===0||cells[i-1]==='.')words.push(run(i,1,0));
      if(y===0||cells[i-w]==='.')words.push(run(i,0,1));
    }
    const used=new Set();let exceptions=0;
    for(const run of words){
      if(run.length<3){failures.push('short:'+run[0]);continue;}
      const word=run.map(i=>solution[i]).join('');
      if(used.has(word))failures.push('duplicate:'+word);used.add(word);
      // An answer made only of the constructor's own unchanged letters is theirs to keep.
      const typed=run.every(i=>cells[i]!==' '&&solution[i]===cells[i]);
      if(!eligible.has(word)){if(typed)exceptions++;else failures.push('ineligible:'+word);}
    }
    return {valid:failures.length===0,failures,answers:words.length,typedExceptions:exceptions};
  }
  finish(reason) {
    this.end();this.reason=reason;
    if(this.fillableAsIs)this.state='fillable_as_is';
    else if(this.proposals.length)this.state='complete';
    else this.state=reason==='budget'?'budget_reached':'no_repair_found';
  }
  step(args={}) {
    if(args.revision!==undefined&&Number(args.revision)!==this.revision)return this.snapshot({stale:true});
    if(this.state!=='searching')return this.snapshot();
    const slice=Math.max(1,Math.min(50,Number(args.budgetMs)||18)),end=Date.now()+slice;
    do{
      // A fill that keeps every typed letter means no repair is needed.
      if(this.fillableAsIs){this.finish('fillable');break;}
      if(this.proposals.length>=this.maxProposals){this.finish('enough');break;}
      if(Date.now()-this.started>=this.budgetMs){this.finish('budget');break;}
      if(!this.active){
        // Single-answer changes come first; combinations only when no single change works.
        if(!this.queue.length&&!this.proposals.length&&this.unsettled.length){this.queue=this.unsettled;this.unsettled=[];}
        if(!this.queue.length&&!this.pairsQueued&&!this.proposals.length&&this.totalPairs){this.queue=this.pairs();this.pairsQueued=true;}
        if(!this.queue.length){this.finish('exhausted');break;}
        this.begin(this.queue.shift());
      }else this.consume(step({revision:this.revision,budgetMs:Math.max(1,Math.min(18,end-Date.now()))}));
    }while(this.state==='searching'&&Date.now()<end);
    return this.snapshot();
  }
  cancel(){this.end();this.state='cancelled';return this.snapshot();}
  snapshot(extra={}) {
    const diagnostics=this.diagnostics.slice();
    if(this.state==='budget_reached'||this.state==='complete'&&this.reason==='budget')diagnostics.push({type:'bounded_repair_search',message:'The search allowance ended before every change in scope was tried. This does not prove that no other repair exists.'});
    if(this.state==='no_repair_found')diagnostics.push(this.unresolved?
      {type:'bounded_repair_search',message:'No repair was found. Some changes could not be settled within their allowance, so this does not prove that none exists.'}:
      {type:'repair_ruled_out',message:'Every change in scope was ruled out with the protected squares and current wordlist. Allow repair to change more answers to widen the search.'});
    if(this.state==='fillable_as_is')diagnostics.push({type:'fillable_as_is',message:'The grid can be filled without changing any typed letter.'});
    return {ok:true,mode:'repair',revision:this.revision,state:this.state,searching:this.state==='searching',elapsedMs:Date.now()-this.started,
      budgetMs:this.budgetMs,perAttemptMs:this.perAttemptMs,maxChanges:this.maxChanges,maxProposals:this.maxProposals,
      scope:{changeableAnswers:this.entries.length,releasableLetters:new Set(this.entries.flatMap(e=>e.released)).size,protectedCells:this.protected.slice()},
      tried:{attempts:this.attempts,singles:this.singlesTried,totalSingles:this.entries.length,retries:this.retries,pairs:this.pairsTried,totalPairs:this.totalPairs},
      provenImpossible:this.provenImpossible,unresolved:this.unresolved,bottlenecks:this.bottlenecks,
      proposals:this.proposals,fillableAsIs:this.fillableAsIs,diagnostics,
      ranking:'Fewest changed letters, then fewest changed answers, then '+(this.advanced?'Advanced word quality':'source score')+
        '. Only fills that passed the separate check are listed; they are the best found within this scope and allowance, not a global optimum.',...extra};
  }
}
const PAIR_POOL=10;
