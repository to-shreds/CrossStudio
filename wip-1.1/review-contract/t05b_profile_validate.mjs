// A fill made of Clean-only words is rejected by `validate` for a Curated request, then accepted
// for the same request once any call has built another profile (here `eligibility`).
import {engine,run,show,catalog,cellsOf,banned,answers} from './lib.mjs';
const cat=catalog();const L=cat.find(c=>c.id==='open-15-4');const cells=cellsOf(L);
const call=engine();
const off={pangram:'off',duplication:'off',intensity:'quick',budgetMs:6000};
// 1. A real fill under Clean (source list, score 50+).
call({op:'start',solver:2,revision:1,width:15,height:15,cells,banned,advanced:true,seed:5,policy:off});
const clean=run(call,1);
const cleanWords=answers(clean.solution,15,15).map(a=>a.word);
const outside=call({op:'eligibility',words:cleanWords,banned,advanced:true,profile:'curated'}).words.filter(w=>!w.eligible).map(w=>w.word);
show('Clean fill: answers outside Curated',outside);
// 2. The same grid requested under Curated.
call({op:'start',solver:2,revision:2,width:15,height:15,cells,banned,advanced:true,profile:'curated',seed:5,policy:off});
const cur=run(call,2);
show('Curated request',{state:cur.state,profile:cur.profile,eligibleEntries:cur.eligibleEntries});
const v1=call({op:'validate',revision:2,solution:clean.solution});
show('validate(Clean fill) for the Curated request',{valid:v1.valid,failures:v1.failures});
// 3. The host asks an unrelated eligibility question about the Clean list (or just omits "profile").
call({op:'eligibility',words:['OBOE'],banned,advanced:true});
const v2=call({op:'validate',revision:2,solution:clean.solution});
show('validate(Clean fill) for the same request after eligibility under Clean',{valid:v2.valid,failures:v2.failures});
const snap=call({op:'snapshot'});
show('snapshot of the Curated request now',{revision:snap.revision,profile:snap.profile,eligibleEntries:snap.eligibleEntries});
// 4. Smaller slip: the same profile but "advanced" left out of the eligibility call.
call({op:'start',solver:2,revision:3,width:15,height:15,cells,banned,advanced:true,profile:'curated',seed:5,policy:{pangram:'require',duplication:'require',intensity:'balanced',budgetMs:5000}});
let s=call({op:'snapshot'});
for(let i=0;i<3000&&!s.solution;i++)s=call({op:'step',revision:3,budgetMs:18});
show('running',{state:s.state,eligibleEntries:s.eligibleEntries,validationKeys:Object.keys(s.validation||{}),objective:s.policy.objective,valueKind:s.policy.valueKind});
const t=Date.now();
call({op:'eligibility',words:['OBOE'],banned,profile:'curated'});
show('eligibility call without "advanced" took ms',Date.now()-t);
const again=call({op:'policyReport',revision:3,policy:{pangram:'require',duplication:'require'}});
show('same fill re-reported',{objective:again.policy.objective,valueKind:again.policy.valueKind,validationKeys:Object.keys(again.validation)});
s=run(call,3);
show('finished',{state:s.state,eligibleEntries:s.eligibleEntries,advanced:s.advanced,validationKeys:Object.keys(s.validation||{}),valueKind:s.policy.valueKind,invalid:s.policyDiagnostics.filter(d=>d.type==='invalid_result').length});
