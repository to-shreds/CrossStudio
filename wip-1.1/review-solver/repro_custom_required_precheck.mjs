// Reproduction: a required word outside the word list is admitted for the request (the engine's own
// test "may come from outside the wordlist" relies on it), but start() rejects the grid before the
// runner is built when a partly locked answer matches no word of the list, without counting the
// required custom word (engine/src/adapter.js start(): the WordDB.numMatches pre-check runs before
// startFill2 reads `required`).
// Same fixture as the engine's test: rows MOPHEX / LUBING / ZACKED, ZACKED removed from the list.
import {loadEngine,runToEnd,brute,checkFill,show} from './lib.mjs';
const rows=['MOPHEX','LUBING','ZACKED'];
const colsOf=r=>[0,1,2,3,4,5].map(c=>r.map(x=>x[c]).join(''));
const all=rows.concat(colsOf(rows));
const withoutZacked=all.filter(w=>w!=='ZACKED');
const words=new Set(withoutZacked),text=withoutZacked.map(w=>w+';50').join('\n');
const W=6,H=3;
const run=(cells,label)=>{
  const call=loadEngine(text,{},{rate:1/8});
  const first=call({op:'start',solver:2,revision:1,width:W,height:H,cells,seed:1,required:[{word:'ZACKED'}],policy:{pangram:'off',duplication:'off',intensity:'quick',budgetMs:5000}});
  const s=runToEnd(call,1);
  const truth=brute(W,H,cells,words,{custom:new Set(['ZACKED']),required:['ZACKED']});
  let example=null;brute(W,H,cells,words,{custom:new Set(['ZACKED']),required:['ZACKED'],onFill:x=>{example=x;return true;}});
  console.log(label+': start() state='+first.state+' searching='+first.searching+'; final state='+s.state+' solution='+(s.solution?show(s.solution,W):null)+
    ' diagnostics='+JSON.stringify(s.diagnostics.map(d=>d.type+': '+d.message))+'; brute force fills with ZACKED as an answer: '+truth.count+(example?' ('+show(example,W)+')':''));
};
run(Array(18).fill(' '),'no locks');
const locked=Array(18).fill(' ');locked[12]='Z';
run(locked,'Z locked in the first square of row 3');
const locked2=Array(18).fill(' ');locked2[17]='D';
run(locked2,'D locked in the last square of row 3');
