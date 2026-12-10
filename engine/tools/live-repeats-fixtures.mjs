// Real engine answers for the live repeat check's host test (CrossStudio 1.1).
//
// The grid screen's live check (LiveRepeats.java) asks the engine's wordFamilies operation about
// the complete answers of the grid on screen. tests/LiveRepeatsTest.java plays edits on real
// grids (a typed letter, a deleted one, an allowance, Undo) and needs the engine's own answer to
// every question those edits lead to. They are kept in fixtures/live-repeats/families.json: every
// "result" there is the unmodified answer of the bundled engine to the "request" stored beside it.
// engine/tests/live-repeats-fixtures.test.mjs asks every stored question again and compares, so
// the Java test never reads an answer the engine no longer gives.
//
// The questions come from the test itself: run with --wanted it plays its scenes and writes down
// each question it has no stored answer for. This tool answers them and runs the test again until
// it asks nothing new, then drops the answers no scene uses.
//
// Run from the repository root after `node engine/build.mjs` and `python3 tests/run_java.py`
// (which compiles the test; the suite itself fails until its answers are stored):
//   node engine/tools/live-repeats-fixtures.mjs           store the answers the test asks for
//   node engine/tools/live-repeats-fixtures.mjs --print   one line per stored answer, nothing written
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import vm from 'node:vm';
import {spawnSync} from 'node:child_process';
import {fileURLToPath} from 'node:url';

const root=new URL('../../',import.meta.url);
const text=file=>fs.readFileSync(new URL(file,root),'utf8');
const data=name=>text('data/'+name);
export const FIXTURE='fixtures/live-repeats/families.json';
const ABOUT='Unmodified answers of the bundled engine (engine/dist/crossword-engine.js) to the wordFamilies questions tests/LiveRepeatsTest.java asks. Written by engine/tools/live-repeats-fixtures.mjs; do not edit by hand.';

// The engine as the app prepares it before a repeat check: the dictionary with the familiarity
// inputs (EngineController.initialize), the five word-quality inputs (EngineController.ensureQuality)
// and the Advanced profile active, as engine/tools/quality-fixtures.mjs prepares it for its
// wordFamilies cases.
export function appEngine() {
  const ctx=vm.createContext({});
  vm.runInContext(text('engine/dist/crossword-engine.js'),ctx);
  const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));
  const sure=r=>{if(!r.ok)throw Error(r.error);return r;};
  const banned=data('default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
  sure(call({op:'loadDictionary',text:data('wordlist.txt'),familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt'),
    minScore:50,banned,familiarOnly:true}));
  sure(call({op:'loadQuality',qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt'),
    familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt')}));
  sure(call({op:'eligibility',minScore:50,banned,familiarOnly:true,advanced:true,words:[]}));
  return request=>sure(call(request));
}

// One question is one list of answers with the allowances; this is also how the Java test finds
// its answer (LiveRepeatsTest.Engine.id).
export const idOf=request=>request.words.map(w=>w===null?'':w).join(',')+'|'+request.allowedRepeats.join(',');
export const stored=()=>fs.existsSync(new URL(FIXTURE,root))?JSON.parse(text(FIXTURE)):{about:ABOUT,answers:[]};
// One answer a line: the file stays readable in a diff and small.
export const serialize=doc=>'{"about":'+JSON.stringify(doc.about)+',\n"answers":[\n'+doc.answers.map(a=>JSON.stringify(a)).join(',\n')+'\n]}\n';

// Runs the compiled Java test in its --wanted mode and returns what it used and what it lacks.
function ask() {
  const tools=fileURLToPath(new URL('.build-tools/',root)),out=fileURLToPath(new URL('build/model-regressions',root));
  if(!fs.existsSync(path.join(out,'com/jon/crosswordstudio/LiveRepeatsTest.class')))throw Error('Run `python3 tests/run_java.py` once first: it compiles the test.');
  const classpath=[out,path.join(tools,'json-20240303.jar'),path.join(tools,'platform/android-36/android.jar'),path.join(tools,'javet-android/classes.jar')].join(path.delimiter);
  const file=path.join(fs.mkdtempSync(path.join(os.tmpdir(),'live-repeats-')),'wanted.json');
  const run=spawnSync('java',['-cp',classpath,'com.jon.crosswordstudio.LiveRepeatsTest',fileURLToPath(root),'--wanted',file],{encoding:'utf8'});
  if(run.status!==0||!fs.existsSync(file))throw Error('The test could not list its questions:\n'+run.stdout+run.stderr);
  const wanted=JSON.parse(fs.readFileSync(file,'utf8'));
  fs.rmSync(path.dirname(file),{recursive:true});
  return wanted;
}

function record() {
  const engine=appEngine(),doc=stored();
  const write=()=>{fs.mkdirSync(new URL('fixtures/live-repeats/',root),{recursive:true});fs.writeFileSync(new URL(FIXTURE,root),serialize(doc));};
  for(let round=1;round<=200;round++){
    const wanted=ask();
    if(!wanted.unknown.length){
      const used=new Set(wanted.used.map(idOf));
      doc.answers=doc.answers.filter(a=>used.has(idOf(a.request)));doc.about=ABOUT;
      write();
      console.log('Stored '+doc.answers.length+' engine answers in '+FIXTURE+' after '+round+(round===1?' round':' rounds')+'. Now run `python3 tests/run_java.py`.');
      return;
    }
    for(const request of wanted.unknown)doc.answers.push({request,result:engine(request)});
    write();
  }
  throw Error('The test kept asking new questions.');
}

if(process.argv[1]===fileURLToPath(import.meta.url)){
  if(process.argv.includes('--print'))for(const a of stored().answers)
    console.log(a.request.words.filter(w=>w!==null).length+' of '+a.request.words.length+' answers, allowed ['+a.request.allowedRepeats.join(' ')+']: '
      +(a.result.families.map(f=>f.kind+' '+f.key+' '+f.answers.join('/')+(f.also.length?' (also '+f.also.join('/')+')':'')).join('; ')||'no families'));
  else record();
}
