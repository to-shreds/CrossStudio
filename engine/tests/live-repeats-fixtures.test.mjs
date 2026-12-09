// tests/LiveRepeatsTest.java reads fixtures/live-repeats/families.json as real engine output: the
// answers of the wordFamilies operation to the questions the live repeat check asks while a grid
// is edited. This test asks the bundled engine every stored question again and compares, so the
// Java test is never run against an answer the engine no longer gives. When the classifier changes
// on purpose, run `node engine/build.mjs && python3 tests/run_java.py` (to compile), then
// `node engine/tools/live-repeats-fixtures.mjs`, and rerun the Java suites.
import test from 'node:test';
import assert from 'node:assert/strict';
import {appEngine,stored,idOf,FIXTURE} from '../tools/live-repeats-fixtures.mjs';

const HOW='Run `node engine/tools/live-repeats-fixtures.mjs` to store the answers again in '+FIXTURE+', then `python3 tests/run_java.py`.';

test('the live repeat check fixtures are the current engine output',()=>{
  const doc=stored(),engine=appEngine();
  assert.ok(doc.answers.length>0,'No stored answers. '+HOW);
  assert.equal(new Set(doc.answers.map(a=>idOf(a.request))).size,doc.answers.length,'Each question is stored once. '+HOW);
  for(const a of doc.answers){
    assert.equal(a.request.op,'wordFamilies');
    assert.deepEqual(engine(a.request),a.result,'A stored answer differs from the engine output. '+HOW);
    // The contract the Java reader relies on: one key entry per answer, families by position.
    assert.equal(a.result.keys.length,a.request.words.length);
    a.result.keys.forEach((k,i)=>assert.equal(k===null?null:k.word,a.request.words[i]));
    for(const f of a.result.families){
      assert.ok(['strict','advisory','allowed'].includes(f.kind),f.key);
      assert.ok(f.indexes.length>=2&&new Set(f.indexes).size===f.indexes.length,f.key+' lists each answer once');
      f.indexes.forEach((at,k)=>assert.equal(a.request.words[at],f.answers[k],f.key+' index '+at));
      assert.equal(f.alsoIndexes.length,f.also.length,f.key);
    }
  }
});
