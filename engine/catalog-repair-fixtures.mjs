// Generate real reference completions for publication-sized Sunday layouts by
// cautiously opening a symmetric pair of blocks in the existing original grid.
// Temporary old-fill anchors guide generation only; final validation is against
// an entirely blank manual grid, with every automatic answer checked.
import fs from 'node:fs';import vm from 'node:vm';import {benchmarkProfile} from './tools/benchmark-profile.mjs';
const root=new URL('../',import.meta.url).pathname,profile=benchmarkProfile(root),ctx=vm.createContext({});vm.runInContext(fs.readFileSync(root+'engine/dist/crossword-engine.js','utf8'),ctx);const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));call(profile.load);
const t=JSON.parse(fs.readFileSync(root+'fixtures/templates.json','utf8')).templates.find(t=>t.size===21),n=21,warm=t.referenceSolutionRows.flatMap(r=>r.split('').map(c=>c==='#'?'.':c));
function slots(cells){const result=[];for(let y=0;y<n;y++)for(let x=0;x<n;x++){const i=y*n+x;if(cells[i]==='.')continue;for(const d of [0,1])if(d?(y===0||cells[i-n]==='.'):(x===0||cells[i-1]==='.')){const a=[];for(let yy=y,xx=x;yy<n&&xx<n&&cells[yy*n+xx]!=='.';yy+=d,xx+=1-d)a.push(yy*n+xx);result.push(a);}}return result;}
let rev=8000,count=0;const attempts=[];
for(let i=0;i<220&&count<3;i++){
 const j=440-i;if(warm[i]!=='.')continue;
 const empty=warm.map(c=>c==='.'?'.':' ');empty[i]=empty[j]=' ';
 const metrics=call({op:'gridMetrics',width:n,height:n,cells:empty});if(!metrics.connected||metrics.minLength<3||metrics.wordCount>140)continue;
 const entries=slots(empty);let released=new Set([i,j]);
 for(let radius=0;radius<2&&count<3;radius++){
  const next=new Set(released);for(const s of entries)if(s.some(i=>released.has(i)))for(const k of s)next.add(k);released=next;
  const cells=empty.map((c,k)=>c==='.'?'.':released.has(k)?' ':warm[k]);
  const start=Date.now();let s=call({op:'start',revision:++rev,width:n,height:n,cells,seed:3,...profile.start});
  while(s.searching&&!s.solution&&Date.now()-start<2000)s=call({op:'step',revision:rev,budgetMs:18});
  const record={opened:[i,j],radius:radius+1,wordCount:metrics.wordCount,elapsedMs:Date.now()-start,state:s.state};attempts.push(record);
  if(!s.solution)continue;
  const validation=call({op:'start',revision:++rev,width:n,height:n,cells:empty,warmSolution:s.solution,...profile.start});
  if(!validation.solution||!validation.validation?.valid||validation.validation.manualExceptions)throw Error('Generated reference failed fully automatic validation.');
  const id='sunday-publication-21-'+(++count),fixture={id,width:n,height:n,cells:empty,solution:s.solution,profile:'Familiar',metrics,validation:validation.validation,
    provenance:{kind:'original symmetric variation with temporary local-search anchors',base:'original-21-4',openedCells:[i,j],generationMs:record.elapsedMs,notColdFillTiming:true}};
  fs.writeFileSync(root+'fixtures/phase2/catalog-'+id+'.json',JSON.stringify(fixture,null,2)+'\n');console.log(JSON.stringify({id,metrics,opened:[i,j],generationMs:record.elapsedMs}));break;
 }
}
fs.writeFileSync(root+'engine/benchmarks/catalog-repair-generation.json',JSON.stringify({kind:'fixture-generation-not-cold-search-timing',timestamp:new Date().toISOString(),hashes:profile.hashes,generated:count,attempts},null,2)+'\n');
console.log(JSON.stringify({generated:count,attempts:attempts.length}));
