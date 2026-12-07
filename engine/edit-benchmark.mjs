import fs from 'node:fs';
import vm from 'node:vm';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {benchmarkProfile} from './tools/benchmark-profile.mjs';
const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
const context=vm.createContext({});
vm.runInContext(fs.readFileSync(path.join(root,'engine/dist/crossword-engine.js'),'utf8'),context);
const call=a=>JSON.parse(context.CrosswordEngine.command(JSON.stringify(a)));
const profile=benchmarkProfile(root);
const dictionary=call(profile.load);
if(!dictionary.ok)throw Error(dictionary.error||'Dictionary load failed.');
const f=JSON.parse(fs.readFileSync(path.resolve(root,process.argv[2]||'fixtures/benchmarks/open-15-2.json'),'utf8'));
let revision=1;
function run(args,maxMs=15000){const t=Date.now();let s=call({op:'start',revision:revision++,...args,...profile.start});let maxSliceMs=0,phases=[s.phase];while(s.searching&&!s.solution&&Date.now()-t<maxMs){const k=Date.now();s=call({op:'step',revision:s.revision,budgetMs:15});maxSliceMs=Math.max(maxSliceMs,Date.now()-k);if(!phases.includes(s.phase))phases.push(s.phase);}return {...s,totalMs:Date.now()-t,maxSliceMs,phases};}
const b=process.argv[3]?{...JSON.parse(fs.readFileSync(path.resolve(root,process.argv[3]),'utf8')),totalMs:null,state:'precomputed-target'}:run({width:f.width,height:f.height,cells:f.cells,seed:2,reroll:true});
console.log(JSON.stringify({phase:'second-completion',totalMs:b.totalMs,state:b.state,validation:b.validation}));
if(!b.solution)process.exit(1);
const slots=[];
for(let i=0;i<f.cells.length;i++){
  if(f.cells[i]==='.')continue;const sx=i%f.width,sy=Math.floor(i/f.width);
  for(const d of [0,1]){
    if(d===0?sx>0&&f.cells[i-1]!=='.':sy>0&&f.cells[i-f.width]!=='.')continue;
    const cs=[];let x=sx,y=sy;
    while(x<f.width&&y<f.height&&f.cells[y*f.width+x]!=='.'){cs.push(y*f.width+x);x+=d===0?1:0;y+=d===1?1:0;}
    slots.push({cells:cs,direction:d});
  }
}
const different=slots.filter(s=>s.cells.map(i=>b.solution[i]).join('')!==s.cells.map(i=>f.solution[i]).join(''));
const manual=f.cells.slice();let warm=f.solution.slice();const rows=[];
for(const s of different){
  if(rows.length>=6)break;
  const old=s.cells.map(i=>warm[i]).join('');const word=s.cells.map(i=>b.solution[i]).join('');
  if(old===word)continue;
  for(let j=0;j<s.cells.length;j++)manual[s.cells[j]]=word[j];
  const result=run({width:f.width,height:f.height,cells:manual,warmSolution:warm,seed:1});
  const row={old,word,cells:s.cells,direction:s.direction,totalMs:result.totalMs,maxSliceMs:result.maxSliceMs,phases:result.phases,restarts:result.restarts,state:result.state,validation:result.validation,solution:result.solution};
  rows.push(row);console.log(JSON.stringify({...row,solution:undefined}));
  if(result.solution)warm=result.solution;else break;
}
const report={kind:'host-node-v8-not-android',timestamp:new Date().toISOString(),fixture:f.id,profile:profile.name,hashes:profile.hashes,dictionary,bannedCount:profile.banned.length,secondCompletionMs:b.totalMs,secondCompletionSource:process.argv[3]||'fresh-search-seed-2',edits:rows};
fs.mkdirSync(path.join(root,'engine/benchmarks'),{recursive:true});
fs.writeFileSync(path.join(root,'engine/benchmarks','live-edits-'+profile.name+'-'+f.width+'.json'),JSON.stringify(report,null,2)+'\n');
