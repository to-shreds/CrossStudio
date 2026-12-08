import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import {fileURLToPath} from 'node:url';
import {benchmarkProfile} from './benchmark-profile.mjs';

const root = fileURLToPath(new URL('../../', import.meta.url));
const out = process.env.CROSSWORD_BENCHMARK_DIR;
if (!out) throw new Error('Set CROSSWORD_BENCHMARK_DIR to an evidence directory');
const read = name => JSON.parse(fs.readFileSync(path.join(root, name), 'utf8'));
const profile = benchmarkProfile(root);
const context = vm.createContext({});
vm.runInContext(fs.readFileSync(path.join(root, 'engine/dist/crossword-engine.js'), 'utf8'), context);
const call = args => JSON.parse(context.CrosswordEngine.command(JSON.stringify(args)));
const dictionaryStart = Date.now();
const dictionary = call(profile.load);
if (!dictionary.ok) throw new Error('Dictionary failed to load');
const report = {hashes:profile.hashes, loadMs:Date.now()-dictionaryStart, budgetMs:20000, cases:[]};
for (const [size, fixtureName] of [[15, 'daily15'], [21, 'sunday21']]) {
  const fixture = read('fixtures/benchmarks/' + fixtureName + '-reviewed.json');
  const edit = read('engine/benchmarks/live-edits-familiar-' + size + '.json').edits[0];
  for (const mode of ['cold', 'editFromOrdinary']) {
    const cells = fixture.cells.slice();
    const request = {width:size, height:size, cells, seed:2, ...profile.start};
    if (mode === 'editFromOrdinary') {
      edit.cells.forEach((cell, i) => { cells[cell] = edit.word[i]; });
      request.warmSolution = fixture.solution;
    }
    const revision = report.cases.length + 1;
    const start = Date.now();
    let result = call({op:'start', revision, ...request});
    while (result.searching && !result.solution && Date.now()-start < report.budgetMs) {
      result = call({op:'step', revision, budgetMs:18});
    }
    report.cases.push({kind:'ordinary', size, mode, state:result.state, elapsedMs:Date.now()-start,
                       solution:result.solution});
    call({op:'cancel', revision});
  }
}
fs.writeFileSync(path.join(out, 'ordinary.json'), JSON.stringify(report, null, 2) + '\n');
