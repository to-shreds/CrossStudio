// Verify rows exported by the Android activity's recovery-starters and construction-* scenarios.
// Run after tooling/ui_shots.sh. The production engine checks the actual opening hint and the
// independent benchmark evaluator reconstructs every Across/Down answer from its geometry.
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import {createEvaluator} from './bench-evaluate.mjs';

const out = process.argv[2] || 'build/ui-shots';
const read = name => fs.readFileSync(name, 'utf8');
const data = name => read('data/' + name);
const source = read('engine/dist/crossword-engine.js');
const banned = data('default-exclusions.txt').split(/\r?\n/).map(s => s.trim()).filter(s => s && !s.startsWith('#'));
const judge = createEvaluator({source, data, banned});
const ctx = vm.createContext({}); vm.runInContext(source, ctx);
const command = args => JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));
assert.equal(command({op:'loadDictionary', text:data('wordlist.txt'), familiarTokens:data('familiar-tokens.txt'),
  familiarExceptions:data('familiar-exceptions.txt'), curatedRules:data('curated-rules.txt'),
  qualityTokens:data('quality-tokens.txt'), phraseLemmas:data('phrase-lemmas.txt'), scoreCorrections:data('score-corrections.txt')}).ok, true);
const catalog = new Map(JSON.parse(read('fixtures/layout-catalog.json')).templates.map(t => [t.id,t]));
const audit = JSON.parse(read('fixtures/layout-audit.json'));
const settings = {familiar:{familiarOnly:true}, curated:{profile:'curated'}, clean:{minScore:50}, broader:{minScore:40}};
const seen = new Set(), totals = {};
function check(tokens, id, profile) {
  const layout = catalog.get(id);
  const solution = layout.rows.map((_,i) => tokens.slice(i*layout.size,(i+1)*layout.size));
  const report = judge.judge({solution},layout,profile,true);
  assert.equal(report.valid,true,id+' '+profile+': '+report.failures.join(', '));
}
for (const {id,profile,cells,starter} of JSON.parse(read(path.join(out,'opened-starters.json')))) {
  const key = profile+'/'+id; assert.ok(!seen.has(key),key); seen.add(key);
  const t = catalog.get(id);
  const result = command({op:'start',solver:2,revision:seen.size,width:t.size,height:t.size,cells,hints:starter,settle:true,
    banned,advanced:true,...settings[profile],policy:{pangram:'require',duplication:'require',intensity:'balanced',budgetMs:30000}});
  assert.equal(result.phase,'settled',key+' failed its production opening check');
  assert.equal(result.validation.valid,true,key); assert.deepEqual(result.solution,starter,key);
  check(starter,id,profile); totals[profile]=(totals[profile]||0)+1;
}
for(const profile of Object.keys(settings)) {
  const counts=audit.counts[profile==='broader'?'clean':profile];assert.equal(totals[profile], counts.q+counts.f, profile+' coverage');
}
console.log('Verified all actual gallery openings:', JSON.stringify(totals), 'total', seen.size);
if (!process.argv.includes('--starters-only')) {
  for (const id of ['themeless-15-001','open-15-2','original-21-4']) {
    const stages = JSON.parse(read(path.join(out,id+'-construction.json'))); assert.equal(stages.length,3,id);
    for (const tokens of stages) check(tokens,id,'curated');
    assert.notDeepEqual(stages[0],stages[1],id+' did not reroll');
    console.log('Verified normal cold fill, New Fill and reopened Fill Missing:',id);
  }
}
