// Partial grids: policyReport on an incomplete solution, and wordFamilies with odd entries.
import {engine,run,show,catalog,cellsOf,banned,answers} from './lib.mjs';
const cat=catalog();const L=cat.find(c=>c.id==='open-15-4');const cells=cellsOf(L);
const call=engine();
const pol={pangram:'require',duplication:'require',intensity:'quick',budgetMs:6000};
call({op:'start',solver:2,revision:1,width:15,height:15,cells,banned,profile:'curated',advanced:true,seed:1,policy:pol});
const s=run(call,1);
show('fill',{state:s.state,strict:s.policy.duplication.strictConflicts,advisories:s.policy.duplication.advisories});
const fam=r=>({qualifies:r.policy.qualifies,strictConflicts:r.policy.duplication.strictConflicts,advisories:r.policy.duplication.advisories,
  strict:r.policy.duplication.strict.slice(0,4).map(f=>({key:JSON.stringify(f.key),reason:f.reason,n:f.answers.length,sample:f.answers.slice(0,3).map(a=>a.number+(a.direction?'D':'A')+':'+JSON.stringify(a.word))})),
  missing:r.policy.pangram.missing.join('')});
console.log('--- 1. policyReport with every open square blank (an empty grid)');
show('empty',fam(call({op:'policyReport',revision:1,solution:cells,policy:pol})));
console.log('--- 2. policyReport with the fill but the last two rows blank');
const partial=s.solution.map((t,i)=>i>=13*15&&t!=='.'?' ':t);
show('partial',fam(call({op:'policyReport',revision:1,solution:partial,policy:pol})));
console.log('--- 3. the same answers through wordFamilies with incomplete answers as null (the documented way)');
const list=answers(partial,15,15).map(a=>a.word.includes(' ')?null:a.word);
const wf=call({op:'wordFamilies',words:list});
show('wordFamilies strict',wf.families.filter(f=>f.kind==='strict').length);
console.log('--- 4. wordFamilies odd entries');
const tryIt=(label,words,extra={})=>{const r=call({op:'wordFamilies',words,...extra});show(label,r.ok===false?r.error:{keys:r.keys.map(k=>k&&k.word),families:r.families.map(f=>f.kind+':'+f.key+':'+f.answers.join('/'))});};
tryIt('lower case',['jet','Jets']);
tryIt('with blanks and punctuation',['JET','JE S','JET S',"JET'S",'JETS']);
tryIt('short entries',['AB','JET']);
tryIt('empty string and undefined',['',undefined,'JET','JETS']);
tryIt('numbers',[123,'JET']);
tryIt('not a list','JET');
tryIt('allowedRepeats as a string',['JET','JETS'],{allowedRepeats:'JET'});
tryIt('allowedRepeats lower case with spaces',['LEGOSET','ARTSET'],{allowedRepeats:['art set']});
tryIt('rebus-length answer (30 letters)',['A'.repeat(30),'JET']);
