import fs from 'node:fs';
import vm from 'node:vm';
import path from 'node:path';
const root=path.resolve(import.meta.dirname,'../..');
const context=vm.createContext({});
vm.runInContext(fs.readFileSync(path.join(root,'engine/dist/crossword-engine.js'),'utf8'),context);
const call=args=>JSON.parse(context.CrosswordEngine.command(JSON.stringify(args)));
const bans=JSON.parse(fs.readFileSync(path.join(root,'data/default-exclusions.json'),'utf8')).banned;
console.log(JSON.stringify(call({op:'loadDictionary',text:fs.readFileSync(path.join(root,'data/wordlist.txt'),'utf8')})));
let revision=100;
const report=[];
for(const id of process.argv.slice(2)){
  const fixture=JSON.parse(fs.readFileSync(path.join(root,'fixtures/patterns',id+'.json'),'utf8'));
  const t=Date.now();
  let s=call({op:'start',revision:++revision,width:fixture.width,height:fixture.height,cells:fixture.cells,minScore:50,banned:bans,seed:1});
  let firstMs=s.solution?0:null,maxStepMs=0;
  while(s.searching&&Date.now()-t<20000){
    const b=Date.now();s=call({op:'step',revision,budgetMs:15});
    maxStepMs=Math.max(maxStepMs,Date.now()-b);
    if(s.solution&&firstMs===null) firstMs=Date.now()-t;
    if(firstMs!==null) break;
  }
  const row={id,state:s.state,firstMs,totalMs:Date.now()-t,maxStepMs,steps:s.steps,candidateVisits:s.candidateVisits,validation:s.validation,banned:bans,minScore:50};
  console.log(JSON.stringify(row));report.push(row);
  fs.mkdirSync(path.join(root,'fixtures/benchmarks'),{recursive:true});
  if(s.solution) fs.writeFileSync(path.join(root,'fixtures/benchmarks',id+'.json'),JSON.stringify({...fixture,solution:s.solution,benchmark:row},null,2)+'\n');
  fs.writeFileSync(path.join(root,'fixtures/benchmarks/results.json'),JSON.stringify({runtime:'Host Node/V8, not Android',cases:report},null,2)+'\n');
  call({op:'cancel',revision});
}
