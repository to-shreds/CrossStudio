// Fixed-seed fill baseline for Standard and Advanced comparisons.
//
// --clock virtual  replaces Date inside the engine context with a counter, so every
//                  time-based budget, restart and phase change happens after the same
//                  amount of engine work on any machine. The resulting solutions,
//                  visit counts and states are reproducible byte for byte.
// --clock wall     uses the real clock and reports elapsed milliseconds.
//
// Every solution is checked here by code that does not call the engine's validator.
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import {createHash} from 'node:crypto';
import {fileURLToPath} from 'node:url';
import {benchmarkProfile} from './benchmark-profile.mjs';

const root = fileURLToPath(new URL('../../', import.meta.url));
const argv = process.argv.slice(2);
const opt = (name, fallback) => { const i = argv.indexOf('--' + name); return i >= 0 ? argv[i + 1] : fallback; };
const enginePath = path.resolve(opt('engine', path.join(root, 'engine/dist/crossword-engine.js')));
const clock = opt('clock', 'virtual');
const out = opt('out', null);
const only = opt('cases', null);
const extraLoad = JSON.parse(opt('load-options', '{}'));
const extraStart = JSON.parse(opt('start-options', '{}'));
const CALLS_PER_MS = 8; // Calibrated on Node 24 Linux: 4.7-10.6 Date.now calls per real millisecond.
const FIRST_BUDGET = 20000, TAIL_BUDGET = 3000, THEME_BUDGET = 31000;
if (!['virtual', 'wall'].includes(clock)) throw Error('--clock must be virtual or wall');

const read = file => fs.readFileSync(path.join(root, file), 'utf8');
const json = file => JSON.parse(read(file));
const sha = text => createHash('sha256').update(text).digest('hex');
const profile = benchmarkProfile(root);
const engineSource = fs.readFileSync(enginePath, 'utf8');

for (const [key, file] of Object.entries(extraLoad)) {
  // Load options name asset files, e.g. {"qualityTokens":"data/quality-tokens.txt"}.
  if (typeof file === 'string' && file.startsWith('@')) extraLoad[key] = read(file.slice(1));
}

const context = vm.createContext({});
if (clock === 'virtual') {
  vm.runInContext(`(()=>{const Real=Date;let calls=0;const now=()=>Math.floor(calls++/${CALLS_PER_MS});
    globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};
    globalThis.__virtualNow=()=>Math.floor(calls/${CALLS_PER_MS});})();`, context);
} else context.__virtualNow = () => Date.now();
vm.runInContext(engineSource, context);
const call = args => JSON.parse(context.CrosswordEngine.command(JSON.stringify(args)));
const now = () => context.__virtualNow();
const loadStarted = Date.now();
const dictionary = call({...profile.load, ...extraLoad});
if (!dictionary.ok) throw Error('Dictionary failed: ' + dictionary.error);
const loadMs = Date.now() - loadStarted;

// Independent eligibility, built from the raw assets rather than the engine.
const gate = vm.createContext({tokens: read('data/familiar-tokens.txt'), exceptions: read('data/familiar-exceptions.txt')});
vm.runInContext(read('scripts/data/familiarity.js') + '\nglobalThis.accepts=createFamiliarityGate(tokens,exceptions);', gate);
const bannedSet = new Set([...profile.banned, ...(extraStart.banned || [])]);
const sourceScores = new Map();
for (const line of read('data/wordlist.txt').split(/\r?\n/)) {
  const [w, s] = line.split(';');
  if (/^[A-Z]{3,21}$/.test(w)) sourceScores.set(w, Math.max(Number(s), sourceScores.get(w) || 0));
}
for (const extra of (opt('extra-entries', '') || '').split(',').filter(Boolean)) {
  for (const line of read(extra).split(/\r?\n/)) {
    if (!line || line.startsWith('#')) continue;
    const [w, s] = line.split(';');
    if (/^[A-Z]{3,21}$/.test(w)) sourceScores.set(w, Math.max(Number(s), sourceScores.get(w) || 0));
  }
}
const eligible = word => (sourceScores.get(word) || 0) >= 50 && !bannedSet.has(word) && gate.accepts(word);

// --score-quality 1 measures every automatic answer with the word-quality rule built from the raw
// data files, not by the engine, so Standard and Advanced fills are compared on one scale. It is
// opt-in because loading the model would change this process's measured memory.
let qualityOf = null;
if (opt('score-quality', '0') === '1') {
  const q = vm.createContext({tokens: read('data/quality-tokens.txt'), lemmas: read('data/phrase-lemmas.txt')});
  vm.runInContext(read('scripts/data/quality.js') + '\nglobalThis.score=createQualityModel(tokens,lemmas);', q);
  qualityOf = word => q.score(word, sourceScores.get(word) || 0);
}
function measure(n, manual, solution) {
  if (!qualityOf || !Array.isArray(solution)) return null;
  const values = [];
  for (const run of answers(solution, n)) if (!run.every(i => manual[i] !== ' ')) values.push(qualityOf(run.map(i => solution[i]).join('')));
  if (!values.length) return null;
  return {answers: values.length, mean: Math.round(values.reduce((a, b) => a + b, 0) / values.length * 10) / 10,
    min: Math.min(...values), weak: values.filter(v => v < 35).length};
}

function answers(cells, n) {
  const result = [];
  for (let y = 0; y < n; y++) for (let x = 0; x < n; x++) {
    const i = y * n + x; if (cells[i] === '.') continue;
    for (const [dx, dy] of [[1, 0], [0, 1]]) {
      if ((dx && x > 0 && cells[i - 1] !== '.') || (dy && y > 0 && cells[i - n] !== '.')) continue;
      const run = []; for (let xx = x, yy = y; xx < n && yy < n && cells[yy * n + xx] !== '.'; xx += dx, yy += dy) run.push(yy * n + xx);
      result.push(run);
    }
  }
  return result;
}

function verify(n, manual, solution) {
  const problems = [];
  if (!Array.isArray(solution) || solution.length !== n * n) return ['size'];
  for (let i = 0; i < n * n; i++) {
    if (manual[i] === '.') { if (solution[i] !== '.') problems.push('block ' + i); continue; }
    if (!/^[A-Z]{1,12}$/.test(solution[i])) problems.push('token ' + i);
    else if (solution[i].length !== (manual[i] === ' ' ? 1 : manual[i].length)) problems.push('width ' + i);
    else if (manual[i] !== ' ' && solution[i] !== manual[i]) problems.push('fixed ' + i);
  }
  const seen = new Set();
  for (const run of answers(solution, n)) {
    const word = run.map(i => solution[i]).join('');
    if (run.length < 3) problems.push('short ' + word);
    if (seen.has(word)) problems.push('duplicate ' + word);
    seen.add(word);
    const fixed = run.every(i => manual[i] !== ' ');
    if (!fixed && !eligible(word)) problems.push('ineligible ' + word);
  }
  return problems;
}

const toCells = rows => rows.flatMap(row => row.split('').map(c => c === '#' ? '.' : c === '.' ? ' ' : c));
const toSolution = rows => rows.flatMap(row => row.split('').map(c => c === '#' ? '.' : c));
const templates = json('fixtures/templates.json').templates;
const catalog = json('fixtures/layout-catalog.json').templates;
const cases = [];
const add = (id, size, kind, seeds, make) => { for (const seed of seeds) cases.push({id, size, kind, seed, make}); };
for (const [n, name] of [[15, 'daily15'], [21, 'sunday21']]) {
  const f = json('fixtures/benchmarks/' + name + '-reviewed.json');
  add(n + '-cold-reference-layout', n, 'ordinary', [1, 2, 3, 4, 5], () => ({cells: f.cells.slice()}));
  const edit = json('engine/benchmarks/live-edits-familiar-' + n + '.json').edits[0];
  add(n + '-edit-from-previous-fill', n, 'ordinary', [1, 2, 3], () => {
    const cells = f.cells.slice(); edit.cells.forEach((c, i) => { cells[c] = edit.word[i]; });
    return {cells, warmSolution: f.solution.slice()};
  });
  for (const scenario of ['partly-manual', 'themes-only', 'near-complete', 'contradiction']) {
    const s = json('fixtures/scenarios/' + n + '-' + scenario + '.json');
    add(n + '-' + scenario, n, 'ordinary', scenario === 'near-complete' || scenario === 'contradiction' || (n === 21 && scenario === 'partly-manual') ? [1] : [1, 2, 3], () => ({cells: s.cells.slice()}));
  }
  const pattern = json('fixtures/patterns/' + (n === 15 ? 'open-15-4' : 'open-21-2') + '.json');
  add(n + '-proved-impossible-layout', n, 'ordinary', [1], () => ({cells: pattern.cells.map(c => c === '#' ? '.' : c === '.' ? ' ' : c)}));
  const preset = catalog.find(t => t.id === (n === 15 ? 'original-15-1' : 'original-21-2'));
  add(n + '-cold-geometry-only-preset', n, 'ordinary', n === 15 ? [1, 2, 3] : [1], () => ({cells: toCells(preset.rows)}));
  const r = json('fixtures/phase2/rebus-' + n + '.json');
  const t = templates.find(t => t.size === n);
  add(n + '-rebus-cold', n, 'rebus', [1, 2], () => ({cells: r.cells.slice()}));
  add(n + '-rebus-near-complete', n, 'rebus', [1], () => ({cells: r.nearCompleteCells.slice()}));
  add(n + '-rebus-edit-from-previous-fill', n, 'rebus', [1], () => ({cells: r.cells.slice(), warmSolution: toSolution(t.referenceSolutionRows)}));
  add(n + '-theme-placement', n, 'theme', [2], () => {
    const e = json('engine/benchmarks/live-edits-familiar-' + n + '.json').edits[0], g = e.solution, first = (n - 1) / 2 * n;
    const spans = []; for (let x = 0; x < n;) { if (g[first + x] === '.') { x++; continue; } let y = x; while (y < n && g[first + y] !== '.') y++; spans.push([first + x, first + y]); x = y; }
    const [b, en] = spans.sort((a, c) => (c[1] - c[0]) - (a[1] - a[0]))[0];
    return {themeWords: [{answer: e.word}, {answer: g.slice(b, en).join(''), revealer: true}],
      layouts: [{...t, cells: toCells(t.rows), warmSolution: toSolution(t.referenceSolutionRows)}]};
  });
}
const selected = only ? cases.filter(c => only.split(',').some(p => c.id.includes(p))) : cases;

let revision = 0;
const results = [];
const summarize = s => s ? sha(JSON.stringify(s)) : null;
for (const c of selected) {
  const spec = c.make();
  const rev = ++revision;
  const started = now(), wallStarted = Date.now();
  const record = {id: c.id, size: c.size, kind: c.kind, seed: c.seed};
  if (c.kind === 'theme') {
    let s = call({op: 'themeStart', revision: rev, ...spec, revealerPosition: 'center', maxResults: 1, maxAttempts: 12,
      perAttemptMs: 5000, maxTotalMs: 30000, ...profile.start, ...extraStart, seed: c.seed});
    while (s.searching && now() - started < THEME_BUDGET) s = call({op: 'themeStep', revision: rev, budgetMs: 18});
    const best = (s.results || [])[0];
    Object.assign(record, {state: s.state, elapsedMs: now() - started, wallMs: Date.now() - wallStarted, attempts: s.attempts,
      firstSolutionSha256: best ? summarize(best.solution) : null, placements: best ? best.placements.map(p => [p.answer, p.direction, p.cells[0]]) : [],
      problems: best ? verify(c.size, best.manualCells, best.solution) : [], firstValidation: best ? best.validation : null,
      firstQuality: best ? measure(c.size, best.manualCells, best.solution) : null});
  } else {
    let s = call({op: 'start', revision: rev, width: c.size, height: c.size, ...spec, ...profile.start, ...extraStart, seed: c.seed});
    while (s.searching && !s.solution && now() - started < FIRST_BUDGET) s = call({op: 'step', revision: rev, budgetMs: 18});
    const first = s.solution;
    Object.assign(record, {firstState: s.state, firstWitnessMs: first ? now() - started : null, wallFirstMs: first ? Date.now() - wallStarted : null,
      firstPhase: s.phase, visitsAtFirst: s.candidateVisits, stepsAtFirst: s.steps, restartsAtFirst: s.restarts,
      firstSolutionSha256: summarize(first), firstValidation: s.validation, firstQuality: measure(c.size, spec.cells, first),
      diagnostics: (s.diagnostics || []).map(d => d.type), problems: first ? verify(c.size, spec.cells, first) : []});
    if (first) {
      const tail = now();
      while (s.searching && now() - tail < TAIL_BUDGET) s = call({op: 'step', revision: rev, budgetMs: 18});
      record.finalState = s.state; record.finalSolutionSha256 = summarize(s.solution); record.improvements = s.improvements;
      record.finalValidation = s.validation; record.visitsAtEnd = s.candidateVisits;
      record.problems.push(...verify(c.size, spec.cells, s.solution).map(p => 'final ' + p));
      record.qualityAtEnd = measure(c.size, spec.cells, s.solution);
    }
    call({op: 'cancel', revision: rev});
  }
  // A different-size grid clears the adapter's previous witness so cases stay independent.
  call({op: 'start', revision: ++revision, width: 3, height: 3, cells: Array(9).fill('.'), ...profile.start, ...extraStart});
  results.push(record);
  process.stderr.write(`${c.id} seed ${c.seed}: ${record.firstState || record.state} ${record.firstWitnessMs ?? record.elapsedMs} ${clock === 'virtual' ? 'virtual ' : ''}ms${record.problems.length ? ' PROBLEMS ' + record.problems.join(';') : ''}\n`);
}

const report = {tool: 'engine/tools/fill-baseline.mjs', clock, callsPerVirtualMs: clock === 'virtual' ? CALLS_PER_MS : null,
  node: process.version, engineSha256: sha(engineSource), inputHashes: profile.hashes,
  loadOptions: Object.keys(extraLoad), startOptions: extraStart, budgets: {firstMs: FIRST_BUDGET, tailMs: TAIL_BUDGET, themeMs: THEME_BUDGET},
  dictionary: {entries: dictionary.entries, eligibleEntries: dictionary.eligibleEntries, familiarEntries: dictionary.familiarEntries,
    qualityEntries: dictionary.qualityEntries ?? null, corrections: dictionary.corrections ?? null},
  loadMs, cases: results,
  totals: {cases: results.length, verified: results.filter(r => (r.firstSolutionSha256) && !r.problems.length).length,
    problems: results.reduce((n, r) => n + r.problems.length, 0)}};
if (out) { fs.mkdirSync(path.dirname(path.resolve(out)), {recursive: true}); fs.writeFileSync(out, JSON.stringify(report, null, 2) + '\n'); }
else process.stdout.write(JSON.stringify(report.totals) + '\n');
if (report.totals.problems) process.exitCode = 2;
