// The benchmark evaluator's independent check of an "impossible" report (engine/tools/bench-evaluate.mjs,
// checkImpossible), on 3 x 3 grids small enough that every fill is known by hand. The word lists are
// synthetic; the real engine bundle serves only as the evaluator's dictionary, as in a release run.
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {createEvaluator} from '../tools/bench-evaluate.mjs';

const source=fs.readFileSync(new URL('../dist/crossword-engine.js',import.meta.url),'utf8');
const evaluatorOf=words=>{
  const files={'wordlist.txt':words.map(w=>w+';50').join('\n'),'quality-tokens.txt':'QUIZ;40\nSHOW;50','phrase-lemmas.txt':'QUIZ SHOW',
    'score-corrections.txt':'','familiar-tokens.txt':words.map(w=>w+';W').join('\n')+'\nQUIZSHOW;C','familiar-exceptions.txt':'','curated-rules.txt':'[remove]\nQQQ\n[restore]\nQUIZ'};
  return createEvaluator({source,data:name=>files[name],banned:[]});
};

test('a locked answer outside the vocabulary does not turn a false "impossible" into a confirmed one',()=>{
  // 1-Across is locked as XYZ, which is not a word of the list. The 1.0 engine accepts a wholly
  // locked answer as it stands, and so does the evaluator's judgment of a fill; the grid has
  // exactly one fill (XYZ / ABC / DEF, downs XAD YBE ZCF). An engine that calls it impossible is wrong.
  const ev=evaluatorOf(['ABC','DEF','XAD','YBE','ZCF']);
  const c={id:'xyz',size:3,width:3,height:3,rows:['XYZ','...','...']};
  const fill={solution:[['X','Y','Z'],['A','B','C'],['D','E','F']]};
  assert.equal(ev.judge(fill,c,'clean',true).valid,true,'the fill is valid by the evaluator\'s own judgment');
  const check=ev.checkImpossible({state:'impossible',impossibleBecause:[]},c,'clean',true,5000);
  assert.equal(check.status,'refuted',JSON.stringify(check));
});

test('a lettering that repeats an answer does not refute an "impossible" report',()=>{
  // The only lettering of the open grid from ABC, BDE and CEF is the word square ABC / BDE / CEF,
  // whose downs repeat the acrosses. No answer may appear twice, so the grid has no fill and an
  // engine that says so is right.
  const ev=evaluatorOf(['ABC','BDE','CEF']);
  const c={id:'square',size:3,width:3,height:3,rows:['...','...','...']};
  assert.equal(ev.judge({solution:[['A','B','C'],['B','D','E'],['C','E','F']]},c,'clean',true).valid,false,'the word square repeats answers');
  const check=ev.checkImpossible({state:'impossible',impossibleBecause:[]},c,'clean',true,5000);
  assert.equal(check.status,'confirmed',JSON.stringify(check));
});

test('a true "impossible" is still confirmed and a false one still refuted on an open grid',()=>{
  const ev=evaluatorOf(['ABC','DEF','GHI','ADG','BEH','CFI']);
  const c={id:'open',size:3,width:3,height:3,rows:['...','...','...']};
  assert.equal(ev.checkImpossible({state:'impossible',impossibleBecause:[]},c,'clean',true,5000).status,'refuted');
  const locked={id:'locked',size:3,width:3,height:3,rows:['Q..','...','...']};
  assert.equal(ev.checkImpossible({state:'impossible',impossibleBecause:[]},locked,'clean',true,5000).status,'confirmed');
});
