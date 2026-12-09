// policyReport and qualityReview on solutions that are not clean upper-case token lists: nulls for
// blank squares, lower case, wrong length. Also the pangram count rule (each square once, every
// rebus letter counted) and an explicitly allowed exact duplicate.
import {engine,rawEngine,show} from './lib.mjs';
// A 3x3 open grid and a small dictionary: rows ABC DEF GHI, columns ADG BEH CFI.
const dict=['ABC','DEF','GHI','ADG','BEH','CFI','XYZ','ABX','GHQ','CFQ','JKLC','AJKL','DEF','QUIZ'].map(w=>w+';60').join('\n');
const call=rawEngine();
show('load',call({op:'loadDictionary',text:dict,minScore:0}).ok);
const cells=Array(9).fill(' ');
const pol={pangram:'require',duplication:'off',intensity:'quick',budgetMs:2000};
call({op:'start',solver:2,revision:1,width:3,height:3,cells,minScore:0,policy:pol});
const rep=(label,solution,extra={})=>{const r=call({op:'policyReport',revision:1,solution,policy:pol,...extra});
  show(label,r.ok===false?{error:r.error}:{valid:r.validation.valid,failures:r.validation.failures.slice(0,3),present:r.policy.pangram.counts.map((n,i)=>n?String.fromCharCode(65+i)+(n>1?n:''):'').join(''),missingCount:r.policy.pangram.missing.length});};
console.log('--- 1. policyReport: how the solution list is read');
rep('complete fill            ','ABCDEFGHI'.split(''));
rep('last row null (blank)    ',['A','B','C','D','E','F',null,null,null]);
rep('last row "" (blank)      ',['A','B','C','D','E','F','','','']);
rep('last row " " (blank)     ',['A','B','C','D','E','F',' ',' ',' ']);
rep('lower case               ','abcdefghi'.split(''));
rep('one square short         ','ABCDEFGH'.split(''));
rep('two squares too long     ','ABCDEFGHIQZ'.split(''));
rep('numbers in squares       ',[1,2,3,4,5,6,7,8,9]);
console.log('--- 2. pangram counting with a rebus square (locked token JKL in the corner)');
const rc=['JKL',' ',' ',' ',' ',' ',' ',' ',' '];
let s=call({op:'start',solver:2,revision:2,width:3,height:3,cells:rc,minScore:0,policy:pol});
show('start with rebus',{state:s.state,diagnostics:s.diagnostics.map(d=>d.type)});
const r=call({op:'policyReport',revision:2,solution:['JKL','B','C','D','E','F','G','H','I'],policy:{...pol,rareLetters:'JKQ',rareTarget:2}});
show('report',{counts:r.policy.pangram.counts.map((n,i)=>n?String.fromCharCode(65+i)+n:'').join(' '),rare:r.policy.pangram.rare,rareDeficits:r.policy.pangram.rareDeficits,valid:r.validation.valid,failures:r.validation.failures});
console.log('--- 3. an exact duplicate the constructor allowed (locked ABC across the top and down the left)');
const dup=['A','B','C','B',' ',' ','C',' ',' '];
s=call({op:'start',solver:2,revision:3,width:3,height:3,cells:dup,minScore:0,policy:{pangram:'off',duplication:'off',intensity:'quick',allowedRepeats:['ABC']}});
show('start (synthetic, repeat rule off, ABC allowed)',{state:s.state,error:s.error,diagnostics:(s.diagnostics||[]).map(d=>({type:d.type,message:d.message}))});
// The same with the real dictionary and the repeat rule required.
const real=engine();
s=real({op:'start',solver:2,revision:1,width:3,height:3,cells:['O','A','T','A',' ',' ','T',' ',' '],profile:'curated',policy:{pangram:'off',duplication:'require',intensity:'quick',allowedRepeats:['OAT']}});
show('start (real dictionary, OAT across and down, OAT allowed)',{state:s.state,error:s.error,diagnostics:(s.diagnostics||[]).map(d=>({type:d.type,message:d.message}))});
const v=real({op:'validate',revision:1,solution:['O','A','T','A','R','E','T','E','N']});
show('validate OAT/ARE/TEN (a fill of that grid)',{valid:v.valid,failures:v.failures});
