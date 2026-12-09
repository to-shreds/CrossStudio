// Independence of validation, synthetic fixtures. Hand-built wrong fills go to the validate op.
import {engine,run,show} from './lib.mjs';
const rowsToWords=rows=>{const cols=[];for(let c=0;c<6;c++)cols.push(rows.map(r=>r[c]).join(''));return rows.concat(cols);};
const fillA=['TEASET','ARTSET','QWERTY'],fillB=['MOPHEX','LUBING','ZACKED'],fillC=['TEASET','BOXTOP','NUMBER'];
const dictionary=(...fills)=>Array.from(new Set(fills.flatMap(rowsToWords))).map(w=>w+';50').join('\n');
const synth={qualityTokens:'TEA;50\nSET;56\nART;53\nBOX;50\nTOP;55',phraseLemmas:'TEA SET\nART SET\nBOX TOP',scoreCorrections:''};
const open36=()=>Array(18).fill(' ');
const v=(call,solution,extra={})=>{const r=call({op:'validate',solution,...extra});return {ok:r.ok,revision:r.revision,valid:r.valid,failures:r.failures,stale:r.stale,error:r.error,manualExceptions:r.manualExceptions,requiredExceptions:r.requiredExceptions};};
const off={pangram:'off',duplication:'off',intensity:'quick',budgetMs:3000};

console.log('--- A. locked row TEASET; wrong fills');
{const call=engine({text:dictionary(fillA,fillB,fillC),...synth});
 const cells=open36();'TEASET'.split('').forEach((ch,i)=>cells[i]=ch);
 call({op:'start',solver:2,revision:1,width:6,height:3,cells,seed:1,policy:off});
 const s=run(call,1);show('engine fill',s.solution.join(''));
 const A=fillA.join('').split(''),B=fillB.join('').split(''),C=fillC.join('').split('');
 show('fill A (valid)',v(call,A));
 show('fill C (valid)',v(call,C));
 show('fill B (locked row changed)',v(call,B));
 show('fill A lower case',v(call,A.map(c=>c.toLowerCase())));
 const x=A.slice();x[17]='Z';show('fill A with one letter wrong',v(call,x));
 const y=A.slice();y[17]='.';show('fill A with a block added',v(call,y));
 const z=A.slice();z[17]=' ';show('fill A with a blank',v(call,z));
 const r=A.slice();r[17]='YY';show('fill A with a rebus in an open square',v(call,r));
 const l=A.slice();l[0]='TT';show('fill A with a rebus over a locked square',v(call,l));
 show('solution as a string',v(call,A.join('')));
 show('solution with a hole (null)',v(call,A.map((c,i)=>i===9?null:c)));
 show('solution too long',v(call,A.concat(['A'])));
 show('validate with stale revision 99',v(call,A,{revision:99}));
}
console.log('--- B. required words and pins');
{const call=engine({text:dictionary(fillA,fillB,fillC),...synth});
 call({op:'start',solver:2,revision:1,width:6,height:3,cells:open36(),seed:1,required:[{word:'BOXTOP',direction:0}],policy:off});
 const s=run(call,1);show('engine fill',[s.state,s.solution&&s.solution.join('')]);
 show('fill C has BOXTOP across',v(call,fillC.join('').split('')));
 show('fill A lacks BOXTOP',v(call,fillA.join('').split('')));
}
{// transposable fixture: a 3x3 where the required word can be either a row or a column
 const sq=['ABC','DEF','GHI'],tr=['ADG','BEH','CFI'];
 const call=engine({text:sq.concat(tr).map(w=>w+';50').join('\n')});
 call({op:'start',solver:2,revision:1,width:3,height:3,cells:Array(9).fill(' '),seed:1,required:[{word:'ABC',direction:1}],policy:off});
 const s=run(call,1);show('engine fill with ABC pinned Down',[s.state,s.solution&&s.solution.join('')]);
 show('hand-built fill with ABC Across only',v(call,'ABCDEFGHI'.split('')));
 show('hand-built fill with ABC Down',v(call,'ADGBEHCFI'.split('')));
 // pin to a slot index: slot 0 is 1-Across
 call({op:'start',solver:2,revision:2,width:3,height:3,cells:Array(9).fill(' '),seed:1,required:[{word:'GHI',slots:[0]}],policy:off});
 const t=run(call,2);show('engine fill with GHI pinned to slot 0 (1-Across)',[t.state,t.solution&&t.solution.join(''),JSON.stringify(t.diagnostics)]);
 show('hand-built fill with GHI in the bottom row',v(call,'ABCDEFGHI'.split('')));
}
console.log('--- C. duplicates and symmetric grids');
{const call=engine({text:['ABC','BDE','CEF','XYZ'].map(w=>w+';50').join('\n')});
 const s0=call({op:'start',solver:2,revision:1,width:3,height:3,cells:Array(9).fill(' '),seed:1,policy:off});
 const s=run(call,1);show('engine on a dictionary whose only lettering repeats every answer',[s.state,s.solution,JSON.stringify(s.diagnostics)]);
 show('hand-built symmetric fill',v(call,'ABCBDECEF'.split('')));
}
console.log('--- D. invalid grid, then validate');
{const call=engine({text:['ABC','DEF','GHI','ADG','BEH','CFI'].map(w=>w+';50').join('\n')});
 const cells=['A','B','.','D','E','F','G','H','I'];
 const s=call({op:'start',solver:2,revision:1,width:3,height:3,cells,seed:1,policy:off});
 show('start',[s.state,s.diagnostics.map(d=>d.type)]);
 show('validate the locked letters on the invalid grid',v(call,cells));
 const iso=['A','B','C','.','.','.','G','H','I'];
 const t=call({op:'start',solver:2,revision:2,width:3,height:3,cells:iso,seed:1,policy:off});
 show('start disconnected',[t.state,t.diagnostics.map(d=>d.type)]);
 show('validate on the disconnected grid',v(call,iso));
}
console.log('--- E. rebus');
{const call=engine({text:['QUBC','DEF','GHI','QUDG','BEH','CFI'].map(w=>w+';50').join('\n')});
 const cells=['QU',' ',' ',' ',' ',' ',' ',' ',' '];
 call({op:'start',solver:2,revision:1,width:3,height:3,cells,seed:1,policy:off});
 const s=run(call,1);show('engine fill',[s.state,s.solution]);
 show('right fill',v(call,['QU','B','C','D','E','F','G','H','I']));
 show('rebus lower case',v(call,['qu','B','C','D','E','F','G','H','I']));
 show('rebus token changed',v(call,['QV','B','C','D','E','F','G','H','I']));
 show('rebus shortened',v(call,['Q','B','C','D','E','F','G','H','I']));
 show('rebus moved',v(call,['Q','UB','C','D','E','F','G','H','I']));
}
console.log('--- F. bans, and a banned word that is locked or required');
{const call=engine({text:dictionary(fillA,fillB,fillC),...synth});
 call({op:'start',solver:2,revision:1,width:6,height:3,cells:open36(),seed:1,banned:['boxtop'],policy:off});
 const s=run(call,1);show('engine fill with BOXTOP banned',[s.state,s.solution.join('')]);
 show('hand-built fill C (holds banned BOXTOP)',v(call,fillC.join('').split('')));
 const cells=open36();'BOXTOP'.split('').forEach((ch,i)=>cells[6+i]=ch);
 call({op:'start',solver:2,revision:2,width:6,height:3,cells,seed:1,banned:['BOXTOP'],policy:off});
 const t=run(call,2);show('BOXTOP banned but locked',[t.state,t.solution&&t.solution.join(''),t.validation]);
 call({op:'start',solver:2,revision:3,width:6,height:3,cells:open36(),seed:1,banned:['BOXTOP'],required:['BOXTOP'],policy:off});
 const u=run(call,3);show('BOXTOP banned but required',[u.state,u.solution&&u.solution.join(''),u.validation]);
}
