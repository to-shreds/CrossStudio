// Reproduction: a complete run skips candidates because nextCandidate() asks repeats() before the
// previous candidate's propagation has been undone (engine/src/fill2.js, nextCandidate and the
// candidate loop in step()). With no repeat-family rule this bites in the "every word outside the
// sample" pass (slots with more than 192 words), where repeats() runs unguarded.
//
// Grid: 4 wide, 3 high, all open, no locks, no required words, no policy requirements.
// Word list (built below), by design:
//   rows (4 letters)   P: 290 words over A-F with four different letters
//                      H: six words mixing G-I with J-L
//                      every word over M-S, and every word over T-Z (MMMM has the lowest score)
//   columns (3)        pMM for p in A-F; h g g' with h in G-I and g,g' in M-S; h g g' with h in
//                      J-L and g,g' in T-Z; and MNT MOU MPV MQW
// Every fill has MMMM as 1-Across (brute force below counts them). A P word in 1-Across forces
// MMMM into row 2 and row 3, which fails as a repeat; that failed attempt leaves MMMM in usedWords,
// and when MMMM itself comes up next for 1-Across it is dropped as "a repeat".
import {loadEngine,runToEnd,loadFill2,slotsFor,seeded,brute,checkFill,show} from './lib.mjs';

function build(){
  const rows=[],cols=[];
  const P=[];const A='ABCDEF';
  for(const a of A)for(const b of A)for(const c of A)for(const d of A)if(new Set([a,b,c,d]).size===4)P.push(a+b+c+d);
  rows.push(...P.slice(0,290));
  rows.push('GJGJ','JGJG','HKHK','KHKH','ILIL','LILI');
  const pure=alpha=>{const out=[];for(const a of alpha)for(const b of alpha)for(const c of alpha)for(const d of alpha)out.push(a+b+c+d);return out;};
  rows.push(...pure('MNOPQRS'),...pure('TUVWXYZ'));
  for(const p of A)cols.push(p+'MM');
  for(const h of 'GHI')for(const g of 'MNOPQRS')for(const k of 'MNOPQRS')cols.push(h+g+k);
  for(const h of 'JKL')for(const g of 'TUVWXYZ')for(const k of 'TUVWXYZ')cols.push(h+g+k);
  cols.push('MNT','MOU','MPV','MQW');
  return {rows,cols};
}
const {rows,cols}=build();
const all=rows.concat(cols),words=new Set(all);
const score=w=>w==='MMMM'?50:100;
const W=4,H=3,cells=Array(12).fill(' ');
const truth=brute(W,H,cells,words,{});
let example=null;brute(W,H,cells,words,{onFill:s=>{example=s;return true;}});
console.log('brute force: '+truth.count+' fills exist, for example '+show(example,W));
console.log('word list: '+rows.length+' four-letter and '+cols.length+' three-letter words');

// 1. The search core alone, complete:true.
{
  const Fill2=loadFill2();
  const lex=new Fill2.Lexicon(all.map(w=>[w,score(w)]));
  const slots=slotsFor(W,H,cells);
  let proofs=0,fills=0;const seedsWithProof=[];
  for(let seed=1;seed<=20;seed++){
    const s=new Fill2.FillSearch(lex,W,H,cells,slots,{random:seeded(seed),complete:true});
    let guard=0;while(!s.completed&&guard++<100000)s.step(20);
    if(s.solution)fills++;else if(s.proof){proofs++;seedsWithProof.push(seed);}
  }
  console.log('core, complete:true, seeds 1..20: '+fills+' found a fill, '+proofs+' claimed a proof that none exists (seeds '+seedsWithProof.join(',')+')');
}

// 2. The public API, solver 2, no requirements.
{
  const text=all.map(w=>w+';'+score(w)).join('\n');
  let impossible=0,complete=0,other=0;const detail=[];
  for(let seed=1;seed<=20;seed++){
    const call=loadEngine(text,{},{rate:1/8});
    call({op:'start',solver:2,revision:1,width:W,height:H,cells,seed,policy:{pangram:'off',duplication:'off',intensity:'quick',budgetMs:20000}});
    const s=runToEnd(call,1);
    if(s.state==='impossible'){impossible++;if(detail.length<2)detail.push({seed,state:s.state,solution:s.solution,diagnostics:s.diagnostics,policyReason:s.policyReason});}
    else if(s.state==='complete'){complete++;const f=checkFill(s.solution,W,H,cells,words);if(f.length)console.log('invalid fill',f);}
    else other++;
  }
  console.log('public API, solver 2, seeds 1..20: complete '+complete+', impossible '+impossible+', other '+other);
  for(const d of detail)console.log(JSON.stringify(d));
}
