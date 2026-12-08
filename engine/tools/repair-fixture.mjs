// Writes fixtures/scenarios/repair-<size>.json: a reviewed layout with its longest Across answer
// typed (protected by default) and a crossing Down answer typed with one wrong letter and its last
// square blank. The wrong letter is chosen so the production engine proves the grid has no fill.
// Rerunning reproduces the same files from the pinned inputs.
import fs from 'node:fs';
import vm from 'node:vm';
import {benchmarkProfile} from './benchmark-profile.mjs';
const root=new URL('../../',import.meta.url).pathname;
const profile=benchmarkProfile(root);
const ctx=vm.createContext({});vm.runInContext(fs.readFileSync(root+'engine/dist/crossword-engine.js','utf8'),ctx);
const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));
if(!call(profile.load).ok)throw Error('Dictionary failed');
function entries(width,cells){
  const out=[],height=cells.length/width;
  for(let i=0;i<cells.length;i++)for(const [dx,dy,dir] of [[1,0,0],[0,1,1]]){
    const x=i%width,y=Math.floor(i/width);if(cells[i]==='.')continue;
    if(dx?x>0&&cells[i-1]!=='.':y>0&&cells[i-width]!=='.')continue;
    const run=[];for(let xx=x,yy=y;xx<width&&yy<height&&cells[yy*width+xx]!=='.';xx+=dx,yy+=dy)run.push(yy*width+xx);
    out.push({dir,cells:run});
  }
  return out;
}
for(const [size,name] of [[15,'daily15'],[21,'sunday21']]){
  const f=JSON.parse(fs.readFileSync(root+'fixtures/benchmarks/'+name+'-reviewed.json','utf8'));
  const all=entries(f.width,f.cells);
  const across=all.filter(e=>e.dir===0).sort((a,b)=>b.cells.length-a.cells.length||a.cells[0]-b.cells[0])[0];
  let found=null;
  search:for(const down of all.filter(e=>e.dir===1&&e.cells.length>=5&&e.cells.some(i=>across.cells.includes(i)))){
    const shared=down.cells.find(i=>across.cells.includes(i));
    if(shared===down.cells.at(-1))continue;
    for(let p=1;p<down.cells.length-1;p++){
      const wrong=down.cells[p];if(wrong===shared)continue;
      for(const letter of 'QXZJ'){
        if(letter===f.solution[wrong])continue;
        const cells=f.cells.slice();
        for(const i of across.cells.concat(down.cells.slice(0,-1)))cells[i]=f.solution[i];
        cells[wrong]=letter;
        if(call({op:'start',revision:1,width:size,height:size,cells,...profile.start}).state==='impossible'){found={cells,shared,wrong,down};break search;}
      }
    }
  }
  if(!found)throw Error('No scenario for '+name);
  const out={source:'fixtures/benchmarks/'+name+'-reviewed.json',generator:'engine/tools/repair-fixture.mjs',size,
    description:'Longest Across answer typed and protected; a crossing Down answer typed with one wrong letter and its last square blank. The production engine proves the typed grid has no fill.',
    cells:found.cells,protectedCells:across.cells,sharedCell:found.shared,wrongCell:found.wrong,downCells:found.down.cells,referenceLetter:f.solution[found.wrong]};
  fs.writeFileSync(root+'fixtures/scenarios/repair-'+size+'.json',JSON.stringify(out,null,1)+'\n');
  console.log(size,'wrong',found.wrong,found.cells[found.wrong],'reference',f.solution[found.wrong]);
}
