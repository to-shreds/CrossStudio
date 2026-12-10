// Measures the Required Words planner (CrossStudio 1.1) on gallery layouts with word sets taken
// from real fills.
//
// For each chosen gallery layout that has a recorded 1.0.0 fill
// (tests/evidence/1.1/baseline/base-default-familiar-*.json), three to six answers of mixed
// lengths are taken from that fill, so a fill of the layout holding them is known to exist. The
// planner then runs on that layout (scope "current") once per mode: Anywhere, Symmetric prefer,
// Symmetric exact and Spread out. With --scope gallery the same words are instead offered a run of
// gallery layouts of that size (scope "layouts"), where no fill is known in advance.
//
// Every result is checked here apart from the engine: blocks kept, every answer in the wordlist
// profile (through the `eligibility` op) or a required word, no answer twice, every required word
// a whole answer. Failures are listed with what the planner said, not only counted.
//
// Usage: node engine/tools/required-measure.mjs [--engine engine/dist/crossword-engine.js]
//          [--sizes 15,21] [--per 6] [--modes anywhere,prefer,exact,spread] [--scope current|gallery]
//          [--gallery 24] [--sets mixed|paired|forty] [--clock cpu|wall] [--seed 1] [--results 3]
//          [--budget ms] [--out file.json]
// --sets mixed (the default) takes answers of different lengths, which Symmetric exact can rarely
// pair; --sets paired takes answers that stand in symmetric pairs in the real fill; --sets forty
// takes the forty longest answers of the real fill (the bound on a list), to measure step length.
// --budget sets the planner's whole allowance (its default otherwise).
// --clock cpu (the default) replaces the engine's clock with the CPU time of this thread, so the
// allowances and the times do not depend on what else the machine is doing.
import fs from 'node:fs';
import vm from 'node:vm';
import path from 'node:path';
const root=path.resolve(import.meta.dirname,'../..');
const read=file=>fs.readFileSync(path.resolve(root,file),'utf8');
const arg=(name,fallback)=>{const i=process.argv.indexOf('--'+name);return i>=0?process.argv[i+1]:fallback;};
const clock=arg('clock','cpu');
const now=clock==='cpu'?()=>{const u=process.threadCpuUsage();return Math.floor((u.user+u.system)/1000);}:()=>Date.now();
function mulberry(seed){let a=seed>>>0;return()=>{a=(a+0x6D2B79F5)>>>0;let t=a;t=Math.imul(t^(t>>>15),t|1);t^=t+Math.imul(t^(t>>>7),t|61);return((t^(t>>>14))>>>0)/4294967296;};}

// --constrained <other engine>: instead of the gallery runs, the required cases of
// fixtures/bench-1.1/constrained.json on this engine and on the other one (for example a bundle
// built from the commit before a change), each under the counted clock (every clock read advances
// time by 1/8 ms), with the Familiar profile, Advanced values and both requirements at Quick. The
// counted clock makes each run repeat exactly, so two engines that search alike give the same
// fill at the same counted time; a difference is a real change of behaviour. One counted
// millisecond is several milliseconds of work, so the allowances are counted ones
// (--budget15 2000, --budget21 4000 by default). --ids a,b limits the run to those cases.
if(arg('constrained',null)){
  const loadArgs={op:'loadDictionary',text:read('data/wordlist.txt'),qualityTokens:read('data/quality-tokens.txt'),phraseLemmas:read('data/phrase-lemmas.txt'),
    scoreCorrections:read('data/score-corrections.txt'),familiarTokens:read('data/familiar-tokens.txt'),familiarExceptions:read('data/familiar-exceptions.txt'),curatedRules:read('data/curated-rules.txt')};
  const bannedWords=read('data/default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
  const only=arg('ids',null)?arg('ids').split(','):null;
  const cases=JSON.parse(read('fixtures/bench-1.1/constrained.json')).cases.filter(c=>c.kind==='required'&&(!only||only.includes(c.id)));
  const sources=new Map();      // each engine is read once, so a rebuild during the run changes nothing
  const sourceOf=file=>{if(!sources.has(file))sources.set(file,read(file));return sources.get(file);};
  const runOn=(file,c)=>{
    const context=vm.createContext({});
    vm.runInContext(`(()=>{const Real=Date;let calls=0;const now=()=>Math.floor(calls++/8);
      globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};})();`,context);
    vm.runInContext(sourceOf(file),context);
    const ask=a=>JSON.parse(context.CrosswordEngine.command(JSON.stringify(a)));
    if(!ask(loadArgs).ok)throw Error('load failed');
    const size=c.width||c.size,budgetMs=size>15?Number(arg('budget21','4000')):Number(arg('budget15','2000')),cpu0=process.cpuUsage();
    let s=ask({op:'start',solver:2,revision:1,width:size,height:c.height||size,cells:c.rows.flatMap(r=>r.split('').map(ch=>ch==='#'?'.':ch==='.'?' ':ch)),required:c.required,
      banned:bannedWords,familiarOnly:true,minScore:50,advanced:true,seed:1,policy:{pangram:'require',duplication:'require',intensity:'quick',budgetMs,rareLetters:'JKQVXZ',rareTarget:2}});
    let steps=0,first=null;
    while(s.searching&&steps<400000){s=ask({op:'step',revision:1,budgetMs:20});steps++;if(first===null&&s.solution)first=s.elapsedMs;}
    const cpu=process.cpuUsage(cpu0);
    return {state:s.state,policyState:s.policyState||null,firstCounted:first,totalCounted:s.elapsedMs,steps,cpuMs:Math.round((cpu.user+cpu.system)/1000),
      solution:s.solution?s.solution.join(''):null,diagnostics:(s.diagnostics||[]).map(d=>d.type+(d.because?':'+d.because:''))};
  };
  const other=arg('constrained'),mine=arg('engine','engine/dist/crossword-engine.js'),rows=[];
  for(const c of cases){
    const before=runOn(other,c),after=runOn(mine,c);
    const same=before.state===after.state&&before.solution===after.solution&&before.totalCounted===after.totalCounted&&before.steps===after.steps;
    rows.push({id:c.id,required:c.required,same,before,after});
    console.log([c.id,c.required.length+' words','before '+before.state+'/'+before.policyState+' first '+before.firstCounted+' total '+before.totalCounted+' cpu '+before.cpuMs,
      'after '+after.state+'/'+after.policyState+' first '+after.firstCounted+' total '+after.totalCounted+' cpu '+after.cpuMs,same?'identical':'DIFFERENT',after.diagnostics.join(',')].join(' | '));
    if(arg('out',null))fs.writeFileSync(arg('out'),JSON.stringify({tool:'engine/tools/required-measure.mjs --constrained',node:process.version,before:other,after:mine,clock:'counted',cases:rows},null,1)+'\n');
  }
  console.log(rows.filter(r=>r.same).length+' of '+rows.length+' cases identical under the counted clock');
  process.exit(0);
}

const enginePath=arg('engine','engine/dist/crossword-engine.js'),source=read(enginePath);
const ctx=vm.createContext({});
if(clock==='cpu'){
  ctx.__measureNow=now;
  vm.runInContext(`(()=>{const Real=Date,now=globalThis.__measureNow;delete globalThis.__measureNow;
    globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};})();`,ctx);
}
vm.runInContext(source,ctx);
const call=a=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(a)));
const data=name=>read('data/'+name);
const loaded=call({op:'loadDictionary',text:data('wordlist.txt'),qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),
  scoreCorrections:data('score-corrections.txt'),familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt'),curatedRules:data('curated-rules.txt')});
if(!loaded.ok)throw Error(loaded.error);
const banned=read('data/default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
const profile={profile:'curated',advanced:true,banned,minScore:50};
const policy={pangram:'require',duplication:'require'};

const catalog=JSON.parse(read('fixtures/layout-catalog.json')).templates;
const fills=new Map();
for(const k of [0,1,2])for(const r of JSON.parse(read(`tests/evidence/1.1/baseline/base-default-familiar-${k}.json`)).results)
  if(r.solution&&r.solution.every(row=>row.every(t=>t.length===1)))fills.set(r.id,r.solution.map(row=>row.join('')));

function slotsOf(rows){
  const h=rows.length,w=rows[0].length,slots=[];
  for(let y=0;y<h;y++)for(let x=0;x<w;x++){
    if(rows[y][x]==='#')continue;
    if((x===0||rows[y][x-1]==='#')){const cells=[];for(let xx=x;xx<w&&rows[y][xx]!=='#';xx++)cells.push(y*w+xx);if(cells.length>1)slots.push(cells);}
    if((y===0||rows[y-1][x]==='#')){const cells=[];for(let yy=y;yy<h&&rows[yy][x]!=='#';yy++)cells.push(yy*w+x);if(cells.length>1)slots.push(cells);}
  }
  return slots;
}
const eligibleCache=new Map();
function eligibleAll(words){
  const ask=words.filter(w=>!eligibleCache.has(w));
  if(ask.length)for(const r of call({op:'eligibility',words:ask,...profile}).words)eligibleCache.set(r.word,r.eligible);
  return words.filter(w=>!eligibleCache.get(w));
}
// Independent check of one result against the layout and the required list.
function check(result,rows,required){
  const failures=[],w=rows[0].length,flat=rows.join('');
  const sol=result.solution;
  if(sol.length!==flat.length)return ['wrong-size'];
  for(let i=0;i<sol.length;i++)if((flat[i]==='#')!==(sol[i]==='.'))failures.push('block:'+i);
  const answers=slotsOf(rows).map(cells=>cells.map(i=>sol[i]).join(''));
  const seen=new Set();for(const a of answers){if(seen.has(a))failures.push('duplicate:'+a);seen.add(a);}
  const req=new Set(required);
  for(const a of eligibleAll(answers.filter(a=>!req.has(a))))failures.push('ineligible:'+a);
  for(const r of required)if(!seen.has(r))failures.push('required-missing:'+r);
  if(!result.validation||!result.validation.valid)failures.push('engine-validation');
  return failures;
}

// Three to six answers of mixed lengths from a real fill: the longest, then others of at least
// five letters from as many different lengths as the fill offers, all in the Curated vocabulary.
function wordSet(id,rows,count,random){
  const fill=fills.get(id),flat=fill.join('');
  let answers=Array.from(new Set(slotsOf(rows).map(cells=>cells.map(i=>flat[i]).join(''))));
  const out=new Set(eligibleAll(answers));answers=answers.filter(a=>!out.has(a));
  const byLength=new Map();for(const a of answers){if(!byLength.has(a.length))byLength.set(a.length,[]);byLength.get(a.length).push(a);}
  const lengths=Array.from(byLength.keys()).filter(n=>n>=5).sort((a,b)=>b-a);
  const chosen=[];
  for(let k=0;chosen.length<count&&k<count*4;k++){
    const pool=byLength.get(lengths[k%lengths.length]).filter(a=>!chosen.includes(a));
    if(pool.length)chosen.push(pool[Math.floor(random()*pool.length)]);
  }
  return chosen;
}

// Answers of the same real fill taken in pairs that are each other's image under a half-turn
// (each pair another length where the fill allows), plus the answer of a self-image slot when the
// count is odd and the layout has one: a list that Symmetric exact can meet on this layout.
function pairedSet(id,rows,count,random){
  const fill=fills.get(id),flat=fill.join(''),n=flat.length,slots=slotsOf(rows).filter(c=>c.length>=5);
  const word=cells=>cells.map(i=>flat[i]).join(''),key=cells=>cells.slice().sort((a,b)=>a-b).join(',');
  const byKey=new Map(slots.map(c=>[key(c),c])),pairs=[],selfs=[];
  for(const c of slots){
    const image=byKey.get(key(c.map(i=>n-1-i)));
    if(!image)continue;
    if(image===c)selfs.push(c);else if(c[0]<image[0])pairs.push([c,image]);
  }
  const bad=new Set(eligibleAll(slots.map(word)));
  const usable=pairs.filter(p=>!bad.has(word(p[0]))&&!bad.has(word(p[1]))&&word(p[0])!==word(p[1]));
  const lengths=Array.from(new Set(usable.map(p=>p[0].length))).sort((a,b)=>b-a),chosen=[];
  for(let k=0;chosen.length<Math.floor(count/2)*2&&k<count*4&&lengths.length;k++){
    const pool=usable.filter(p=>p[0].length===lengths[k%lengths.length]&&!chosen.includes(word(p[0]))&&!chosen.includes(word(p[1])));
    if(pool.length){const p=pool[Math.floor(random()*pool.length)];chosen.push(word(p[0]),word(p[1]));}
  }
  const middle=selfs.filter(c=>!bad.has(word(c))&&!chosen.includes(word(c)));
  if(count%2&&middle.length)chosen.push(word(middle[Math.floor(random()*middle.length)]));
  return chosen;
}

// The forty longest answers of the real fill that are in the vocabulary (the bound on a list).
function fortySet(id,rows){
  const fill=fills.get(id),flat=fill.join('');
  let answers=Array.from(new Set(slotsOf(rows).map(cells=>cells.map(i=>flat[i]).join(''))));
  const out=new Set(eligibleAll(answers));answers=answers.filter(a=>!out.has(a));
  return answers.map((a,k)=>[a,k]).sort((x,y)=>y[0].length-x[0].length||x[1]-y[1]).slice(0,40).map(x=>x[0]);
}

const MODES={anywhere:{},prefer:{symmetric:'prefer'},exact:{symmetric:'exact'},spread:{spread:'prefer'}};
const sizes=arg('sizes','15,21').split(',').map(Number),per=Number(arg('per','6')),modes=arg('modes','anywhere,prefer,exact,spread').split(',');
const scope=arg('scope','current'),galleryCount=Number(arg('gallery','24')),seed=Number(arg('seed','1')),maxResults=Number(arg('results','3'));
const sets=arg('sets','mixed');
const out=arg('out',null),runs=[];
let revision=0;
for(const size of sizes){
  const pool=catalog.filter(l=>l.width===size&&l.height===size&&fills.has(l.id));
  const gallery=catalog.filter(l=>l.width===size&&l.height===size).slice(0,galleryCount).map(l=>({id:l.id,name:l.name,width:size,height:size,rows:l.rows}));
  for(let k=0;k<per;k++){
    const layout=pool[Math.floor(k*pool.length/per)],random=mulberry(seed*1000+size*10+k);
    const words=sets==='forty'?fortySet(layout.id,layout.rows):(sets==='paired'?pairedSet:wordSet)(layout.id,layout.rows,3+k%4,random);
    if(words.length<2){console.log([size,layout.id,'no word set of this kind'].join(' | '));continue;}
    for(const mode of modes){
      const args={revision:++revision,words,...profile,policy,seed,maxResults,...MODES[mode],...(arg('budget',null)?{budgetMs:Number(arg('budget'))}:{}),
        ...(scope==='gallery'?{layouts:gallery}:{width:size,height:size,cells:layout.rows.flatMap(r=>r.split('').map(c=>c==='#'?'.':' '))})};
      const began=now();
      let s=call({op:'requiredStart',...args});
      if(!s.ok)throw Error(s.error);
      const startMs=now()-began;let steps=0,maxStepMs=0,firstMs=null;
      while(s.searching){
        const t=now();s=call({op:'requiredStep',revision,budgetMs:20});const d=now()-t;
        if(d>maxStepMs)maxStepMs=d;steps++;
        if(firstMs===null&&s.results.length)firstMs=now()-began;
      }
      const totalMs=now()-began;
      const rowsFor=r=>scope==='gallery'?catalog.find(l=>l.id===r.layoutId).rows:layout.rows;
      const checks=s.results.map(r=>check(r,rowsFor(r),words));
      const run={size,layout:layout.id,scope,sets,mode,words,lengths:words.map(w=>w.length),state:s.state,reason:s.reason,results:s.results.length,
        qualifying:s.results.filter(r=>r.qualifies).length,provisional:s.results.filter(r=>!r.qualifies).length,
        startMs,firstMs,totalMs,steps,maxStepMs,tried:s.tried,checkFailures:checks.flat(),
        placements:s.results.map(r=>({layoutId:r.layoutId,kind:r.kind,qualifies:r.qualifies,unmet:r.unmet,paired:r.pairing.pairedWords+'/'+r.pairing.words,spread:r.spread.score,score:r.score,
          average:r.quality.averageValue,at:r.placements.map(p=>p.word+'@'+p.number+(p.direction?'D':'A')).join(' ')})),
        diagnostics:s.diagnostics.map(d=>({type:d.type,message:d.message,...(d.lengths?{lengths:d.lengths}:{}),...(d.layoutId?{layoutId:d.layoutId}:{})})).slice(0,6),
        relaxations:s.relaxations};
      runs.push(run);
      console.log([size,layout.id,mode,words.length>8?words.length+' words':words.join('+'),s.state,'results '+run.results+' ('+run.qualifying+' qualify)','first '+firstMs,'total '+totalMs,'maxStep '+maxStepMs,
        run.checkFailures.length?'CHECK FAILED '+run.checkFailures.slice(0,3).join(','):'checked',run.diagnostics.length?run.diagnostics[0].type:''].join(' | '));
      if(out)fs.writeFileSync(out,JSON.stringify({tool:'engine/tools/required-measure.mjs',node:process.version,engine:enginePath,clock,scope,sets,seed,maxResults,profile:'curated',advanced:true,policy,runs},null,1)+'\n');
    }
  }
}
// Summary by size and mode.
for(const size of sizes)for(const mode of modes){
  const list=runs.filter(r=>r.size===size&&r.mode===mode),ok=list.filter(r=>r.results>0),times=ok.map(r=>r.firstMs).sort((a,b)=>a-b);
  const median=times.length?times[Math.floor(times.length/2)]:null;
  console.log(`${size} ${mode}: ${ok.length}/${list.length} with a checked fill; impossible ${list.filter(r=>r.state==='impossible').length}; budget ${list.filter(r=>r.state==='budget_exhausted').length}; median first ${median} ms; worst first ${times.length?times[times.length-1]:null} ms; check failures ${list.reduce((n,r)=>n+r.checkFailures.length,0)}`);
}
