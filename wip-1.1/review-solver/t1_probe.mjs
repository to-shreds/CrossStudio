import {loadFill2,slotsFor,seeded,brute,checkFill,show} from './lib.mjs';
const Fill2=loadFill2();
function randomGrid(rnd){
  for(;;){
    const w=3+Math.floor(rnd()*4),h=3+Math.floor(rnd()*4);
    const cells=Array(w*h).fill(' ');
    const blocks=rnd()<0.5?0:1+Math.floor(rnd()*3);
    for(let b=0;b<blocks;b++){const i=Math.floor(rnd()*w*h);cells[i]='.';cells[w*h-1-i]='.';}
    const slots=slotsFor(w,h,cells);
    if(!slots.length||slots.some(s=>s.cells.length<3))continue;
    const cover=new Map();for(const s of slots)for(const i of s.cells)cover.set(i,(cover.get(i)||0)+1);
    if(cells.some((c,i)=>c!=='.'&&cover.get(i)!==2))continue;
    return {w,h,cells};
  }
}
for(let c=0;c<25;c++){
  const seed=1+c,rnd=seeded(seed*7+3);
  const {w,h,cells}=randomGrid(rnd);
  const alphabet='ABCDEFGH'.slice(0,2+Math.floor(rnd()*4));
  const slots0=slotsFor(w,h,cells);
  const lengths=Array.from(new Set(slots0.map(s=>s.cells.length)));
  const density=[0.15,0.3,0.5,0.8][Math.floor(rnd()*4)];
  const words=new Set();
  for(const L of lengths){const total=Math.pow(alphabet.length,L);const target=Math.max(2,Math.min(400,Math.floor(total*density*(0.5+rnd()))));let n=0,guard=0;while(n<target&&guard++<target*3){let wd='';for(let k=0;k<L;k++)wd+=alphabet[Math.floor(rnd()*alphabet.length)];if(!words.has(wd)){words.add(wd);n++;}}}
  const list=Array.from(words);
  let t=Date.now();
  const truth=brute(w,h,cells,words,{onFill:()=>true,limitNodes:200000});
  const tb=Date.now()-t;
  const lex=new Fill2.Lexicon(list.map(wd=>[wd,50]));
  const slots=slotsFor(w,h,cells);
  t=Date.now();
  const s=new Fill2.FillSearch(lex,w,h,cells,slots,{random:seeded(seed),complete:true});
  let guard=0;while(!s.completed&&guard++<2000)s.step(5);
  const tc=Date.now()-t;
  console.log(seed,w+'x'+h,show(cells,w),'alpha',alphabet.length,'words',list.length,'brute',truth.count,truth.overflow?'OVERFLOW':'',truth.nodes,tb+'ms','complete',s.completed?(s.solution?'fill':'proof'):'running',s.nodes,tc+'ms');
}
