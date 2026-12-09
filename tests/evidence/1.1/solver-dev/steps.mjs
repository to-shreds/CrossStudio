// Largest `step` call per result set. The benchmark calls `step` with `budgetMs` 20 (the app uses
// 18); the figure is the longest single call in a run, the whole command with its reply, measured
// with the clock the run used.
// Usage: node steps.mjs <dir> <tag> [<tag> ...]
import fs from 'node:fs';
const [dir,...tags]=process.argv.slice(2);
console.log('| Result set | Runs | Largest step | p95 of the runs\' largest step | Median | Runs over 50 ms | Run with the largest step |');
console.log('|---|---|---|---|---|---|---|');
for(const tag of tags){
  const runs=[];
  for(let k=0;k<8;k++){const f=`${dir}/${tag}-${k}.json`;if(fs.existsSync(f))runs.push(...JSON.parse(fs.readFileSync(f,'utf8')).results);}
  if(!runs.length){console.log(`| ${tag} | 0 | | | | | |`);continue;}
  const a=runs.map(r=>r.maxStepMs).sort((x,y)=>x-y),top=runs.reduce((m,r)=>r.maxStepMs>m.maxStepMs?r:m,runs[0]);
  console.log(`| ${tag} | ${runs.length} | ${a[a.length-1]} ms | ${a[Math.min(a.length-1,Math.floor(a.length*0.95))]} ms | ${a[a.length>>1]} ms | ${a.filter(v=>v>50).length} | ${top.id} seed ${top.seed} |`);
}
