// The vocabulary profile is engine-global: an `eligibility` (or any other profile-building) call
// between requests changes what `validate`, `candidates`, `policyReport` and a running search use.
import {engine,run,show,catalog,cellsOf,banned,answers} from './lib.mjs';
const cat=catalog();const L=cat.find(c=>c.id==='open-15-4');const cells=cellsOf(L);
const call=engine();
const policy={pangram:'off',duplication:'off',intensity:'quick',budgetMs:6000};
console.log('--- 1. request under Curated; then eligibility under Clean; then validate');
call({op:'start',solver:2,revision:1,width:15,height:15,cells,banned,profile:'curated',advanced:true,seed:2,policy});
let s=run(call,1);
show('fill',{state:s.state,valid:s.validation.valid,profile:s.profile,eligibleEntries:s.eligibleEntries});
const kept=s.solution;
const blank=cells.indexOf(' ');
// As in engine/tests/curated.test.mjs: put the Clean-only answer ASTO over the first Across answer.
const junk=kept.slice();'ASTO'.split('').forEach((ch,k)=>{junk[blank+k]=ch;});
const before=call({op:'validate',revision:1,solution:junk});
show('validate junk fill before',{valid:before.valid,failures:before.failures.slice(0,4)});
show('candidates before (first 1-Across pattern, total)',call({op:'candidates',revision:1,cell:blank,direction:0,limit:5}).total);
const e=call({op:'eligibility',words:['ASTO','OBOE'],banned});   // the host asks about the Clean list
show('eligibility (Clean)',e);
const after=call({op:'validate',revision:1,solution:junk});
show('validate junk fill after',{valid:after.valid,failures:after.failures.filter(f=>f.includes('ASTO'))});
const snap=call({op:'snapshot'});
show('snapshot after',{profile:snap.profile,familiarOnly:snap.familiarOnly,eligibleEntries:snap.eligibleEntries,validation:snap.validation.valid});
show('candidates after (total)',call({op:'candidates',revision:1,cell:blank,direction:0,limit:5}).total);
const rep=call({op:'policyReport',revision:1,solution:junk,policy:{pangram:'off',duplication:'off'}});
show('policyReport validation after',{valid:rep.validation.valid,failures:rep.validation.failures.filter(f=>f.includes('ASTO'))});

console.log('--- 2. search running under Clean; eligibility under Familiar mid-search');
call({op:'start',solver:2,revision:2,width:15,height:15,cells,banned,advanced:true,seed:2,policy:{pangram:'require',duplication:'require',intensity:'quick',budgetMs:8000}});
s=call({op:'snapshot'});
show('started',{state:s.state,eligibleEntries:s.eligibleEntries});
call({op:'eligibility',words:['OBOE'],banned,familiarOnly:true});
s=run(call,2);
show('finished',{state:s.state,searching:s.searching,solution:!!s.solution,eligibleEntries:s.eligibleEntries,policyState:s.policyState,reason:s.policyReason,
  invalidResults:s.policyDiagnostics.filter(d=>d.type==='invalid_result').length,firstInvalid:s.policyDiagnostics.find(d=>d.type==='invalid_result'),elapsedMs:s.elapsedMs});

console.log('--- 3. search running under Familiar; eligibility under Clean mid-search; is the shown fill Familiar?');
call({op:'start',solver:2,revision:3,width:15,height:15,cells,banned,advanced:true,familiarOnly:true,seed:2,policy:{pangram:'prefer',duplication:'require',intensity:'quick',budgetMs:8000}});
call({op:'eligibility',words:['OBOE'],banned});
s=run(call,3);
show('finished',{state:s.state,solution:!!s.solution,familiarOnly:s.familiarOnly,eligibleEntries:s.eligibleEntries,valid:s.validation&&s.validation.valid});
if(s.solution){
  const w=answers(s.solution,15,15).map(a=>a.word);
  const fam=call({op:'eligibility',words:w,banned,advanced:true,familiarOnly:true}).words.filter(x=>!x.eligible).map(x=>x.word);
  show('answers outside Familiar in the fill reported valid under familiarOnly:true',fam);
}
