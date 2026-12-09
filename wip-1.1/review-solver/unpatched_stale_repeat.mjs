// Confirms the diagnosis of repro_stale_repeat.mjs: the same instance and seeds, with one line added
// in a scratch copy of the bundle (undo to the frame's mark before nextCandidate screens the next
// word). If the false proofs come from the stale state, they must all disappear.
import vm from 'node:vm';
import {loadEngine,runToEnd,slotsFor,seeded,brute,checkFill,show} from './lib.mjs';
import {fill2Original as fill2P1,bundleOriginal as bundleP1} from './patched.mjs';
const A='ABCDEF',rows=[],cols=[];
{const P=[];for(const a of A)for(const b of A)for(const c of A)for(const d of A)if(new Set([a,b,c,d]).size===4)P.push(a+b+c+d);rows.push(...P.slice(0,290));}
rows.push('GJGJ','JGJG','HKHK','KHKH','ILIL','LILI');
const pure=alpha=>{const out=[];for(const a of alpha)for(const b of alpha)for(const c of alpha)for(const d of alpha)out.push(a+b+c+d);return out;};
rows.push(...pure('MNOPQRS'),...pure('TUVWXYZ'));
for(const p of A)cols.push(p+'MM');
for(const h of 'GHI')for(const g of 'MNOPQRS')for(const k of 'MNOPQRS')cols.push(h+g+k);
for(const h of 'JKL')for(const g of 'TUVWXYZ')for(const k of 'TUVWXYZ')cols.push(h+g+k);
cols.push('MNT','MOU','MPV','MQW');
const all=rows.concat(cols),words=new Set(all),score=w=>w==='MMMM'?50:100;
const W=4,H=3,cells=Array(12).fill(' ');
const ctx=vm.createContext({});vm.runInContext(fill2P1+'\nglobalThis.Fill2=Fill2;',ctx);
const Fill2=ctx.Fill2,lex=new Fill2.Lexicon(all.map(w=>[w,score(w)])),slots=slotsFor(W,H,cells);
let proofs=0,fills=0;
for(let seed=1;seed<=20;seed++){
  const s=new Fill2.FillSearch(lex,W,H,cells,slots,{random:seeded(seed),complete:true});
  let guard=0;while(!s.completed&&guard++<100000)s.step(20);
  if(s.solution)fills++;else if(s.proof)proofs++;
}
console.log('ORIGINAL core, complete:true, seeds 1..20: '+fills+' found a fill, '+proofs+' claimed a proof');
const text=all.map(w=>w+';'+score(w)).join('\n');
let impossible=0,complete=0;
for(let seed=1;seed<=20;seed++){
  const call=loadEngine(text,{},{rate:1/8},bundleP1);
  call({op:'start',solver:2,revision:1,width:W,height:H,cells,seed,policy:{pangram:'off',duplication:'off',intensity:'quick',budgetMs:20000}});
  const s=runToEnd(call,1);
  if(s.state==='impossible')impossible++;else if(s.state==='complete'&&!checkFill(s.solution,W,H,cells,words).length)complete++;
}
console.log('ORIGINAL bundle, public API, seeds 1..20: complete '+complete+', impossible '+impossible);
