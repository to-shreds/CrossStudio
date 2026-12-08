import fs from 'node:fs';import vm from 'node:vm';import {createHash} from 'node:crypto';import {benchmarkProfile} from './tools/benchmark-profile.mjs';
const root=new URL('../',import.meta.url).pathname,profile=benchmarkProfile(root),ctx=vm.createContext({});
vm.runInContext(fs.readFileSync(root+'engine/dist/crossword-engine.js','utf8'),ctx);const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));
const began=Date.now(),dictionary=call(profile.load),loadMs=Date.now()-began;let revision=1000;
const cases=[];
for(const n of [15,21])for(const mode of ['cold','nearComplete','editFromOrdinary']){
 const f=JSON.parse(fs.readFileSync(root+'fixtures/phase2/rebus-'+n+'.json','utf8')),cells=mode==='nearComplete'?f.nearCompleteCells:f.cells,rev=++revision;
 const t=JSON.parse(fs.readFileSync(root+'fixtures/templates.json','utf8')).templates.find(t=>t.size===n);
 const warmSolution=mode==='editFromOrdinary'?t.referenceSolutionRows.flatMap(row=>row.split('').map(c=>c==='#'?'.':c)):undefined;
 const start=Date.now();let s=call({op:'start',revision:rev,width:n,height:n,cells,warmSolution,...profile.start,seed:2}),maxStepMs=0;
 while(s.searching&&!s.solution&&Date.now()-start<20000){const tick=Date.now();s=call({op:'step',revision:rev,budgetMs:18});maxStepMs=Math.max(maxStepMs,Date.now()-tick);}
 cases.push({kind:'rebus',size:n,mode,elapsedMs:Date.now()-start,maxStepMs,state:s.state,validation:s.validation,solution:s.solution,rebusCell:f.rebusCell,rebusToken:f.rebusToken});
 console.log(JSON.stringify({...cases.at(-1),solution:!!s.solution}));
}
const starters=JSON.parse(fs.readFileSync(root+'fixtures/templates.json','utf8')).templates;
for(const n of [15,21]){
 const t=starters.find(t=>t.size===n),edit=JSON.parse(fs.readFileSync(root+'engine/benchmarks/live-edits-familiar-'+n+'.json','utf8')).edits[0],newGrid=edit.solution;
 const row=(n-1)/2,first=row*n;let begin=first;while(newGrid[begin]==='.')begin++;let end=begin;while(end<first+n&&newGrid[end]!=='.')end++;
 // A center row may begin with a short entry; choose the longest Across entry there.
 let spans=[];for(let x=0;x<n;){if(newGrid[first+x]==='.'){x++;continue;}let y=x;while(y<n&&newGrid[first+y]!=='.')y++;spans.push([first+x,first+y]);x=y;}
 [begin,end]=spans.sort((a,b)=>(b[1]-b[0])-(a[1]-a[0]))[0];
 const reveal=newGrid.slice(begin,end).join(''),layout={...t,cells:t.rows.flatMap(row=>row.split('').map(c=>c==='#'?'.':' ')),warmSolution:t.referenceSolutionRows.flatMap(row=>row.split('').map(c=>c==='#'?'.':c))},rev=++revision;
 const start=Date.now();let s=call({op:'themeStart',revision:rev,themeWords:[{answer:edit.word},{answer:reveal,revealer:true}],layouts:[layout],revealerPosition:'center',maxResults:1,maxAttempts:12,perAttemptMs:5000,maxTotalMs:30000,...profile.start,seed:2});
 while(s.searching&&Date.now()-start<31000)s=call({op:'themeStep',revision:rev,budgetMs:18});
 cases.push({kind:'theme',size:n,elapsedMs:Date.now()-start,requested:[edit.word,reveal],perAttemptMs:5000,maxTotalMs:30000,seed:2,layoutId:t.id,state:s.state,attempts:s.attempts,results:s.results});
 console.log(JSON.stringify({...cases.at(-1),results:s.results.map(p=>({layoutId:p.layoutId,placements:p.placements,validation:p.validation}))}));
}
const report={kind:'host-node-v8-not-android',timestamp:new Date().toISOString(),hashes:profile.hashes,loadMs,dictionary,cases};
const reportDir = process.env.CROSSWORD_BENCHMARK_DIR || root + 'engine/benchmarks';
fs.mkdirSync(reportDir, {recursive:true});
fs.writeFileSync(reportDir + '/phase2.json',JSON.stringify(report,null,2)+'\n');
