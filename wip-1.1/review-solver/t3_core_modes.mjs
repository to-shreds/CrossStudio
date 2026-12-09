// T3: the search core (fill2.js) against brute force, covering the options the runner uses:
// complete search with a letter requirement (needLetters), with a repeat-family rule (keysOf,
// allowed), with an accept filter, with required words, time-sliced under a fast counted clock
// (every step returns after 8 loop ticks), and two searches interleaved on one lexicon and one
// random generator. Usage: node t3_core_modes.mjs [cases] [seed0] [original|p1]
import vm from 'node:vm';
import {slotsFor,seeded,brute,checkFill,show} from './lib.mjs';
import {fill2Original,fill2P1} from './patched.mjs';
const CASES=Number(process.argv[2]||500),SEED0=Number(process.argv[3]||1),VARIANT=process.argv[4]||'original';
const ctx=vm.createContext({});
// Counted clock, 1 ms per Date.now() call: a step(1) returns at its first clock check.
vm.runInContext(`(()=>{const Real=Date;let calls=0;const now=()=>calls++;globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};})();`,ctx);
vm.runInContext((VARIANT==='p1'?fill2P1:fill2Original)+'\nglobalThis.Fill2=Fill2;',ctx);
const Fill2=ctx.Fill2;

const TEMPLATES=[
  [5,5,'.   .|     |     |     |.   .'],[5,5,'..   |.    |     |    .|   ..'],[5,5,'   ..|    .|     |.    |..   '],
  [6,6,'.    .|      |      |      |      |.    .'],[7,5,'   .   |   .   |       |   .   |   .   '],[7,3,'   .   |   .   |   .   '],
  [3,3,'   |   |   '],[4,3,'    |    |    '],[4,4,'    |    |    |    '],[5,3,'     |     |     '],[3,5,'   |   |   |   |   '],[5,4,'     |     |     |     '],[4,5,'    |    |    |    |    '],[6,3,'      |      |      ']
];
function instance(rnd){
  const t=TEMPLATES[Math.floor(rnd()*TEMPLATES.length)];
  const w=t[0],h=t[1],cells=t[2].split('|').join('').split('');
  const alphabet='ABCDEFGH'.slice(0,2+Math.floor(rnd()*5));
  const lengths=Array.from(new Set(slotsFor(w,h,cells).map(s=>s.cells.length)));
  const words=new Set();
  // Plant 0..2 fills so that instances with few fills are common, then add noise words.
  const plants=Math.floor(rnd()*3);
  for(let p=0;p<plants;p++){
    const g=cells.map(c=>c==='.'?'.':alphabet[Math.floor(rnd()*alphabet.length)]);
    for(const s of slotsFor(w,h,cells))words.add(s.cells.map(i=>g[i]).join(''));
  }
  for(const L of lengths){
    const total=Math.pow(alphabet.length,L);
    const target=Math.max(1,Math.min(260,Math.floor(total*[0.03,0.08,0.2,0.4][Math.floor(rnd()*4)]*(0.5+rnd()))));
    let n=0,guard=0;while(n<target&&guard++<target*4){let x='';for(let k=0;k<L;k++)x+=alphabet[Math.floor(rnd()*alphabet.length)];if(!words.has(x)){words.add(x);n++;}}
  }
  const lockShare=rnd()<0.5?0:rnd()*0.35;
  for(let i=0;i<cells.length;i++)if(cells[i]===' '&&rnd()<lockShare)cells[i]=alphabet[Math.floor(rnd()*alphabet.length)];
  return {w,h,cells,alphabet,words};
}
const stats={variant:VARIANT,cases:0,skipped:0,failures:0};
const bump=k=>{stats[k]=(stats[k]||0)+1;};
const fail=(msg,info)=>{stats.failures++;bump('F:'+msg);if(stats.failures<=12)console.log('FAIL '+msg+' '+JSON.stringify(info));};
const runSearch=(s,budget=1,limit=400000)=>{let guard=0;while(!s.completed&&guard++<limit)s.step(budget);return s.completed;};

for(let c=0;c<CASES;c++){
  const seed=SEED0+c,rnd=seeded(seed*13+5);
  const {w,h,cells,alphabet,words}=instance(rnd);
  const slots=slotsFor(w,h,cells),list=Array.from(words);
  const lockedSlot=slots.map(s=>s.cells.every(i=>cells[i]!==' '));
  // Two entirely locked answers that are the same word: the adapter rejects the grid before any search (duplicate_fixed), so the core never sees it.
  {const lockedWords=slots.filter((s,a)=>lockedSlot[a]).map(s=>s.cells.map(i=>cells[i]).join(''));if(new Set(lockedWords).size!==lockedWords.length){stats.skipped++;continue;}}
  const fills=[];
  const all=brute(w,h,cells,words,{limitNodes:300000,onFill:(g,answers)=>{fills.push({g,answers});return fills.length>3000;}});
  if(all.overflow||all.stopped){stats.skipped++;continue;}
  stats.cases++;
  const lex=new Fill2.Lexicon(list.map(x=>[x,Math.floor(rnd()*100)]));
  const info={seed,w,h,grid:show(cells,w),words:list.length,fills:fills.length};
  const mk=(opts,rs)=>new Fill2.FillSearch(lex,w,h,cells,slots,{random:seeded(rs),...opts});

  // a. letter requirement
  {
    let need=0;const pick=1+Math.floor(rnd()*3);
    for(let k=0;k<pick;k++)need|=1<<(rnd()<0.1?25:alphabet.charCodeAt(Math.floor(rnd()*alphabet.length))-65);
    const has=g=>{let m=0;for(const t of g)if(t!=='.')for(const ch of t)m|=1<<(ch.charCodeAt(0)-65);return (m&need)===need;};
    const truth=fills.some(f=>has(f.g));
    const s=mk({complete:true,needLetters:need},seed+1);
    if(!runSearch(s))bump('need_unfinished');
    else if(s.solution){bump('need_fill');if(checkFill(s.solution,w,h,cells,words).length||!has(s.solution))fail('needLetters: invalid fill',{...info,need,solution:show(s.solution,w)});}
    else{bump('need_proof');if(truth)fail('needLetters: proof but a fill with the letters exists',{...info,need,failReason:s.failReason});}
  }
  // b. repeat-family rule: family key = first two letters; some keys and words allowed
  {
    const allowed=new Set();
    if(rnd()<0.4)for(const x of list)if(rnd()<0.05)allowed.add(x);
    if(rnd()<0.4)for(const x of list)if(rnd()<0.05)allowed.add(x.slice(0,2));
    const keysOf=x=>[x,x.slice(0,2)];
    const okFill=f=>{
      for(let a=0;a<slots.length;a++){
        if(lockedSlot[a])continue;
        const x=f.answers[a];if(allowed.has(x))continue;
        for(const k of keysOf(x)){
          if(allowed.has(k))continue;
          for(let b=0;b<slots.length;b++){if(b===a)continue;const y=f.answers[b];if(allowed.has(y))continue;if(keysOf(y).includes(k))return false;}
        }
      }
      return true;
    };
    const truth=fills.some(okFill);
    const s=mk({complete:true,keysOf,allowed},seed+2);
    if(!runSearch(s))bump('keys_unfinished');
    else if(s.solution){bump('keys_fill');const answers=slots.map(sl=>sl.cells.map(i=>s.solution[i]).join(''));if(checkFill(s.solution,w,h,cells,words).length||!okFill({answers}))fail('keysOf: invalid fill',{...info,solution:show(s.solution,w)});}
    else{bump('keys_proof');if(truth)fail('keysOf: proof but a fill without a family repeat exists',{...info,failReason:s.failReason});}
    // The same rule in an ordinary search that turns complete every second run.
    const o=mk({keysOf,allowed,proofEvery:2,restartBase:2,phase:2},seed+3);
    if(!runSearch(o,1,60000))bump('keys_ordinary_unfinished');
    else if(o.solution){bump('keys_ordinary_fill');const answers=slots.map(sl=>sl.cells.map(i=>o.solution[i]).join(''));if(checkFill(o.solution,w,h,cells,words).length||!okFill({answers}))fail('keysOf ordinary: invalid fill',{...info,solution:show(o.solution,w)});}
    else{bump('keys_ordinary_proof');if(truth)fail('keysOf ordinary: proof but a fill without a family repeat exists',{...info,restarts:o.restarts});}
  }
  // c. accept filter
  {
    const pred=g=>{let n=0;for(let i=0;i<g.length;i++)if(g[i]!=='.')n+=g[i].charCodeAt(0)*(i+1);return n%3===seed%3;};
    const truth=fills.some(f=>pred(f.g));
    const s=mk({complete:true,accept:sol=>pred(sol)},seed+4);
    if(!runSearch(s))bump('accept_unfinished');
    else if(s.solution){bump('accept_fill');if(checkFill(s.solution,w,h,cells,words).length||!pred(s.solution))fail('accept: invalid fill',{...info});}
    else{bump('accept_proof');if(truth)fail('accept: proof but an accepted fill exists',{...info});}
  }
  // d. two searches interleaved on one random generator: required words, and plain
  {
    const required=[];
    const n=1+Math.floor(rnd()*2);
    for(let k=0;k<n;k++){const word=list[Math.floor(rnd()*list.length)];if(!required.some(r=>r.word===word))required.push({word,slots:slots.filter(sl=>sl.expandedLength===word.length).map(sl=>sl.index)});}
    const req=required.map(r=>r.word);
    const truthReq=fills.some(f=>req.every(r=>f.answers.includes(r)));
    const shared=seeded(seed+9);
    const A=new Fill2.FillSearch(lex,w,h,cells,slots,{random:shared,complete:true,required});
    const B=new Fill2.FillSearch(lex,w,h,cells,slots,{random:shared,proofEvery:3,restartBase:3,phase:2,required});
    const C=new Fill2.FillSearch(lex,w,h,cells,slots,{random:shared});
    C.startRegion(slots.map(sl=>sl.index).filter(()=>rnd()<0.6));
    let guard=0;
    while((!A.completed||!B.completed||!C.regionDone)&&guard++<300000){if(!A.completed)A.step(1);if(!B.completed)B.step(1);if(!C.regionDone)C.stepRegion(1);}
    for(const [name,s] of [['interleaved complete',A],['interleaved ordinary',B]]){
      if(!s.completed){bump(name+' unfinished');continue;}
      if(s.solution){bump(name+' fill');if(checkFill(s.solution,w,h,cells,words,{required:req}).length)fail(name+': invalid fill',{...info,req,solution:show(s.solution,w)});if(!truthReq)fail(name+': fill found but brute force has none',{...info,req});}
      else{bump(name+' proof');if(truthReq)fail(name+': proof but a fill with the required words exists',{...info,req,failReason:s.failReason});}
    }
    if(!C.regionDone)bump('interleaved region unfinished');
    else if(C.regionProof){bump('interleaved region proof');if(fills.length)fail('interleaved region: proof but a fill exists',info);}
    else bump('interleaved region open');
  }
}
console.log(JSON.stringify(stats));
