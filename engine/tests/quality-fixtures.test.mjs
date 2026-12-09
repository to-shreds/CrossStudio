// The Puzzle Quality host tests (tests/PolicyReportTest.java and tests/QualityOverviewTest.java)
// read fixtures/quality-1.1/reviews.json as real engine output. This test regenerates every case
// with the bundled engine and compares it with the file, so the Java readers are never tested
// against a report the engine no longer produces. When the engine's report changes on purpose (a
// classifier change, for example), run `node engine/build.mjs && node engine/tools/quality-fixtures.mjs`
// and rerun the Java suites; they assert shapes and the cases the plan fixes, not what the
// classifier answered for a catalog fill, so they hold after a regeneration.
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {generate,serialize,FIXTURE} from '../tools/quality-fixtures.mjs';

const HOW='Run `node engine/tools/quality-fixtures.mjs` to regenerate '+FIXTURE+', then `python3 tests/run_java.py`.';

test('the Puzzle Quality fixtures are the current engine output',()=>{
  const stored=JSON.parse(fs.readFileSync(new URL('../../'+FIXTURE,import.meta.url),'utf8'));
  const fresh=JSON.parse(serialize(generate()));
  assert.deepEqual(fresh.cases.map(c=>c.id),stored.cases.map(c=>c.id),'The list of cases changed. '+HOW);
  for(const c of fresh.cases)assert.deepEqual(c,stored.cases.find(s=>s.id===c.id),'Case '+c.id+' differs from the stored engine output. '+HOW);
});

test('the stored reports keep the 1.1 contract the Java readers rely on',()=>{
  const stored=JSON.parse(fs.readFileSync(new URL('../../'+FIXTURE,import.meta.url),'utf8'));
  let reports=0,lists=0;
  for(const c of stored.cases){
    // A quality review: families, never pairs, and no inferred intent.
    const d=c.result.policy&&c.result.policy.duplication;
    if(d){
      reports++;
      assert.equal('intentional' in d,false,c.id);
      assert.equal(d.strictConflicts,d.strict.length,c.id);
      assert.equal(d.advisories,d.advisory.length,c.id);
      assert.equal(d.lockedConflicts,d.lockedRepeats.length,c.id);
      for(const [kind,list] of [['strict',d.strict],['advisory',d.advisory],['allowed',d.allowed]])for(const f of list){
        assert.equal(f.kind,kind,c.id+' '+f.key);
        assert.ok(f.keys.includes(f.key),c.id+' '+f.key+' is one of its keys');
        assert.ok(f.answers.length>=2,c.id+' '+f.key);
        assert.equal(new Set(f.answers.map(a=>a.number+':'+a.direction)).size,f.answers.length,c.id+' '+f.key+' lists each answer once');
        for(const a of f.answers.concat(f.also)){
          assert.ok(Number.isInteger(a.number)&&a.number>0&&(a.direction===0||a.direction===1)&&typeof a.word==='string'&&typeof a.locked==='boolean'&&Array.isArray(a.cells),c.id+' '+f.key+' member shape');
        }
      }
      for(const g of d.lockedRepeats){
        assert.ok(g.answers.length>=2&&g.answers.every(a=>a.locked),c.id+' locked group '+g.key);
        assert.ok(d.strict.some(f=>g.answers.every(a=>f.answers.some(b=>b.number===a.number&&b.direction===a.direction))),c.id+' locked group '+g.key+' lies inside a clear family');
      }
      assert.equal(c.result.policy.pangram.counts.length,26,c.id);
    }
    // A repeated-word check of a list of answers (a partly filled grid).
    if(c.result.families){
      lists++;
      assert.equal(c.result.keys.length,c.request.words.length,c.id);
      for(const f of c.result.families){
        assert.ok(['strict','advisory','allowed'].includes(f.kind),c.id+' '+f.key);
        assert.equal(f.indexes.length,f.answers.length,c.id+' '+f.key);
        assert.ok(f.indexes.length>=2&&new Set(f.indexes).size===f.indexes.length,c.id+' '+f.key+' lists each answer once');
        f.indexes.forEach((at,k)=>assert.equal(c.request.words[at],f.answers[k],c.id+' '+f.key+' index '+at));
        assert.equal(f.alsoIndexes.length,f.also.length,c.id+' '+f.key);
      }
    }
  }
  assert.ok(reports>=20&&lists>=6,'The fixture holds reviews and partial checks');
});
