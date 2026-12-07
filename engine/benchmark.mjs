import fs from 'node:fs';
import vm from 'node:vm';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {benchmarkProfile} from './tools/benchmark-profile.mjs';
const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
const context=vm.createContext({});
vm.runInContext(fs.readFileSync(path.join(root,'engine/dist/crossword-engine.js'),'utf8'),context);
const call=args=>JSON.parse(context.CrosswordEngine.command(JSON.stringify(args)));
const profile=benchmarkProfile(root);
const seed=Number(process.env.CROSSWORD_SEED||1);
const maxMs=Number(process.env.CROSSWORD_BENCHMARK_MS||30000);
const begin=Date.now();
const dictionary=call(profile.load);
const loadMs=Date.now()-begin;
console.log(JSON.stringify({profile:profile.name,dictionary,loadMs}));
if(!dictionary.ok)throw Error(dictionary.error||'Dictionary load failed.');
const cases=process.argv.slice(2);
const rows=[];
for(const name of cases){
  const file=path.resolve(root,name);
  const fixture=JSON.parse(fs.readFileSync(file,'utf8'));
  const start=Date.now();
  let s=call({op:'start',revision:rows.length+1,width:fixture.width,height:fixture.height,cells:fixture.cells,seed,...profile.start});
  let firstMs=s.solution?0:null,maxStepMs=0;
  const latencies=[];
  while(s.searching&&Date.now()-start<maxMs){
    const before=Date.now();s=call({op:'step',revision:rows.length+1,budgetMs:20});
    const latency=Date.now()-before;latencies.push(latency);maxStepMs=Math.max(maxStepMs,latency);
    if(s.solution&&firstMs===null){firstMs=Date.now()-start;console.log(JSON.stringify({case:name,firstMs}));}
    if(firstMs!==null&&Date.now()-start>firstMs+1000)break;
  }
  latencies.sort((a,b)=>a-b);
  const row={case:name,profile:profile.name,seed,width:fixture.width,height:fixture.height,state:s.state,firstMs,totalMs:Date.now()-start,maxStepMs,p95StepMs:latencies[Math.floor(latencies.length*.95)]||0,steps:s.steps,restarts:s.restarts,candidateVisits:s.candidateVisits,improvements:s.improvements,validation:s.validation};
  rows.push(row);console.log(JSON.stringify(row));
  if(s.solution){const solved={...fixture,solution:s.solution,benchmark:row};fs.mkdirSync(path.join(root,'engine/benchmarks'),{recursive:true});fs.writeFileSync(path.join(root,'engine/benchmarks',profile.name+'-'+seed+'-'+path.basename(file)),JSON.stringify(solved,null,2)+'\n');}
  call({op:'cancel',revision:rows.length});
}
fs.mkdirSync(path.join(root,'engine/benchmarks'),{recursive:true});
const report={kind:'host-node-v8-not-android',timestamp:new Date().toISOString(),node:process.version,platform:process.platform,profile:profile.name,seed,hashes:profile.hashes,loadMs,dictionary,bannedCount:profile.banned.length,cases:rows};
fs.writeFileSync(path.join(root,'engine/benchmarks/latest-'+profile.name+'-'+seed+'.json'),JSON.stringify(report,null,2)+'\n');
