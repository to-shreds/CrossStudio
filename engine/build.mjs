import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { stripTypeScriptTypes } from 'node:module';

const here = path.dirname(fileURLToPath(import.meta.url));
const vendor = path.join(here, 'vendor/crosshare');
const out = path.join(here, 'dist');
const baseline=process.argv.includes('--baseline');
fs.mkdirSync(out, {recursive:true});
const read = f => fs.readFileSync(path.join(vendor,f),'utf8');
const exact = (s,a,b) => {
  if (!s.includes(a)) throw Error('Pinned upstream patch no longer matches: '+a.slice(0,70));
  return s.replace(a,b);
};

const modules = {};
modules.types = `export const BLOCK = '.'; export const EMPTY = ' ';
export enum Direction { Across, Down }
export interface Position {row:number;col:number;}
export interface PosAndDir extends Position {dir:Direction;}`;
modules.bitArray = read('bitArray.ts');
modules.gridBase = read('gridBase.ts');
let db = read('WordDB.ts');
const raw = db.slice(db.indexOf('export const rawBuild'), db.indexOf('// eslint-disable-next-line @typescript-eslint/no-explicit-any\nexport const validateAndSet'));
const tail = db.slice(db.indexOf('export function setDb'));
modules.WordDB = `import * as BA from './bitArray.js';
export interface WordDBT {words:Record<number,[string,number][]>; bitmaps:Record<string,number[]>;}
export let wordDB:WordDBT|undefined;
${raw}\n${tail}`;
modules.WordDB = exact(modules.WordDB, 'wordDB = newdb;', 'wordDB = newdb; memoMatchingWords.clear(); memoMatchingBitmap.clear();');
modules.WordDB = exact(modules.WordDB, 'memoMatchingWords.set(key, rv);', 'if (memoMatchingWords.size >= 2000) memoMatchingWords.clear();\n  memoMatchingWords.set(key, rv);');
modules.WordDB = exact(modules.WordDB, 'memoMatchingBitmap.set(pattern, matches);', 'if (memoMatchingBitmap.size >= 2000) memoMatchingBitmap.clear();\n  memoMatchingBitmap.set(pattern, matches);');
modules.autofillGrid = exact(read('autofillGrid.ts'), 'newGrid.usedWords.add(crossWord);', `// Crossword Studio: reject duplicate crossing answers as well as chosen answers.
      if (newGrid.usedWords.has(crossWord)) return null;
      newGrid.usedWords.add(crossWord);`);
let solver = read('Autofiller.ts');
solver = exact(solver, 'public startTime: number;', `public startTime: number;
  public random: () => number = Math.random;
  public activeStep: Generator<void, Result, void> | null = null;
  public candidateVisits = 0;`);
const stepStart = solver.indexOf('  step() {');
const solveStart = solver.indexOf('  /* Fill out a grid or a subset of a grid */');
solver = solver.slice(0,stepStart)+`  step(budgetMs = 20) {
    if (!WordDB.wordDB || this.completed) return;
    const start = Date.now();
    do {
      if (!isRecur(this.nextStep)) break;
      if (!this.activeStep) this.activeStep = this._solve(this.nextStep.grid,
        this.nextStep.discrep,this.nextStep.pitched,this.nextStep.subset,this.nextStep.cont);
      const next = this.activeStep.next();
      if (next.done) {this.nextStep=next.value;this.activeStep=null;}
    } while (Date.now()-start < budgetMs);
    if (isValue(this.nextStep)) {this.completed=true;this.onComplete();}
    if(this.solnGrid && !this.postedSoln) {
      this.postedSoln=true;
      this.onResult([this.grid,this.vBars,this.hBars],this.solnGrid.cells);
    }
  }

`+solver.slice(solveStart);
solver = exact(solver, '  _solve(', '  *_solve(');
solver = exact(solver, '  ): Result {\n    const baseCost', '  ): Generator<void, Result, void> {\n    yield;\n    const baseCost');
solver = exact(solver, 'for (const entry of entriesToConsider) {', 'for (const entry of entriesToConsider) {\n      yield;');
solver = exact(solver, '        if (pitched.has(entry.index', '        this.candidateVisits++;\n        if ((this.candidateVisits & 7) === 0) yield;\n        if (pitched.has(entry.index');
solver = solver.replace('Math.random() * 0.01','this.random() * 0.01');
modules.Autofiller = solver;
if(baseline) {
  modules.autofillGrid=read('autofillGrid.ts');
  modules.Autofiller=read('Autofiller.ts');
}

let bundle = `/* Crossword Studio: adapted Crosshare engine; AGPL-3.0.\n * Upstream cab5517f42e379e09ecc0fcc88b172db8f42cb0f.\n * See engine/NOTICE.md and vendor/crosshare/LICENSE. */\n(function(globalThis){\n'use strict';\nconst registry = {};\nconst DEFAULT_STRATEGY = '${baseline?'crosshare':'hybrid'}';\nconst quietConsole = {log(){},error(){},warn(){}};\n`;
for(const [name,source] of Object.entries(modules)){
  let js = stripTypeScriptTypes(source,{mode:'transform'});
  const exports = [];
  js = js.replace(/import \* as (\w+) from ['"]\.\/(\w+)\.js['"];?/g,(_,n,m)=>`const ${n} = registry.${m};`);
  js = js.replace(/import \{([\s\S]*?)\} from ['"]\.\/(\w+)\.js['"];?/g,(_,n,m)=>`const {${n}} = registry.${m};`);
  js = js.replace(/export (function\*?\s+|class\s+|const\s+|let\s+|var\s+)(\w+)/g,(_,kind,n)=>{exports.push(n);return kind+n;});
  if (/\b(?:import|export)\s/.test(js.replace(/\/\*[\s\S]*?\*\//g,''))) throw Error('Unconverted module in '+name);
  const getters=exports.map(n=>`get ${n}(){return ${n};}`).join(',');
  bundle+=`registry.${name} = (()=>{const console=quietConsole;\n${js}\nreturn {${getters}};})();\n`;
  fs.writeFileSync(path.join(out,name+'.js'),js);
}
bundle+=fs.readFileSync(path.join(here,'../scripts/data/familiarity.js'),'utf8');
bundle+=fs.readFileSync(path.join(here,'../scripts/data/quality.js'),'utf8');
bundle+=fs.readFileSync(path.join(here,'src/witness.js'),'utf8');
bundle+=fs.readFileSync(path.join(here,'src/fill2.js'),'utf8');
// The reviewed repeat exceptions are data (data/repeat-rules.txt); policy.js parses this constant.
bundle+='const REPEAT_RULES_TEXT='+JSON.stringify(fs.readFileSync(path.join(here,'../data/repeat-rules.txt'),'utf8'))+';\n';
bundle+=fs.readFileSync(path.join(here,'src/policy.js'),'utf8');
bundle+=fs.readFileSync(path.join(here,'src/fillrun.js'),'utf8');
bundle+=fs.readFileSync(path.join(here,'src/improve.js'),'utf8');
bundle+=fs.readFileSync(path.join(here,'src/generate.js'),'utf8');
bundle+=fs.readFileSync(path.join(here,'src/theme.js'),'utf8');
bundle+=fs.readFileSync(path.join(here,'src/repair.js'),'utf8');
bundle+=fs.readFileSync(path.join(here,'src/required.js'),'utf8');
bundle+=fs.readFileSync(path.join(here,'src/adapter.js'),'utf8');
bundle+='\n})(typeof globalThis !== "undefined" ? globalThis : this);\n';
fs.writeFileSync(path.join(out,baseline?'crosshare-baseline.js':'crossword-engine.js'),bundle);
console.log(`Built ${bundle.length} bytes from pinned Crosshare source${baseline?' (unmodified solver baseline)':''}.`);
