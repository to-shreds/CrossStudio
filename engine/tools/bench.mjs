// CrossStudio 1.1 fill benchmark runner. Runs any engine bundle (the published 1.0.0 engine or a
// candidate) over a fixture set with identical inputs, and records every fill it produces together
// with timings. Nothing here judges a fill: engine/tools/bench-evaluate.mjs checks each recorded fill
// independently and applies one repeat classifier to every engine's output.
//
// Host Node/V8 timing only; never a phone measurement. A run that ends without a fill is a search
// that ran out of its allowance, not proof that the layout cannot be filled.
//
// Usage:
//   node engine/tools/bench.mjs --engine engine/dist/crossword-engine.js --set fixtures/bench-1.1/catalog.json
//     --config default-familiar [--seeds 1,2,3] [--shard 0/3] [--ids a,b] [--sizes 15] [--out file.json]
//     [--clock wall|cpu]
// Configurations are in CONFIGS below; --config also accepts a JSON object.
//
// --clock wall (the default) is real time and is what a release benchmark uses, on an idle machine.
// --clock cpu replaces the engine's clock, and this tool's, with the CPU time of the thread that
// runs the engine, so a search allowance buys the same amount of computing however busy the
// machine is. It is for development comparisons on a shared machine; its numbers are not the
// release benchmark and are recorded as clock "cpu" in the output.
import fs from 'node:fs';
import vm from 'node:vm';
import path from 'node:path';
import {createHash} from 'node:crypto';
const root=path.resolve(import.meta.dirname,'../..');
const read=file=>fs.readFileSync(path.resolve(root,file),'utf8');
const arg=(name,fallback)=>{const i=process.argv.indexOf('--'+name);return i>0?process.argv[i+1]:fallback;};
const clock=arg('clock','wall');
if(!['wall','cpu'].includes(clock))throw Error('--clock must be wall or cpu');
const clockNow=clock==='cpu'?()=>{const u=process.threadCpuUsage();return Math.floor((u.user+u.system)/1000);}:()=>Date.now();

// profile: the wordlist profile. scoring: 'advanced' or 'standard'. policy: null (no requirements)
// or the requirement levels. budget: the search allowance in ms by grid size. extra: further
// arguments for `start` (a candidate engine may accept arguments the 1.0 engine ignores).
export const CONFIGS={
  // The 1.0.0 app default and the catalog measurement of docs/VERIFICATION.md: Familiar words,
  // Advanced, both requirements, Quick, 15 s per 15 x 15 and 40 s per 21 x 21.
  'default-familiar':{profile:'familiar',scoring:'advanced',policy:{pangram:'require',duplication:'require',intensity:'quick'},budget:{15:15000,21:40000}},
  'default-clean':{profile:'clean',scoring:'advanced',policy:{pangram:'require',duplication:'require',intensity:'quick'},budget:{15:15000,21:40000}},
  'default-curated':{profile:'curated',scoring:'advanced',policy:{pangram:'require',duplication:'require',intensity:'quick'},budget:{15:15000,21:40000}},
  'balanced-familiar':{profile:'familiar',scoring:'advanced',policy:{pangram:'require',duplication:'require',intensity:'balanced'},budget:{15:30000,21:30000}},
  'balanced-clean':{profile:'clean',scoring:'advanced',policy:{pangram:'require',duplication:'require',intensity:'balanced'},budget:{15:30000,21:30000}},
  'balanced-curated':{profile:'curated',scoring:'advanced',policy:{pangram:'require',duplication:'require',intensity:'balanced'},budget:{15:30000,21:30000}},
  'best-familiar':{profile:'familiar',scoring:'advanced',policy:{pangram:'require',duplication:'require',intensity:'best'},budget:{15:60000,21:60000}},
  'best-curated':{profile:'curated',scoring:'advanced',policy:{pangram:'require',duplication:'require',intensity:'best'},budget:{15:60000,21:60000}},
  'deep-familiar':{profile:'familiar',scoring:'advanced',policy:{pangram:'require',duplication:'require',intensity:'best'},budget:{15:180000,21:300000}},
  'deep-curated':{profile:'curated',scoring:'advanced',policy:{pangram:'require',duplication:'require',intensity:'best'},budget:{15:180000,21:300000}},
  // No requirements: first-witness behaviour of each scoring mode, measured to the first fill only.
  'advanced-nopolicy-familiar':{profile:'familiar',scoring:'advanced',policy:null,budget:{15:15000,21:40000},firstOnly:true},
  'standard-nopolicy-familiar':{profile:'familiar',scoring:'standard',policy:null,budget:{15:15000,21:40000},firstOnly:true},
  'advanced-nopolicy-clean':{profile:'clean',scoring:'advanced',policy:null,budget:{15:15000,21:40000},firstOnly:true},
  'standard-nopolicy-clean':{profile:'clean',scoring:'standard',policy:null,budget:{15:15000,21:40000},firstOnly:true},
  'advanced-nopolicy-curated':{profile:'curated',scoring:'advanced',policy:null,budget:{15:15000,21:40000},firstOnly:true},
  'standard-policy-familiar':{profile:'familiar',scoring:'standard',policy:{pangram:'require',duplication:'require',intensity:'quick'},budget:{15:15000,21:40000}}
};

function loadArgs(){
  const data=n=>read('data/'+n);
  return {op:'loadDictionary',text:data('wordlist.txt'),qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),
    scoreCorrections:data('score-corrections.txt'),familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt'),
    ...(fs.existsSync(path.resolve(root,'data/curated-rules.txt'))?{curatedRules:data('curated-rules.txt')}:{})};
}

export function caseCells(c){
  if(Array.isArray(c.cells))return c.cells.slice();
  return c.rows.flatMap(r=>r.split('').map(ch=>ch==='#'?'.':ch==='.'||ch===' '||ch==='-'?' ':ch.toUpperCase()));
}

function profileArgs(profile,engineInfo){
  if(profile==='familiar')return {familiarOnly:true,minScore:50};
  if(profile==='clean')return {familiarOnly:false,minScore:50};
  if(profile==='broader')return {familiarOnly:false,minScore:40};
  if(profile==='curated'){
    if(!engineInfo.curated)throw Error('This engine has no Curated profile.');
    return {familiarOnly:false,minScore:50,profile:'curated'};
  }
  throw Error('Unknown profile '+profile);
}

// How a case reaches an engine. `rows` (or `cells`) hold the blocks and the locked letters, which
// are hard for every engine. `typed` rows hold ordinary unlocked answers: an engine with the 1.1
// lock model (a request with "solver":2) receives them as `hints`, an expendable starting point;
// any other engine receives them as fixed letters, which is what the 1.0 app sent. `required`
// words exist only in the 1.1 request, so other engines record the case as unsupported.
function runCase(source,load,banned,c,config,seed,engineInfo){
  const lockModel=engineInfo.solver2&&config.extra&&config.extra.solver===2;
  if(c.required&&!lockModel)return {id:c.id,kind:c.kind,size:c.width||c.size,seed,unsupported:'required words'};
  const ctx=vm.createContext({});
  if(clock==='cpu'){
    ctx.__benchNow=clockNow;
    vm.runInContext(`(()=>{const Real=Date,now=globalThis.__benchNow;delete globalThis.__benchNow;
      globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};})();`,ctx);
  }
  vm.runInContext(source,ctx);
  const call=a=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(a)));
  const loaded=call(load);if(!loaded.ok)throw Error(loaded.error);
  const size=c.width||c.size,budgetMs=config.budget[size]||config.budget[15];
  let cells=caseCells(c),hints=null,typedAs=null;
  if(c.typed){
    const typed=caseCells({rows:c.typed});
    if(lockModel){hints=typed.map(t=>t==='.'?' ':t);typedAs='hints';}
    else{cells=typed;typedAs='cells';}
  }
  const policy=config.policy?{...config.policy,budgetMs,rareLetters:'JKQVXZ',rareTarget:2,...(c.allowedRepeats?{allowedRepeats:c.allowedRepeats}:{})}:null;
  const args={op:'start',revision:1,width:c.width||c.size,height:c.height||c.size,cells,banned,seed,
    ...profileArgs(config.profile,engineInfo),advanced:config.scoring==='advanced',...(policy?{policy}:{}),
    ...(c.required?{required:c.required}:{}),...(hints?{hints}:{}),...(config.extra||{}),...(c.extra||{})};
  const began=clockNow(),cpu0=process.cpuUsage();
  let peakRss=process.memoryUsage().rss,steps=0,maxStepMs=0,first=null,firstQualified=null,firstSolution=null;
  let s=call(args);
  // The start call builds the vocabulary profile in this fresh engine; the app pays that once, not per fill.
  const startMs=clockNow()-began;
  if(s.ok===false)return {id:c.id,size,seed,error:s.error};
  const grace=Math.max(5000,budgetMs*0.25);
  while(s.searching&&clockNow()-began<budgetMs+grace){
    const t=clockNow();
    s=call({op:'step',revision:1,budgetMs:20});
    const now=clockNow();
    if(now-t>maxStepMs)maxStepMs=now-t;
    if(s.solution&&first===null){first=now-began;firstSolution=s.solution;}
    if(s.policy&&s.policy.qualifies&&firstQualified===null)firstQualified=now-began;
    if((++steps&63)===0)peakRss=Math.max(peakRss,process.memoryUsage().rss);
    if(config.firstOnly&&first!==null)break;
    if(!policy&&first!==null&&now-began-first>=10000)break;
  }
  const timedOut=!!s.searching;
  if(s.searching)call({op:'cancel',revision:1});
  const cpu=process.cpuUsage(cpu0),totalMs=clockNow()-began;
  peakRss=Math.max(peakRss,process.memoryUsage().rss);
  const rowsOf=sol=>sol?Array.from({length:args.height},(_,y)=>sol.slice(y*args.width,(y+1)*args.width).map(t=>t==='.'?'#':t)):null;
  return {id:c.id,kind:c.kind||'cold',size,seed,budgetMs,...(typedAs?{typedAs}:{}),state:s.state,policyState:s.policyState||null,reason:s.policyReason||null,
    timedOut,startMs,firstFillMs:first,engineQualifiedMs:firstQualified,totalMs,cpuMs:Math.round((cpu.user+cpu.system)/1000),
    peakRssMb:Math.round(peakRss/1048576),steps,maxStepMs,restarts:s.restarts||0,visits:s.candidateVisits||0,
    engineQualifies:s.policy?s.policy.qualifies:null,
    // The 1.1 runner's own account of where its time went (per stage: attempts, improvements, ms).
    ...(s.policyStats?{stats:s.policyStats}:{}),
    // What an engine that reports "impossible" says the reason is; the evaluator checks the claim itself.
    ...(s.state==='impossible'?{impossibleBecause:(s.diagnostics||[]).map(d=>({type:d.type,...(d.area?{area:true}:{}),...(d.required?{required:true}:{}),
      ...(d.cells?{cells:d.cells}:{}),...(d.number?{number:d.number,direction:d.direction}:{}),...(d.word?{word:d.word}:{})}))}:{}),
    // Token rows: an array per row, so a rebus token stays one element.
    solution:rowsOf(s.solution),firstSolution:config.firstOnly?null:rowsOf(firstSolution)};
}

if(import.meta.url===`file://${process.argv[1]}`){
  const enginePath=arg('engine','engine/dist/crossword-engine.js');
  const source=read(enginePath),engineSha256=createHash('sha256').update(source).digest('hex');
  const set=JSON.parse(read(arg('set','fixtures/bench-1.1/catalog.json')));
  const configName=arg('config','default-familiar');
  const config=configName.trim().startsWith('{')?JSON.parse(configName):CONFIGS[configName];
  if(!config)throw Error('Unknown configuration '+configName);
  const b15=arg('budget15',null),b21=arg('budget21',null);
  if(b15)config.budget={...config.budget,15:Number(b15)};
  if(b21)config.budget={...config.budget,21:Number(b21)};
  const seeds=arg('seeds','1').split(',').map(Number);
  let cases=set.cases;
  const ids=arg('ids',null);if(ids){const want=new Set(ids.split(','));cases=cases.filter(c=>want.has(c.id));}
  const sizes=arg('sizes',null);if(sizes){const want=new Set(sizes.split(',').map(Number));cases=cases.filter(c=>want.has(c.width||c.size));}
  const [shard,shards]=arg('shard','0/1').split('/').map(Number);cases=cases.filter((_,i)=>i%shards===shard);
  const banned=read('data/default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
  const engineInfo={curated:source.includes("'curated'")||source.includes('"curated"'),solver2:source.includes('class FillRunner')};
  const load=loadArgs();
  const out=arg('out',null),results=[];
  const write=()=>{if(out)fs.writeFileSync(out,JSON.stringify({tool:'engine/tools/bench.mjs',node:process.version,engine:enginePath,engineSha256,
    set:set.name,config:configName,configuration:config,seeds,shard:shard+'/'+shards,clock,host:'cloud session host (not a phone)',results},null,1)+'\n');};
  for(const c of cases)for(const seed of seeds){
    const r=runCase(source,load,banned,c,config,seed,engineInfo);
    results.push(r);write();
    console.error([r.id,'seed',seed,r.unsupported?'unsupported: '+r.unsupported:r.error||r.state,r.policyState||'','first',r.firstFillMs,'engineQualified',r.engineQualifiedMs,'total',r.totalMs,'maxStep',r.maxStepMs].join(' '));
  }
  write();
  if(!out)console.log(JSON.stringify(results,null,1));
}
