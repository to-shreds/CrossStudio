// What the first fill request costs in a fresh engine (CrossStudio 1.1, cold start).
//
// Each sample is a new Node process (a new V8, nothing compiled, nothing cached): it loads the
// bundle, calls loadDictionary with every data file and no vocabulary setting (as
// engine/tools/bench.mjs does), then times the first `start` and the first `step` on the CPU clock
// of the thread that runs the engine. The CPU clock does not count time the process waits for a
// busy machine, so the figures can be compared between runs on a shared host. They are host
// Node/V8 figures, never a phone measurement.
//
// Usage:
//   node engine/tools/start-cost.mjs --engine engine/dist/crossword-engine.js [--compare other-bundle.js]
//     [--runs 20] [--configs curated,familiar,clean,v1] [--profile-load] [--plain] [--out file.json]
// Configurations: curated, familiar, clean (a "solver":2 request, Advanced scoring, both
// requirements, Quick) and v1 (the 1.0 request: Familiar, Advanced, both requirements, no "solver").
// With --profile-load the vocabulary settings are also given to loadDictionary, as the app does
// when a fill is already asked for while the engine starts: the profile is then built by the load
// and the start finds it.
// With --plain the bundle runs in the process's own context instead of a vm context (see sample).
import fs from 'node:fs';
import vm from 'node:vm';
import path from 'node:path';
import {spawnSync} from 'node:child_process';
import {createHash} from 'node:crypto';
const root=path.resolve(import.meta.dirname,'../..');
const read=file=>fs.readFileSync(path.resolve(root,file),'utf8');
const arg=(name,fallback)=>{const i=process.argv.indexOf('--'+name);return i>0?process.argv[i+1]:fallback;};
const flag=name=>process.argv.includes('--'+name);

const VOCAB={
  curated:{familiarOnly:false,minScore:50,profile:'curated'},
  familiar:{familiarOnly:true,minScore:50},
  clean:{familiarOnly:false,minScore:50},
  v1:{familiarOnly:true,minScore:50}
};
const cpuMs=()=>{const u=process.threadCpuUsage();return (u.user+u.system)/1000;};

function sample(enginePath,config,profileLoad,plain){
  const data=n=>read('data/'+n);
  const banned=data('default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
  const vocab={...VOCAB[config],advanced:true,banned};
  const load={op:'loadDictionary',text:data('wordlist.txt'),qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),
    scoreCorrections:data('score-corrections.txt'),familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt'),
    curatedRules:data('curated-rules.txt'),...(profileLoad?vocab:{})};
  const c=JSON.parse(read('fixtures/bench-1.1/catalog.json')).cases.find(x=>x.id==='open-15-2');
  const cells=c.rows.flatMap(r=>r.split('').map(ch=>ch==='#'?'.':ch==='.'||ch===' '||ch==='-'?' ':ch.toUpperCase()));
  const start={op:'start',revision:1,width:c.width||c.size,height:c.height||c.size,cells,seed:1,...vocab,
    policy:{pangram:'require',duplication:'require',intensity:'quick',budgetMs:3000,rareLetters:'JKQVXZ',rareTarget:2},
    ...(config==='v1'?{}:{solver:2})};
  // A Node vm context answers every global name (Math, Number, Set) through an interceptor, which
  // makes code that names globals in a loop several times slower than it is in the app's V8
  // (Javet runs the bundle in an ordinary context). --plain runs the bundle in this process's own
  // context, which has no interceptor, to show how much of a figure is that effect.
  const ctx=plain?globalThis:vm.createContext({});
  if(plain)vm.runInThisContext(read(enginePath));else vm.runInContext(read(enginePath),ctx);
  const call=a=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(a)));
  const loadText=JSON.stringify(load),startText=JSON.stringify(start),stepText=JSON.stringify({op:'step',revision:1,budgetMs:20});
  let t=cpuMs();
  const loaded=JSON.parse(ctx.CrosswordEngine.command(loadText));
  const loadMs=cpuMs()-t;
  if(!loaded.ok)throw Error(loaded.error);
  t=cpuMs();
  const started=JSON.parse(ctx.CrosswordEngine.command(startText));
  const startMs=cpuMs()-t;
  if(started.ok===false)throw Error(started.error);
  t=cpuMs();
  const stepped=JSON.parse(ctx.CrosswordEngine.command(stepText));
  const stepMs=cpuMs()-t;
  let stats=null;
  try{stats=call({op:'profileStats'});}catch(error){stats=null;}
  return {config,loadMs,startMs,stepMs,state:stepped.state,eligibleEntries:started.eligibleEntries===undefined?null:started.eligibleEntries,
    work:stats&&stats.work?stats.work:null};
}

if(flag('one')){
  console.log(JSON.stringify(sample(arg('engine'),arg('config'),flag('profile-load'),flag('plain'))));
}else{
  // With --compare the two bundles are sampled in turn (one sample of each, then the next pair), so
  // both see the same machine load.
  const engines=[arg('engine','engine/dist/crossword-engine.js'),...(arg('compare','')?[arg('compare')]:[])];
  const runs=Number(arg('runs','20')),out=arg('out','');
  const configs=arg('configs','curated,familiar,clean,v1').split(',');
  const profileLoad=flag('profile-load'),plain=flag('plain');
  const median=list=>{const s=list.slice().sort((x,y)=>x-y);return s.length%2?s[(s.length-1)/2]:(s[s.length/2-1]+s[s.length/2])/2;};
  const sha=file=>createHash('sha256').update(fs.readFileSync(path.resolve(root,file))).digest('hex');
  const rows=[];
  for(const config of configs){
    if(!VOCAB[config])throw Error('Unknown configuration '+config);
    const samples=engines.map(()=>[]);
    for(let i=0;i<runs;i++)for(const [e,enginePath] of engines.entries()){
      const r=spawnSync(process.execPath,[import.meta.filename,'--one','--engine',enginePath,'--config',config,...(profileLoad?['--profile-load']:[]),...(plain?['--plain']:[])],{encoding:'utf8',maxBuffer:1<<24});
      if(r.status!==0)throw Error('Sample failed: '+r.stderr);
      samples[e].push(JSON.parse(r.stdout));
    }
    for(const [e,enginePath] of engines.entries()){
      const col=k=>samples[e].map(s=>s[k]);
      const f=x=>x.toFixed(0);
      const stat=k=>({median:median(col(k)),min:Math.min(...col(k)),max:Math.max(...col(k))});
      const row={engine:enginePath,config,runs,profileLoad,eligibleEntries:samples[e][0].eligibleEntries,startMs:stat('startMs'),loadMs:stat('loadMs'),stepMs:stat('stepMs'),
        work:samples[e][0].work,samples:samples[e]};
      rows.push(row);
      console.log(path.basename(enginePath).padEnd(24)+' '+config.padEnd(9)+' start CPU ms median '+f(row.startMs.median)+' (min '+f(row.startMs.min)+', max '+f(row.startMs.max)+')'
        +'; loadDictionary median '+f(row.loadMs.median)+' (min '+f(row.loadMs.min)+', max '+f(row.loadMs.max)+')'
        +'; first step median '+f(row.stepMs.median)+'; '+runs+' fresh processes'+(plain?', plain context':', vm context')+'; eligible '+row.eligibleEntries);
    }
  }
  if(out)fs.writeFileSync(out,JSON.stringify({tool:'engine/tools/start-cost.mjs',node:process.version,engines:engines.map(file=>({file,sha256:sha(file)})),
    clock:'thread CPU',host:'cloud session host (not a phone)',context:plain?'plain':'vm',profileLoad,rows},null,1)+'\n');
}
