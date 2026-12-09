// The Puzzle Quality host tests (tests/PolicyReportTest.java, tests/QualityOverviewTest.java and
// tests/PolicyTextTest.java) read fixtures/quality-1.1/reviews.json as real engine output. This
// test regenerates every case with the bundled engine and compares it with the file, so the Java
// readers are never tested against a report the engine no longer produces. When the engine's
// report changes on purpose, run `node engine/tools/quality-fixtures.mjs --write` and rerun the
// Java suites.
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {generate,serialize,FIXTURE} from '../tools/quality-fixtures.mjs';

test('the Puzzle Quality fixtures are the current engine output',()=>{
  const stored=JSON.parse(fs.readFileSync(new URL('../../'+FIXTURE,import.meta.url),'utf8'));
  const fresh=JSON.parse(serialize(generate()));
  assert.deepEqual(fresh.cases.map(c=>c.id),stored.cases.map(c=>c.id));
  for(const c of fresh.cases)assert.deepEqual(c,stored.cases.find(s=>s.id===c.id),c.id);
  // The 1.1 contract the Java readers rely on: families, never pairs, and no inferred intent.
  for(const c of stored.cases){
    const d=c.result.policy&&c.result.policy.duplication;
    if(!d)continue;
    assert.equal('intentional' in d,false,c.id);
    assert.equal(d.strictConflicts,d.strict.length,c.id);
    assert.equal(d.advisories,d.advisory.length,c.id);
    assert.equal(d.lockedConflicts,d.lockedRepeats.length,c.id);
    for(const f of d.strict.concat(d.advisory,d.allowed)){
      assert.ok(f.answers.length>=2,c.id+' '+f.key);
      assert.equal(new Set(f.answers.map(a=>a.number+':'+a.direction)).size,f.answers.length,c.id+' '+f.key+' lists each answer once');
    }
  }
});
