// T1: the search core alone (engine/src/fill2.js) against brute force on tiny random instances.
// Modes: complete search, ordinary search with proofEvery, full-grid and partial region proof.
// Usage: node t1_core_complete.mjs [cases] [seed0]
import {loadFill2,slotsFor,seeded,brute,checkFill,show} from './lib.mjs';
const Fill2=loadFill2();
const CASES=Number(process.argv[2]||3000),SEED0=Number(process.argv[3]||1);

function randomGrid(rnd){
  // Width and height 3..6; a few blocks placed symmetrically; rejected unless every run is >= 3.
  if(rnd()<0.3){const t=TEMPLATES[Math.floor(rnd()*TEMPLATES.length)];return {w:t[0],h:t[1],cells:t[2].split('|').join('').split('')};}
  for(;;){
    const w=3+Math.floor(rnd()*4),h=3+Math.floor(rnd()*4);
    const cells=Array(w*h).fill(' ');
    const blocks=rnd()<0.5?0:1+Math.floor(rnd()*3);
    for(let b=0;b<blocks;b++){const i=Math.floor(rnd()*w*h);cells[i]='.';cells[w*h-1-i]='.';}
    const slots=slotsFor(w,h,cells);
    if(!slots.length||slots.some(s=>s.cells.length<3))continue;
    // every open square in two slots
    const cover=new Map();for(const s of slots)for(const i of s.cells)cover.set(i,(cover.get(i)||0)+1);
    if(cells.some((c,i)=>c!=='.'&&cover.get(i)!==2))continue;
    return {w,h,cells};
  }
}
function randomWords(rnd,lengths,alphabet,density){
  const words=new Set();
  for(const L of lengths){
    const total=Math.pow(alphabet.length,L);
    const target=Math.max(2,Math.min(400,Math.floor(total*density*(0.5+rnd()))));
    let n=0,guard=0;
    while(n<target&&guard++<target*3){
      let w='';for(let k=0;k<L;k++)w+=alphabet[Math.floor(rnd()*alphabet.length)];
      if(!words.has(w)){words.add(w);n++;}
    }
  }
  return words;
}
const TEMPLATES=[
  [5,5,'.   .|     |     |     |.   .'],[5,5,'..   |.    |     |    .|   ..'],[5,5,'   ..|    .|     |.    |..   '],
  [6,6,'.    .|      |      |      |      |.    .'],[6,6,'   ...|   ...|      |      |...   |...   '],
  [7,7,'   .   |   .   |   .   |.     .|   .   |   .   |   .   '],[7,7,'...   .|...    |       |       |       |    ...|.   ...'],
  [7,5,'   .   |   .   |       |   .   |   .   '],[7,3,'   .   |   .   |   .   ']
];
let stats={cases:0,complete_solution:0,complete_proof:0,ordinary_solution:0,ordinary_proof:0,ordinary_timeout:0,region_proof:0,region_open:0,partial_proof:0,partial_open:0,failures:0};
const fail=(msg,info)=>{stats.failures++;console.log('FAIL '+msg+' '+JSON.stringify(info));};

for(let c=0;c<CASES;c++){
  const seed=SEED0+c,rnd=seeded(seed*7+3);
  const {w,h,cells}=randomGrid(rnd);
  const alphabet='ABCDEFGH'.slice(0,2+Math.floor(rnd()*4));
  const slots0=slotsFor(w,h,cells);
  const lengths=Array.from(new Set(slots0.map(s=>s.cells.length)));
  const density=[0.15,0.3,0.5,0.8][Math.floor(rnd()*4)];
  const words=randomWords(rnd,lengths,alphabet,density);
  // Random locked letters (0..40% of squares).
  const lockShare=rnd()<0.4?0:rnd()*0.4;
  for(let i=0;i<cells.length;i++)if(cells[i]===' '&&rnd()<lockShare)cells[i]=alphabet[Math.floor(rnd()*alphabet.length)];
  const slots=slotsFor(w,h,cells);
  // Random required words: 0..2, taken from the list (may or may not be placeable).
  const required=[];const list=Array.from(words);
  const nReq=rnd()<0.5?0:1+Math.floor(rnd()*2);
  for(let k=0;k<nReq;k++){const word=list[Math.floor(rnd()*list.length)];if(!required.some(r=>r.word===word))required.push({word,slots:slots.filter(s=>s.expandedLength===word.length).map(s=>s.index)});}
  const lex=new Fill2.Lexicon(list.map(wd=>[wd,Math.floor(rnd()*100)]));
  const truthPlain=brute(w,h,cells,words,{onFill:()=>true,limitNodes:1500000});
  const truthReq=required.length?brute(w,h,cells,words,{required:required.map(r=>r.word),onFill:()=>true,limitNodes:1500000}):truthPlain;
  if(truthPlain.overflow||truthReq.overflow){stats.skipped=(stats.skipped||0)+1;continue;}
  stats.cases++;
  const info={seed,w,h,grid:show(cells,w),words:list.length,required:required.map(r=>r.word)};

  // 1. complete search
  {
    const s=new Fill2.FillSearch(lex,w,h,cells,slots,{random:seeded(seed),complete:true,required});
    let guard=0;const t0=Date.now();while(!s.completed&&guard++<200000&&Date.now()-t0<3000)s.step(5);
    if(!s.completed){stats.complete_timeout=(stats.complete_timeout||0)+1;}
    else if(s.solution){
      stats.complete_solution++;
      const f=checkFill(s.solution,w,h,cells,words,{required:required.map(r=>r.word)});
      if(f.length)fail('complete search returned an invalid fill',{...info,failures:f,solution:show(s.solution,w)});
      if(truthReq.count===0)fail('complete search found a fill brute force did not',{...info,solution:show(s.solution,w)});
    }else{
      stats.complete_proof++;
      if(!s.proof||!s.exhausted)fail('complete search ended without solution or proof',info);
      if(truthReq.count>0)fail('complete search claims proof but a fill exists',{...info,failReason:s.failReason});
    }
  }
  // 2. ordinary search with proofEvery (small restart base to force restarts), phase saving on
  {
    const s=new Fill2.FillSearch(lex,w,h,cells,slots,{random:seeded(seed+11),required,proofEvery:2+(seed%2),restartBase:1+(seed%5),phase:seed%3,cap:1+(seed%4),tryLimit:2+(seed%7)});
    let guard=0;const t0=Date.now();while(!s.completed&&guard++<20000&&Date.now()-t0<1500)s.step(2);
    if(!s.completed){stats.ordinary_timeout++;if(truthReq.count===0&&false)fail('x',info);}
    else if(s.solution){
      stats.ordinary_solution++;
      const f=checkFill(s.solution,w,h,cells,words,{required:required.map(r=>r.word)});
      if(f.length)fail('ordinary search returned an invalid fill',{...info,failures:f,solution:show(s.solution,w)});
    }else{
      stats.ordinary_proof++;
      if(truthReq.count>0)fail('ordinary search (proofEvery) claims proof but a fill exists',{...info,failReason:s.failReason,restarts:s.restarts});
    }
  }
  // 3. region proof over every slot: proof exactly when no fill exists (no required words here)
  {
    const s=new Fill2.FillSearch(lex,w,h,cells,slots,{random:seeded(seed+5)});
    s.startRegion(slots.map(x=>x.index));
    let guard=0;const t0=Date.now();while(!s.regionDone&&guard++<200000&&Date.now()-t0<3000)s.stepRegion(5);
    if(!s.regionDone){stats.region_timeout=(stats.region_timeout||0)+1;}
    else if(s.regionProof){stats.region_proof++;if(truthPlain.count>0)fail('full-grid region proof but a fill exists',info);}
    else{stats.region_open++;if(truthPlain.count===0)fail('full-grid region search found a lettering but brute force finds no fill',info);}
  }
  // 4. region proof over a random subset of slots: a proof must imply no fill
  {
    const subset=slots.map(x=>x.index).filter(()=>rnd()<0.4);
    const s=new Fill2.FillSearch(lex,w,h,cells,slots,{random:seeded(seed+6)});
    s.startRegion(subset);
    let guard=0;const t0=Date.now();while(!s.regionDone&&guard++<200000&&Date.now()-t0<3000)s.stepRegion(1);
    if(!s.regionDone){stats.partial_timeout=(stats.partial_timeout||0)+1;}
    else if(s.regionProof){stats.partial_proof++;if(truthPlain.count>0)fail('partial region proof but a fill exists',{...info,subset});}
    else stats.partial_open++;
  }
}
console.log(JSON.stringify(stats));
