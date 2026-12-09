// Reproduction: with the repeat rule on, a complete run drops a candidate because repeats() still
// sees the words and family keys left by the candidate tried just before it in the same slot
// (engine/src/fill2.js: nextCandidate() is called before undo(frame.mark) in step()). The runner
// then reports that every fill repeats a word (policyProof repeat_unavoidable, diagnostic
// requirements_impossible), switches the repeat rule off for the rest of the run, and ends on a
// fill with a clear repeat, although a fill with no repeat exists.
//
// Grid 6 x 3, all open, no locks. Exactly two fills exist (brute force below):
//   TOPBOX / MMMMMM / CARBOX   TOP BOX and CAR BOX share BOX: a clear repeat
//   TOPHAT / MMMMMM / CARPET   no repeat (the engine's own policyReport agrees, printed below)
import {loadEngine,runToEnd,brute,show} from './lib.mjs';
const W=6,H=3,cells=Array(18).fill(' ');
const list=['TOPBOX;100','TOPHAT;50','CARBOX;100','CARPET;50','MMMMMM;100',
  'TMC','OMA','PMR',            // columns 1-3 of both fills
  'BMB','OMO','XMX',            // columns 4-6 of the first fill
  'HMP','AME','TMT'             // columns 4-6 of the second
].map(w=>w.includes(';')?w:w+';100');
const words=new Set(list.map(l=>l.split(';')[0]));
const quality={qualityTokens:'TOP;55\nBOX;50\nHAT;50\nCAR;50\nPET;50',phraseLemmas:'TOP BOX\nTOP HAT\nCAR BOX\nCAR PET',scoreCorrections:''};
const fills=[];brute(W,H,cells,words,{onFill:s=>{fills.push(s);return false;}});
console.log('brute force: '+fills.length+' fills: '+fills.map(f=>show(f,W)).join('  |  '));
for(const pangram of ['prefer','off']){
  const policy={pangram,duplication:'require',intensity:'balanced',budgetMs:20000};
  for(const seed of [1,2,3,4]){
    const call=loadEngine(list.join('\n'),quality,{rate:1/8});
    call({op:'start',solver:2,revision:1,width:W,height:H,cells,seed,policy});
    const s=runToEnd(call,1);
    console.log(JSON.stringify({pangram,seed,state:s.state,shown:s.solution&&show(s.solution,W),qualifies:s.policy.qualifies,policyState:s.policyState,policyReason:s.policyReason,
      policyDiagnostics:s.policyDiagnostics.filter(d=>d.type!=='pangram_impossible').map(d=>d.type+(d.cause?'/'+d.cause:'')+': '+d.message)}));
    if(seed===1&&pangram==='prefer')for(const f of fills){const r=call({op:'policyReport',policy,solution:f});console.log('  policyReport of '+show(f,W)+': valid='+r.validation.valid+' qualifies='+r.policy.qualifies+' strictConflicts='+r.policy.duplication.strictConflicts);}
  }
}
