// (a) A required-word pin the engine itself ignores; (b) the diagnostics shapes in full.
import {engine,run,show} from './lib.mjs';
const off={pangram:'off',duplication:'off',intensity:'quick',budgetMs:3000};
const sq=['ABC','DEF','GHI'],tr=['ADG','BEH','CFI'];
console.log('--- a. ABC is required Down only; two locked letters force ABC Across');
{const call=engine({text:sq.concat(tr).map(w=>w+';50').join('\n')});
 const cells=['A','B',' ',' ',' ',' ',' ',' ',' '];
 call({op:'start',solver:2,revision:1,width:3,height:3,cells,seed:1,required:[{word:'ABC',direction:1}],policy:off});
 const s=run(call,1);
 show('result',{state:s.state,solution:s.solution&&s.solution.join(''),valid:s.validation&&s.validation.valid,requiredWords:s.validation&&s.validation.requiredWords,diagnostics:s.diagnostics});
 // the same pin with nothing locked is honoured (ABC goes Down)
 call({op:'start',solver:2,revision:2,width:3,height:3,cells:Array(9).fill(' '),seed:1,required:[{word:'ABC',direction:1}],policy:off});
 const t=run(call,2);show('nothing locked',{state:t.state,solution:t.solution&&t.solution.join('')});
 // pinned to a slot by index while another slot is forced to hold it
 call({op:'start',solver:2,revision:3,width:3,height:3,cells,seed:1,required:[{word:'ABC',slots:[4]}],policy:off});
 const u=run(call,3);show('pinned to slot index 4, forced into slot 0',{state:u.state,solution:u.solution&&u.solution.join(''),valid:u.validation&&u.validation.valid,diagnostics:u.diagnostics});
}
console.log('--- b. diagnostics shapes');
{const call=engine({text:sq.concat(tr).map(w=>w+';50').join('\n')});
 const st=(label,args)=>{const first=call({op:'start',solver:2,revision:9,width:3,height:3,cells:Array(9).fill(' '),seed:1,policy:off,...args});const s=first.searching?run(call,9):first;show(label,{state:s.state,searching:s.searching,diagnostics:s.diagnostics,policyState:s.policyState,policyDiagnostics:s.policyDiagnostics});};
 st('no_candidates',{cells:['Z',' ',' ',' ',' ',' ',' ',' ',' ']});
 st('duplicate_fixed',{cells:['A','B','C','B',' ',' ','C',' ',' ']});
 st('required_no_slot',{required:['ABCD']});
 st('required unplaceable (two for one slot set)',{required:['ABC','ADG','DEF','BEH','GHI','CFI','XYZ']});
 st('required that fits no slot once letters are locked',{cells:['A','B','C',' ',' ',' ',' ',' ',' '],required:['XYZ']});
 st('locked letters with no completion',{cells:['A',' ',' ',' ','F',' ',' ',' ',' ']});
 st('all locked, not words',{cells:'QQQQQQQQQ'.split('')});
 st('all locked, valid',{cells:'ABCDEFGHI'.split('')});
}
