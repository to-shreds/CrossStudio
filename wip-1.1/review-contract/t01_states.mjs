// State machine probes on the synthetic 3x6 fixture used by the engine's own tests.
import {engine,run,show} from './lib.mjs';
const rowsToWords=rows=>{const cols=[];for(let c=0;c<6;c++)cols.push(rows.map(r=>r[c]).join(''));return rows.concat(cols);};
const fillA=['TEASET','ARTSET','QWERTY'],fillB=['MOPHEX','LUBING','ZACKED'],fillC=['TEASET','BOXTOP','NUMBER'];
const dictionary=(...fills)=>Array.from(new Set(fills.flatMap(rowsToWords))).map(w=>w+';50').join('\n');
const synth={qualityTokens:'TEA;50\nSET;56\nART;53\nBOX;50\nTOP;55',phraseLemmas:'TEA SET\nART SET\nBOX TOP',scoreCorrections:''};
const open36=()=>Array(18).fill(' ');
const mk=(...fills)=>engine({text:dictionary(...fills),...synth});
const brief=s=>({ok:s.ok,state:s.state,searching:s.searching,revision:s.revision,serial:s.resultSerial,sol:s.solution?s.solution.join(''):s.solution,stale:s.stale,error:s.error,policyState:s.policyState,reason:s.policyReason,diag:(s.diagnostics||[]).map(d=>d.type),pdiag:(s.policyDiagnostics||[]).map(d=>d.type)});

console.log('--- 1. snapshot/step/cancel/validate before any start');
{const call=mk(fillA,fillB);
 for(const op of ['snapshot','step','cancel','validate','candidates','alternatives','policyReport'])show(op,call({op,revision:1,solution:[],cell:0}));}

console.log('--- 2. cancel after a terminal state rewrites it');
{const call=mk(fillA,fillB);
 call({op:'start',solver:2,revision:1,width:6,height:3,cells:open36(),seed:1});
 const done=run(call,1);show('finished',brief(done));
 show('cancel after complete',brief(call({op:'cancel',revision:1})));
 show('snapshot',brief(call({op:'snapshot'})));
 // impossible -> cancelled
 const none=mk(fillB);
 const cells=open36();cells[0]='Q';
 show('start impossible',brief(none({op:'start',solver:2,revision:2,width:6,height:3,cells,seed:1})));
 show('cancel after impossible',brief(none({op:'cancel',revision:2})));
 // invalid_grid -> cancelled
 const bad=open36();bad[1]='.';
 show('start invalid',brief(none({op:'start',solver:2,revision:3,width:6,height:3,cells:bad,seed:1})));
 show('cancel after invalid_grid',brief(none({op:'cancel'})));
}

console.log('--- 3. a start that throws while a search is running');
{const call=mk(fillA,fillB,fillC);
 show('start r1',brief(call({op:'start',solver:2,revision:1,width:6,height:3,cells:open36(),seed:1,policy:{pangram:'off',duplication:'require',intensity:'best',budgetMs:60000}})));
 show('step r1',brief(call({op:'step',revision:1,budgetMs:1})));
 show('bad start (revision -1)',call({op:'start',solver:2,revision:-1,width:6,height:3,cells:open36()}));
 show('snapshot after',brief(call({op:'snapshot'})));
 show('step r1 after',brief(call({op:'step',revision:1,budgetMs:20})));
 show('step again',brief(call({op:'step',revision:1,budgetMs:20})));
}
{const call=mk(fillA,fillB,fillC);
 call({op:'start',solver:2,revision:1,width:6,height:3,cells:open36(),seed:1,policy:{pangram:'off',duplication:'require',intensity:'best',budgetMs:60000}});
 show('bad start (policy is a string)',call({op:'start',solver:2,revision:2,width:6,height:3,cells:open36(),policy:'quick'}));
 show('snapshot after',brief(call({op:'snapshot'})));
 show('step r1',brief(call({op:'step',revision:1})));
 show('step r2',brief(call({op:'step',revision:2})));
 show('bad start (banned is a string)',call({op:'start',solver:2,revision:3,width:6,height:3,cells:open36(),banned:'ESNE'}));
 show('snapshot after',brief(call({op:'snapshot'})));
 show('bad start (cells wrong length)',call({op:'start',solver:2,revision:4,width:6,height:3,cells:open36().slice(1)}));
 show('snapshot after',brief(call({op:'snapshot'})));
}

console.log('--- 4. stale and odd revisions');
{const call=mk(fillA,fillB);
 call({op:'start',solver:2,revision:7,width:6,height:3,cells:open36(),seed:1,policy:{pangram:'off',duplication:'off',intensity:'best',budgetMs:60000}});
 for(const rev of [6,8,'7','7.0',7.5,null,undefined,'x',true])show('step revision '+JSON.stringify(rev),brief(call({op:'step',revision:rev,budgetMs:1})));
 for(const rev of [0,'0',1.5,'abc',null,2**53,-0])show('start revision '+JSON.stringify(rev),brief(call({op:'start',solver:2,revision:rev,width:6,height:3,cells:open36()})));
 show('start without revision',brief(call({op:'start',solver:2,width:6,height:3,cells:open36()})));
}

console.log('--- 5. step budget clamp');
{const call=mk(fillA,fillB);
 call({op:'start',solver:2,revision:1,width:6,height:3,cells:open36(),seed:1,policy:{pangram:'off',duplication:'off',intensity:'best',budgetMs:60000}});
 for(const b of [0,-5,1e9,'abc',null,0.2]){const t=Date.now();const s=call({op:'step',revision:1,budgetMs:b});show('budget '+JSON.stringify(b),{ms:Date.now()-t,state:s.state,searching:s.searching});}
}
