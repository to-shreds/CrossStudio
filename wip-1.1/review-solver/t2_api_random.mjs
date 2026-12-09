// T2: the whole runner through the public API (solver 2) against brute force on tiny random
// requests: random locks, rebus squares, required words (listed, custom, with and without direction
// limits, placeable or not), hints (a real fill, random letters, garbage), reroll, policies, and
// counted clocks of different speeds so that the plain, complete and prove racers start on small
// grids. Usage: node t2_api_random.mjs [cases] [seed0] [original|p1] [dup]
import {loadEngine,runToEnd,slotsFor,seeded,brute,checkFill,show} from './lib.mjs';
import {bundleOriginal,bundleP1} from './patched.mjs';
const CASES=Number(process.argv[2]||300),SEED0=Number(process.argv[3]||1),VARIANT=process.argv[4]||'original',DUP=process.argv[5]==='dup';
const source=VARIANT==='p1'?bundleP1:bundleOriginal;
const TEMPLATES=[
  [3,3,'   |   |   '],[4,3,'    |    |    '],[4,4,'    |    |    |    '],[5,3,'     |     |     '],[3,5,'   |   |   |   |   '],[5,4,'     |     |     |     '],
  [6,3,'      |      |      '],[5,5,'.   .|     |     |     |.   .'],[5,5,'..   |.    |     |    .|   ..'],[5,5,'     |     |     |     |     '],
  [11,4,'           |           |           |           '],[12,3,'            |            |            '],[9,3,'         |         |         '],
  [6,6,'.    .|      |      |      |      |.    .'],[7,6,'...    |...    |       |       |    ...|    ...'],[8,5,'...     |        |        |        |     ...'],
  [7,7,'...   .|...    |       |       |       |    ...|.   ...'],[13,3,'             |             |             ']
];
const stats={variant:VARIANT,dup:DUP,cases:0,skipped:0,failures:0};
const bump=k=>{stats[k]=(stats[k]||0)+1;};
const fail=(msg,info)=>{stats.failures++;bump('F:'+msg);if(stats.failures<=14)console.log('FAIL '+msg+' '+JSON.stringify(info));};
const quality={qualityTokens:'AAA;50',phraseLemmas:'AAA AAA',scoreCorrections:''};

for(let c=0;c<CASES;c++){
  const seed=SEED0+c,rnd=seeded(seed*17+11);
  const t=TEMPLATES[Math.floor(rnd()*TEMPLATES.length)];
  const w=t[0],h=t[1],cells=t[2].split('|').join('').split('');
  const alphabet=(DUP?'ADES':'ABCDEFGH').slice(0,DUP?4:2+Math.floor(rnd()*5));
  const base=slotsFor(w,h,cells);
  const lengths=Array.from(new Set(base.map(s=>s.cells.length)));
  const words=new Set();
  const plants=Math.floor(rnd()*3);let planted=null;
  for(let p=0;p<plants;p++){
    const g=cells.map(ch=>ch==='.'?'.':alphabet[Math.floor(rnd()*alphabet.length)]);
    for(const s of base)words.add(s.cells.map(i=>g[i]).join(''));
    planted=g;
  }
  for(const L of lengths){
    const total=Math.pow(alphabet.length,L);
    const target=Math.max(1,Math.min(220,Math.floor(total*[0.02,0.06,0.15,0.35][Math.floor(rnd()*4)]*(0.5+rnd()))));
    let n=0,guard=0;while(n<target&&guard++<target*4){let x='';for(let k=0;k<L;k++)x+=alphabet[Math.floor(rnd()*alphabet.length)];if(!words.has(x)){words.add(x);n++;}}
  }
  // Locks: single letters, sometimes taken from the planted fill; now and then one rebus square.
  const lockShare=rnd()<0.45?0:rnd()*0.3;
  for(let i=0;i<cells.length;i++)if(cells[i]===' '&&rnd()<lockShare)cells[i]=planted&&rnd()<0.7?planted[i]:alphabet[Math.floor(rnd()*alphabet.length)];
  let rebus=false;
  if(rnd()<0.12){
    const open=cells.map((ch,i)=>ch===' '?i:-1).filter(i=>i>=0);
    if(open.length){const i=open[Math.floor(rnd()*open.length)];cells[i]=alphabet[Math.floor(rnd()*alphabet.length)]+alphabet[Math.floor(rnd()*alphabet.length)];rebus=true;
      // words that can run through the rebus square
      const s2=slotsFor(w,h,cells);
      for(const s of s2)if(s.cells.includes(i)){for(let k=0;k<6;k++){let x='';for(let p=0;p<s.cells.length;p++)x+=s.cells[p]===i?cells[i]:alphabet[Math.floor(rnd()*alphabet.length)];words.add(x);}}}
  }
  const slots=slotsFor(w,h,cells);
  if(slots.some(s=>s.expandedLength>21))continue;
  const lockedSlot=slots.map(s=>s.cells.every(i=>cells[i]!==' '));
  {const lw=slots.filter((s,a)=>lockedSlot[a]).map(s=>s.pattern);if(new Set(lw).size!==lw.length){stats.skipped++;continue;}}
  const list=Array.from(words).filter(x=>x.length>=3&&x.length<=21);
  const wordSet=new Set(list);
  // Required words.
  const required=[],custom=new Set(),requiredSlots=new Map();
  if(rnd()<0.45){
    const n=1+Math.floor(rnd()*2);
    for(let k=0;k<n;k++){
      let word;
      const s=slots[Math.floor(rnd()*slots.length)];
      if(rnd()<0.3){word='';for(let p=0;p<s.expandedLength;p++)word+=alphabet[Math.floor(rnd()*alphabet.length)];}
      else{const pool=list.filter(x=>x.length===s.expandedLength);if(!pool.length)continue;word=pool[Math.floor(rnd()*pool.length)];}
      if(required.some(r=>r.word===word))continue;
      const item={word};
      if(rnd()<0.3)item.direction=rnd()<0.5?0:1;
      required.push(item);
      if(!wordSet.has(word))custom.add(word);
      requiredSlots.set(word,new Set(slots.filter(x=>x.expandedLength===word.length&&(item.direction===undefined||x.direction===item.direction)).map(x=>x.index)));
    }
  }
  const reqWords=required.map(r=>r.word);
  // Truth: every fill (bounded), under the strict reading of the limits and under the loose one.
  const fills=[];
  const all=brute(w,h,cells,wordSet,{custom,limitNodes:150000,onFill:(g,answers)=>{fills.push({g,answers});return fills.length>800;}});
  if(all.overflow||all.stopped){stats.skipped++;continue;}
  const strictOK=f=>reqWords.every(r=>f.answers.some((x,a)=>x===r&&(requiredSlots.get(r).has(a)||lockedSlot[a])));
  const looseOK=f=>reqWords.every(r=>f.answers.includes(r));
  const anyStrict=fills.some(strictOK),anyLoose=fills.some(looseOK);
  // Hints.
  let hints=null;const hintKind=Math.floor(rnd()*4);
  if(hintKind===1&&fills.length)hints=fills[Math.floor(rnd()*fills.length)].g.slice();
  else if(hintKind===2)hints=cells.map(ch=>ch==='.'?'.':alphabet[Math.floor(rnd()*alphabet.length)]);
  else if(hintKind===3)hints=cells.map(ch=>ch==='.'?'.':rnd()<0.3?'':rnd()<0.5?'J':alphabet[Math.floor(rnd()*alphabet.length)]);
  const pangram=['off','off','prefer','require'][Math.floor(rnd()*4)];
  const duplication=DUP?['prefer','require','require'][Math.floor(rnd()*3)]:'off';
  const policy={pangram,duplication,intensity:['quick','balanced'][Math.floor(rnd()*2)],budgetMs:[3000,20000,600000][Math.floor(rnd()*3)]};
  const rate=[1/8,1,8][Math.floor(rnd()*3)];
  const request={op:'start',solver:2,revision:1,width:w,height:h,cells,seed,policy,...(required.length?{required}:{}),...(hints?{hints}:{}),...(rnd()<0.2?{reroll:true}:{})};
  const info={seed,w,h,grid:show(cells,w),words:list.length,fills:fills.length,required,policy,rate,hintKind};
  let call,s;
  try{
    call=loadEngine(list.map(x=>x+';'+(50+Math.floor(rnd()*50))).join('\n'),DUP?quality:{},{rate},source);
    const first=call({op:'start',...request});
    if(first.ok===false){fail('start error: '+first.error,info);continue;}
    s=runToEnd(call,1,{maxSteps:300000});
  }catch(e){fail('exception '+e.message,info);continue;}
  stats.cases++;
  if(s.searching){fail('still searching after 300000 steps',info);continue;}
  bump('state:'+s.state);
  const types=(s.diagnostics||[]).map(d=>d.type+(d.required?':required':d.area?':area':''));
  if(s.state==='impossible'){
    const proof=types.join(',')||'none';bump('impossible via '+proof);
    if(s.solution)fail('impossible with a solution',info);
    if(anyStrict)fail('IMPOSSIBLE but a fill exists (strict limits)',{...info,diagnostics:s.diagnostics,example:show(fills.find(strictOK).g,w)});
    else if(anyLoose)bump('impossible; a fill exists only outside the direction limit');
  }else if(s.state==='complete'){
    const f=checkFill(s.solution,w,h,cells,wordSet,{custom,required:reqWords});
    if(f.length)fail('invalid fill returned',{...info,failures:f,solution:show(s.solution,w)});
    else{
      const answers=slots.map(sl=>sl.cells.map(i=>s.solution[i]).join(''));
      if(!strictOK({answers}))fail('fill ignores a required word direction limit',{...info,solution:show(s.solution,w)});
    }
    if(!s.validation||!s.validation.valid)fail('complete without a valid validation',info);
    if(s.policyState==='impossible'){
      bump('policy impossible');
      // Judge every brute-force fill with the engine's own report.
      let better=null;
      for(const fl of fills){if(!looseOK(fl))continue;const r=call({op:'policyReport',policy,solution:fl.g});if(r.ok&&r.policy.qualifies){better=fl;break;}}
      if(better)fail('POLICY PROOF but a qualifying fill exists',{...info,shown:show(s.solution,w),qualifying:show(better.g,w),policyDiagnostics:s.policyDiagnostics.map(d=>d.type+(d.cause?'/'+d.cause:''))});
    }else if(s.policyDiagnostics.some(d=>d.type==='requirements_impossible')&&s.policy.qualifies)fail('qualified fill shown together with a requirements_impossible diagnostic',{...info,shown:show(s.solution,w)});
    const letters=s.policyDiagnostics.find(d=>d.type==='pangram_impossible');
    if(letters){const used=new Set();for(const fl of fills)for(const tok of fl.g)if(tok!=='.')for(const ch of tok)used.add(ch);const wrong=letters.letters.filter(L=>used.has(L));if(wrong.length)fail('pangram_impossible names a letter some fill holds',{...info,wrong});}
    if(s.policy.qualifies!==true&&s.policyState==='qualified')fail('qualified without qualifies',info);
  }else if(s.state==='no_completion_found'){
    if(anyStrict)bump('no_completion_found although a fill exists');
    if(s.policyDiagnostics.some(d=>d.type==='invalid_result'))bump('invalid_result diagnostics');
  }else fail('unexpected state '+s.state,info);
  if(s.policyDiagnostics&&s.policyDiagnostics.some(d=>d.type==='invalid_result')){bump('runs with invalid_result');if((stats['runs with invalid_result']||0)<=3)console.log('NOTE invalid_result '+JSON.stringify({...info,state:s.state,shown:s.solution&&show(s.solution,w),diag:s.policyDiagnostics.filter(d=>d.type==='invalid_result').slice(0,2)}));}
  if(call.randomCalls()>0)fail('Math.random was called '+call.randomCalls()+' times',info);
}
console.log(JSON.stringify(stats,null,1));
