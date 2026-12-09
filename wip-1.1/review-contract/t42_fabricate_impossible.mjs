// Item 6. The same three cases the engine just filled, as a result file in which an engine claims
// each is impossible (the claim is false: bench/scratch-real.json holds a valid fill of each).
import fs from 'node:fs';
const real=JSON.parse(fs.readFileSync('/home/user/work/review-contract/bench/scratch-real.json','utf8'));
const fake={...real,results:real.results.map(r=>({id:r.id,kind:r.kind,size:r.size,seed:r.seed,budgetMs:r.budgetMs,state:'impossible',policyState:'not_found',reason:'impossible',
  timedOut:false,startMs:r.startMs,firstFillMs:null,engineQualifiedMs:null,totalMs:900,cpuMs:900,peakRssMb:r.peakRssMb,steps:10,maxStepMs:20,restarts:0,visits:0,engineQualifies:null,
  impossibleBecause:[{type:'exhaustive_contradiction'}],solution:null,firstSolution:null}))};
fs.writeFileSync('/home/user/work/review-contract/bench/scratch-fake-impossible.json',JSON.stringify(fake,null,1)+'\n');
// coverage: a result file that holds only the first case
fs.writeFileSync('/home/user/work/review-contract/bench/scratch-real-first-only.json',JSON.stringify({...real,results:real.results.slice(0,1)},null,1)+'\n');
console.log('wrote the fabricated files');
