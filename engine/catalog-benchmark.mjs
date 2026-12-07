import fs from 'node:fs';import vm from 'node:vm';import {benchmarkProfile} from './tools/benchmark-profile.mjs';
const root=new URL('../',import.meta.url).pathname,profile=benchmarkProfile(root),ctx=vm.createContext({});vm.runInContext(fs.readFileSync(root+'engine/dist/crossword-engine.js','utf8'),ctx);
const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));call(profile.load);
const catalog=JSON.parse(fs.readFileSync(root+'fixtures/layout-catalog.json','utf8')),wanted=new Set(['original-21-2','original-21-5','original-21-6','cluster-21-1','open-15-4']);const results=[];
let revision=2000;
for(const t of catalog.templates.filter(t=>wanted.has(t.id))){
 const cells=t.rows.flatMap(row=>row.split('').map(c=>c==='#'?'.':' '));const start=Date.now();let s=call({op:'start',revision:++revision,width:t.size,height:t.size,cells,seed:2,...profile.start});
 while(s.searching&&!s.solution&&Date.now()-start<15000)s=call({op:'step',revision,budgetMs:18});
 const item={id:t.id,size:t.size,wordCount:t.metrics.wordCount,elapsedMs:Date.now()-start,state:s.state,validation:s.validation,solution:s.solution};results.push(item);console.log(JSON.stringify({...item,solution:!!s.solution}));
 if(s.solution){const f={id:t.id,width:t.size,height:t.size,cells,solution:s.solution,profile:'Familiar',validation:s.validation,elapsedMs:item.elapsedMs};fs.writeFileSync(root+'fixtures/phase2/catalog-'+t.id+'.json',JSON.stringify(f,null,2)+'\n');}
}
fs.writeFileSync(root+'engine/benchmarks/catalog-phase2.json',JSON.stringify({kind:'host-node-v8-not-android',timestamp:new Date().toISOString(),hashes:profile.hashes,results},null,2)+'\n');
