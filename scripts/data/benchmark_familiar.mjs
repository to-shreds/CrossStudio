// Actual production engine under the unchanged default Familiar profile.
import fs from 'node:fs';
import vm from 'node:vm';
import path from 'node:path';
import crypto from 'node:crypto';
const root = path.resolve(import.meta.dirname, '../..');
const read = p => fs.readFileSync(path.join(root, p), 'utf8');
const id = process.argv[2], seed = Number(process.argv[3] || 1), limit = Number(process.argv[4] || 10000);
const fixture = JSON.parse(read(`fixtures/patterns/${id}.json`));
const source = read('engine/dist/crossword-engine.js');
vm.runInThisContext(source);
const call = args => JSON.parse(CrosswordEngine.command(JSON.stringify(args)));
const banned = read('data/default-exclusions.txt').split(/\r?\n/).filter(w => /^[A-Z]+$/.test(w));
const loaded = call({ op: 'loadDictionary', text: read('data/wordlist.txt'),
  familiarTokens: read('data/familiar-tokens.txt'), familiarExceptions: read('data/familiar-exceptions.txt'),
  familiarOnly: true, banned });
if (!loaded.ok) throw Error(JSON.stringify(loaded));
const t = Date.now();
let s = call({ op: 'start', revision: 1, width: fixture.width, height: fixture.height,
  cells: fixture.cells, minScore: 50, familiarOnly: true, banned, reroll: true, seed });
let maxStepMs = 0;
while (!s.solution && s.searching && Date.now() - t < limit) {
  const tick = Date.now();
  s = call({ op: 'step', revision: 1, budgetMs: 20 });
  maxStepMs = Math.max(maxStepMs, Date.now() - tick);
}
const record = { runtime: 'Host Node/V8, not an Android device', profile: 'Familiar', seed,
  firstMs: s.solution ? Date.now() - t : null, elapsedMs: Date.now() - t,
  state: s.state, maxStepMs, steps: s.steps, candidateVisits: s.candidateVisits,
  validation: s.validation, eligibleEntries: loaded.eligibleEntries,
  defaultExclusions: banned.length, engineSha256: crypto.createHash('sha256').update(source).digest('hex') };
console.log(JSON.stringify(record));
if (s.solution) {
  fs.writeFileSync(path.join(root, `fixtures/benchmarks/familiar-${id}-seed${seed}.json`),
    JSON.stringify({ ...fixture, solution: s.solution, familiarOnly: true, benchmark: record }, null, 2) + '\n');
}
