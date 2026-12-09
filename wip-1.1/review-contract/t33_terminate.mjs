// The app cancels a stale `step` by terminating V8 execution (EngineController.interruptStaleStep
// calls V8Runtime.terminateExecution while a step is being evaluated), then sends a new `start`.
// Node can do the same to a running call: vm.runInContext(..., {timeout}) terminates execution.
// This script terminates one chosen `step` and looks at what the engine keeps afterwards.
import vm from 'node:vm';
import {banned,catalog,cellsOf} from './lib.mjs';
import {probeEngine} from './probe.mjs';
const call=probeEngine();
const ctx=call.ctx;
const settings={minScore:50,banned,profile:'curated',advanced:true,policy:{pangram:'require',duplication:'require',intensity:'quick'}};
const layout=id=>{const c=catalog().find(x=>x.id===id);return {width:c.size,height:c.size,cells:cellsOf(c)};};
const terminated=(args,timeout)=>{ctx.__json=JSON.stringify(args);try{vm.runInContext('CrosswordEngine.command(__json)',ctx,{timeout});return false;}catch(e){return e.code||String(e);}};
let s=call({op:'start',solver:2,revision:1,seed:1,...layout('themed-daily-15-021'),...settings});
let steps=0;
while(s.searching&&s.phase!=='repair'){s=call({op:'step',revision:1,budgetMs:18});steps++;}
console.log('after',steps,'ordinary steps: phase',s.phase,'state',s.state,'; letter counts built so far:',JSON.stringify(call.probe.lexCounts()));
// The next step begins the letter repair, which builds the counts. Terminate it 1 ms in.
const how=terminated({op:'step',revision:1,budgetMs:18},1);
console.log('step terminated:',how);
const after=call.probe.lexCounts();
console.log('letter counts after the terminated step (words of that length, words counted at the first and last position):');
for(const [L,v] of Object.entries(after))console.log('  length',L,JSON.stringify(v),v.countedFirstLetter===v.words&&v.countedLastLetter===v.words?'complete':'PARTIAL');
// What the app does next: a new start for the newest edit (same vocabulary settings), run to the end.
s=call({op:'start',solver:2,revision:2,seed:1,...layout('open-daily-15-017'),...settings});
while(s.searching)s=call({op:'step',revision:2,budgetMs:18});
console.log('next request ran to',s.state,s.policyState,s.policyReason,'missing',JSON.stringify(s.policy&&s.policy.pangram.missing),'stats',JSON.stringify(s.policyStats));
const later=call.probe.lexCounts();
console.log('letter counts after that whole request:');
for(const [L,v] of Object.entries(later))console.log('  length',L,JSON.stringify(v),v.countedFirstLetter===v.words&&v.countedLastLetter===v.words?'complete':'PARTIAL (never rebuilt)');
