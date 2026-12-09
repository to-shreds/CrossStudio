// Shared harness for the contract review. Loads the built bundle in a fresh vm context (as the
// engine tests do) and exposes call(args) -> parsed JSON. Nothing here writes to the repository.
import fs from 'node:fs';
import vm from 'node:vm';
export const REPO='/home/user/CrossStudio';
export const source=fs.readFileSync(REPO+'/engine/dist/crossword-engine.js','utf8');
export const data=name=>fs.readFileSync(REPO+'/data/'+name,'utf8');
export const banned=data('default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
export const realLoad=()=>({text:data('wordlist.txt'),qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),
  scoreCorrections:data('score-corrections.txt'),familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt'),
  curatedRules:data('curated-rules.txt')});
export function rawEngine({virtual=false,src=source}={}){
  const ctx=vm.createContext({});
  if(virtual)vm.runInContext(`(()=>{const Real=Date;let calls=0;const now=()=>Math.floor(calls++/8);
    globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};})();`,ctx);
  vm.runInContext(src,ctx);
  const call=args=>JSON.parse(ctx.CrosswordEngine.command(typeof args==='string'?args:JSON.stringify(args)));
  call.raw=json=>ctx.CrosswordEngine.command(json);
  call.ctx=ctx;
  return call;
}
export function engine(load,opts={}){
  const call=rawEngine(opts);
  const loaded=call({op:'loadDictionary',...(load||realLoad())});
  if(!loaded.ok)throw Error('load failed: '+loaded.error);
  call.loaded=loaded;
  return call;
}
export const catalog=()=>JSON.parse(fs.readFileSync(REPO+'/fixtures/bench-1.1/catalog.json','utf8')).cases;
export const cellsOf=L=>L.rows.flatMap(r=>r.split('').map(c=>c==='#'?'.':' '));
export function run(call,revision,{budgetMs=20,maxSteps=1e6,onStep=null}={}){
  let s=call({op:'snapshot'}),steps=0;
  while(s.searching&&steps++<maxSteps){s=call({op:'step',revision,budgetMs});if(onStep)onStep(s);}
  return s;
}
export function answers(solution,width,height){
  const out=[];
  for(let i=0;i<solution.length;i++){
    if(solution[i]==='.')continue;
    const x=i%width,y=Math.floor(i/width);
    for(const [dx,dy,starts,dir] of [[1,0,x===0||solution[i-1]==='.',0],[0,1,y===0||solution[i-width]==='.',1]]){
      if(!starts)continue;
      const cells=[];let xx=x,yy=y;
      while(xx<width&&yy<height&&solution[yy*width+xx]!=='.'){cells.push(yy*width+xx);xx+=dx;yy+=dy;}
      if(cells.length>1)out.push({dir,cells,word:cells.map(k=>solution[k]).join('')});
    }
  }
  return out;
}
export const show=(label,v)=>console.log(label,typeof v==='string'?v:JSON.stringify(v));
