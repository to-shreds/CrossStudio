// Item 5. Single-call cost of the read-only ops the app would issue between steps on the same
// worker thread (they queue behind, and delay, the step loop), on a 21x21 fill.
import {performance} from 'node:perf_hooks';
import {engine,catalog,cellsOf,banned,answers} from './lib.mjs';
const c=catalog().find(x=>x.id==='original-21-4');const cells=cellsOf(c);
const settings={banned,profile:'curated',advanced:true};
const pol={pangram:'require',duplication:'require',intensity:'quick',budgetMs:6000};
// Engine A makes a fill. Engine B is fresh (cold caches) and is asked about that fill.
const A=engine();
A({op:'start',solver:2,revision:1,width:21,height:21,cells,seed:1,...settings,policy:pol});
let s=A({op:'snapshot'});while(s.searching)s=A({op:'step',revision:1,budgetMs:18});
const fill=s.solution;const words=answers(fill,21,21).map(a=>a.word);
console.log('fill',s.state,s.policyState,'answers',words.length);
const B=engine();
B({op:'start',solver:2,revision:1,width:21,height:21,cells,seed:1,...settings,policy:pol});B({op:'cancel',revision:1});
const time=(label,args,call=B)=>{const json=JSON.stringify(args);const t=performance.now();const out=call.raw(json);const ms=performance.now()-t;console.log(label.padEnd(58),ms.toFixed(1).padStart(7),'ms  reply',String(out.length).padStart(7),'bytes');return JSON.parse(out);};
time('policyReport, 21x21 fill, first call (cold caches)',{op:'policyReport',revision:1,solution:fill,policy:pol});
time('policyReport, same fill again',{op:'policyReport',revision:1,solution:fill,policy:pol});
time('validate',{op:'validate',revision:1,solution:fill});
time('wordFamilies, 144 answers',{op:'wordFamilies',words});
time('wordQuality, 144 answers',{op:'wordQuality',words});
time('qualityReview, 21x21',{op:'qualityReview',width:21,height:21,cells,solution:fill,policy:pol});
time('candidates, 1 Across, limit 100',{op:'candidates',revision:1,cell:0,direction:0,limit:100});
time('alternatives (engine that searched)',{op:'alternatives',revision:1},A);
time('snapshot (engine that searched)',{op:'snapshot'},A);
time('eligibility, 5 words, same settings',{op:'eligibility',words:['OBOE','CORA','QUIP','INA','EPEE'],...settings});
time('eligibility, 5 words, default settings (profile rebuilt)',{op:'eligibility',words:['OBOE','CORA','QUIP','INA','EPEE']});
time('eligibility, 5 words, Curated again (profile rebuilt)',{op:'eligibility',words:['OBOE','CORA','QUIP','INA','EPEE'],...settings});
