// The app applies a chosen fill ("Use this fill", and after Improve) by sending a new `start` with
// warmSolution = the chosen fill and settle:true (MainActivity.java 266, 407, 419, 508), expecting
// the engine to keep that fill and stop. What the two paths do with exactly that request.
import {engine,run,catalog,cellsOf,banned} from './lib.mjs';
const c=catalog().find(x=>x.id==='themed-daily-15-021');const cells=cellsOf(c);
const call=engine();
const pol={pangram:'require',duplication:'require',intensity:'quick',budgetMs:6000};
const base={op:'start',width:15,height:15,cells,banned,profile:'curated',advanced:true,policy:pol,seed:5};
call({...base,solver:2,revision:1});let s=run(call,1);
const alts=call({op:'alternatives',revision:1}).alternatives;
const chosen=(alts.find(a=>!a.current)||alts[0]).solution;
const same=sol=>sol?sol.filter((t,i)=>t===chosen[i]).length:0;
console.log('first search:',s.state,s.policyState,'alternatives',alts.length,'; the constructor picks one that is not the current fill');
for(const solver of [1,2]){
  const rev=10+solver;
  const st=call({...base,...(solver===2?{solver:2}:{}),revision:rev,warmSolution:chosen,settle:true});
  console.log(`solver ${solver} start reply: state ${st.state} searching ${st.searching} phase ${st.phase} solution ${st.solution?same(st.solution)+'/225 squares equal the chosen fill':'null'}`);
  const end=run(call,rev);
  console.log(`solver ${solver} at the end:  state ${end.state} steps ${end.steps} elapsedMs ${end.elapsedMs} solution ${end.solution?same(end.solution)+'/225 squares equal the chosen fill':'null'}`);
}
// The same through hints (the 1.1 argument) for completeness.
const st=call({...base,solver:2,revision:20,hints:chosen,settle:true});
const end=run(call,20);
console.log(`solver 2 with hints + settle: start solution ${st.solution?'present':'null'}; end ${end.state}, ${same(end.solution)}/225 squares equal the chosen fill`);
