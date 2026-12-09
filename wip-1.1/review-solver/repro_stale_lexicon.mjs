// Reproduction: the Fill2 lexicon is cached per profile key (engine/src/fillrun.js
// lexiconForProfile) and the key holds only the settings (minimum score, exclusions, profile), not
// the dictionary. loadDictionary() resets profileKey and rebuilds `eligible`, but the rebuilt key is
// the same string, so solver 2 goes on searching with the words of the dictionary loaded before.
import {loadEngine,runToEnd,brute,checkFill,show} from './lib.mjs';
const colsOf=r=>[0,1,2,3,4,5].map(c=>r.map(x=>x[c]).join(''));
const dict=rows=>rows.concat(colsOf(rows)).map(w=>w+';50').join('\n');
const A=['TEASET','ARTSET','QWERTY'],B=['MOPHEX','LUBING','ZACKED'];
const W=6,H=3,open=Array(18).fill(' ');
const policy={pangram:'off',duplication:'off',intensity:'quick',budgetMs:3000};
const start=(call,cells,revision)=>{call({op:'start',solver:2,revision,width:W,height:H,cells,seed:1,policy});return runToEnd(call,revision);};
const wordsB=new Set(B.concat(colsOf(B)));
const lockedM=open.slice();lockedM[0]='M';

// Control: dictionary B alone.
{
  const call=loadEngine(dict(B),{},{rate:1/8});
  const s1=start(call,open,1),s2=start(call,lockedM,2);
  console.log('B alone:        open grid -> '+s1.state+' '+(s1.solution?show(s1.solution,W):'')+'; M locked in square 1 -> '+s2.state+' '+(s2.solution?show(s2.solution,W):''));
}
// Same engine instance: dictionary A, one solver 2 request, then dictionary B.
{
  const call=loadEngine(dict(A),{},{rate:1/8});
  const a=start(call,open,1);
  console.log('A loaded:       open grid -> '+a.state+' '+show(a.solution,W));
  const loaded=call({op:'loadDictionary',text:dict(B)});
  console.log('B loaded into the same engine: ok='+loaded.ok+' entries='+loaded.entries+' eligible='+loaded.eligibleEntries);
  const s1=start(call,open,2);
  console.log('B after A:      open grid -> '+s1.state+' solution='+(s1.solution?show(s1.solution,W):null)+' policyDiagnostics='+JSON.stringify(s1.policyDiagnostics.slice(0,1)));
  const s2=start(call,lockedM,3);
  console.log('B after A:      M locked in square 1 -> '+s2.state+' solution='+(s2.solution?show(s2.solution,W):null)+' diagnostics='+JSON.stringify(s2.diagnostics.map(d=>d.type+': '+d.message)));
  console.log('brute force with dictionary B: open grid '+brute(W,H,open,wordsB,{}).count+' fill(s), M locked '+brute(W,H,lockedM,wordsB,{}).count+' fill(s)');
  // The 1.0 path in the same engine uses the new dictionary.
  call({op:'start',revision:4,width:W,height:H,cells:open,seed:1});
  const old=runToEnd(call,4);
  console.log('solver 1, same engine, B loaded: '+old.state+' '+(old.solution?show(old.solution,W):''));
}
