// cancel keeps the best fill; resultSerial; alternatives; reroll; stale revisions (real data).
import {engine,run,show,catalog,cellsOf,banned,answers} from './lib.mjs';
const cat=catalog();const L=cat.find(c=>c.id==='open-15-4');const cells=cellsOf(L);
const call=engine();
const base={op:'start',solver:2,width:15,height:15,cells,banned,profile:'curated',advanced:true};
const pol=(i,ms)=>({pangram:'require',duplication:'require',intensity:i,budgetMs:ms});
console.log('--- 1. resultSerial and best-so-far while stepping; cancel');
call({...base,revision:1,seed:1,policy:pol('best',60000)});
let s=call({op:'snapshot'}),serials=[],last=null,changedWithoutSerial=0,serialWithoutChange=0,worse=0,prevReport=null;
const better=(a,b)=>a.qualifies!==b.qualifies?a.qualifies:a.rankMissing!==b.rankMissing?a.rankMissing<b.rankMissing:a.rankStrict!==b.rankStrict?a.rankStrict<b.rankStrict:a.objective>b.objective+1e-9;
const t0=Date.now();
while(s.searching&&Date.now()-t0<6000){
  const before=s;s=call({op:'step',revision:1,budgetMs:18});
  const sol=s.solution?s.solution.join(''):null,old=before.solution?before.solution.join(''):null;
  if(sol!==old&&s.resultSerial===before.resultSerial)changedWithoutSerial++;
  if(sol===old&&s.resultSerial!==before.resultSerial)serialWithoutChange++;
  if(s.resultSerial!==before.resultSerial){serials.push(s.resultSerial);if(prevReport&&better(prevReport,s.policy))worse++;prevReport=s.policy;}
}
show('after 6 s',{state:s.state,searching:s.searching,serials:serials.length,changedWithoutSerial,serialWithoutChange,worse,policyState:s.policyState,missing:s.policy&&s.policy.pangram.missing});
const c=call({op:'cancel',revision:1});
show('cancel',{state:c.state,searching:c.searching,sameSolution:JSON.stringify(c.solution)===JSON.stringify(s.solution),serial:c.resultSerial===s.resultSerial,policyState:c.policyState,reason:c.policyReason,phase:c.phase});
show('validate kept fill',call({op:'validate',solution:c.solution}).valid);
const alt=call({op:'alternatives',revision:1}).alternatives;
show('alternatives after cancel',alt.map(a=>({id:a.id,current:a.current,valid:a.validation.valid,q:a.summary.qualifies,missing:a.summary.missing.join(''),changes:a.changes.length})));
show('alternatives all re-validate',alt.every(a=>call({op:'validate',solution:a.solution}).valid));
show('alternatives stale revision',call({op:'alternatives',revision:0}));
show('candidates stale revision keys',Object.keys(call({op:'candidates',revision:0,cell:0,direction:0})).join(','));
show('step after cancel',(()=>{const x=call({op:'step',revision:1});return {state:x.state,searching:x.searching,same:JSON.stringify(x.solution)===JSON.stringify(c.solution)};})());
show('cancel twice',call({op:'cancel',revision:1}).state);
show('cancel wrong revision',(()=>{const x=call({op:'cancel',revision:99});return {state:x.state,stale:x.stale,revision:x.revision};})());

console.log('--- 2. new start: does the old fill leak in? reroll and hints');
const kept=c.solution;
let n=call({...base,revision:2,seed:1,policy:pol('quick',6000)});
show('fresh start snapshot',{state:n.state,solution:n.solution,serial:n.resultSerial,alternativesCount:n.alternativesCount,validation:n.validation,policy:n.policy,policyState:n.policyState,policyDiagnostics:n.policyDiagnostics,policyReason:n.policyReason});
n=run(call,2);const fresh=n.solution;
show('fresh result equals the earlier fill',JSON.stringify(fresh)===JSON.stringify(kept));
n=call({...base,revision:3,seed:1,hints:kept,policy:{pangram:'off',duplication:'off',intensity:'quick',budgetMs:6000}});n=run(call,3);
const same=(a,b)=>a.filter((t,i)=>t===b[i]).length;
show('with hints = earlier fill, policy off: squares kept',same(n.solution,kept)+'/'+kept.length);
n=call({...base,revision:4,seed:1,hints:kept,reroll:true,policy:{pangram:'off',duplication:'off',intensity:'quick',budgetMs:6000}});n=run(call,4);
show('with hints and reroll: squares kept',same(n.solution,kept)+'/'+kept.length);
n=call({...base,revision:5,seed:1,warmSolution:kept,policy:{pangram:'off',duplication:'off',intensity:'quick',budgetMs:6000}});n=run(call,5);
show('with warmSolution: squares kept',same(n.solution,kept)+'/'+kept.length);
// hints that disagree with a locked square
const locked=cells.slice();const a0=answers(kept,15,15)[0];a0.cells.forEach((k,i)=>{locked[k]=kept[k];});
const otherHints=fresh.slice();
n=call({...base,revision:6,cells:locked,seed:1,hints:otherHints,policy:{pangram:'off',duplication:'off',intensity:'quick',budgetMs:6000}});n=run(call,6);
show('hints disagree with a locked answer',{state:n.state,valid:n.validation&&n.validation.valid,lockedKept:a0.cells.every(k=>n.solution[k]===kept[k])});
console.log('--- 3. stale revision after a newer start');
show('step old revision 5',(()=>{const x=call({op:'step',revision:5});return {stale:x.stale,revision:x.revision,state:x.state};})());
show('cancel old revision 5',(()=>{const x=call({op:'cancel',revision:5});return {stale:x.stale,revision:x.revision,state:x.state};})());
