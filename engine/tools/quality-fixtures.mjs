// Real engine output for the Puzzle Quality host tests (CrossStudio 1.1).
//
// Every "result" in fixtures/quality-1.1/reviews.json is the unmodified answer of the bundled
// engine to the "request" stored beside it. The Java suites (tests/PolicyReportTest.java and
// tests/QualityOverviewTest.java) read these cases, so the Java readers are tested against the
// report the engine really produces, never against a shape written from memory.
// engine/tests/quality-fixtures.test.mjs regenerates every case and compares it with the file, so
// a change to the engine's report cannot leave the Java tests reading stale output.
//
// The Java suites assert shapes, agreement between the Java reading and the engine's own counts,
// and the repeat cases docs/PLAN-1.1.md fixes (case "families-plan"). They do not assert which
// words of a catalog fill the classifier ties together, so the file can be regenerated after any
// classifier change and the suites still hold. The "note" of a case describes what the case is
// for, not what the classifier answered.
//
// Run from the repository root after `node engine/build.mjs`:
//   node engine/tools/quality-fixtures.mjs           regenerate fixtures/quality-1.1/reviews.json
//   node engine/tools/quality-fixtures.mjs --print   one summary line per case, nothing written
import fs from 'node:fs';
import vm from 'node:vm';
import {fileURLToPath} from 'node:url';

const root=new URL('../../',import.meta.url);
const text=path=>fs.readFileSync(new URL(path,root),'utf8');
const data=name=>text('data/'+name);
export const FIXTURE='fixtures/quality-1.1/reviews.json';

function fresh() {
  const ctx=vm.createContext({});
  vm.runInContext(text('engine/dist/crossword-engine.js'),ctx);
  return args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));
}
const sure=r=>{if(!r.ok)throw Error(r.error);return r;};
const banned=()=>data('default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));

// The engine as the app prepares it. EngineController.initialize loads the dictionary with the
// familiarity inputs; EngineController.ensureQuality loads the five word-quality inputs before a
// review. A review also reads the vocabulary profile the last fill search left active, so each
// case names its profile and the generator activates it the way a search does (the eligibility
// op calls the same ensureProfile): "advanced" is the app default, "standard" is Advanced off.
function appEngine(quality) {
  const call=fresh();
  sure(call({op:'loadDictionary',text:data('wordlist.txt'),familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt'),
    minScore:50,banned:banned(),familiarOnly:true}));
  if(quality)sure(call({op:'loadQuality',qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt'),
    familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt')}));
  let active=null;
  return {call,profile(name){
    if(name===active)return;
    sure(call({op:'eligibility',minScore:50,banned:banned(),familiarOnly:true,advanced:name==='advanced',words:[]}));
    active=name;
  }};
}

// The synthetic 3 x 6 dictionary of engine/tests/policy.test.mjs: three six-letter rows whose
// columns are words too. TEA SET and ART SET share SET.
const rowsToWords=rows=>{const cols=[];for(let c=0;c<6;c++)cols.push(rows.map(r=>r[c]).join(''));return rows.concat(cols);};
const fillA=['TEASET','ARTSET','QWERTY'],fillB=['MOPHEX','LUBING','ZACKED'];
const synthetic=(...fills)=>{
  const call=fresh();
  sure(call({op:'loadDictionary',text:Array.from(new Set(fills.flatMap(rowsToWords))).map(w=>w+';50').join('\n'),
    qualityTokens:'TEA;50\nSET;56\nART;53\nBOX;50\nTOP;55',phraseLemmas:'TEA SET\nART SET\nBOX TOP',scoreCorrections:''}));
  return call;
};

const catalog=()=>JSON.parse(text('fixtures/layout-catalog.json')).templates;
// The app's default policy command (FillSettings.policy with the 1.0 defaults).
const policy=(extra={})=>({pangram:'require',duplication:'require',intensity:'balanced',rareLetters:'JKQVXZ',rareTarget:2,budgetMs:30000,...extra});

// Across and Down answers in the engine's order: by starting square, Across before Down.
function slots(width,height,cells) {
  const out=[];let number=0;
  for(let i=0;i<cells.length;i++){
    if(cells[i]==='.')continue;
    const x=i%width,y=Math.floor(i/width);
    const across=x===0||cells[i-1]==='.',down=y===0||cells[i-width]==='.';
    if(across||down)number++;
    if(across){const run=[];for(let k=i;k<(y+1)*width&&cells[k]!=='.';k++)run.push(k);out.push({number,direction:0,cells:run});}
    if(down){const run=[];for(let k=i;k<cells.length&&cells[k]!=='.';k+=width)run.push(k);out.push({number,direction:1,cells:run});}
  }
  return out;
}
const find=(list,number,direction)=>{const s=list.find(s=>s.number===number&&s.direction===direction);if(!s)throw Error('No answer '+number+(direction?'D':'A'));return s;};

export function generate() {
  const templates=catalog(),cases=[];
  const grid=id=>{
    const t=templates.find(x=>x.id===id);if(!t||!t.referenceSolutionRows)throw Error('No reference fill for '+id);
    return {width:t.width,height:t.height,cells:t.rows.flatMap(r=>r.split('').map(c=>c==='#'?'.':' ')),
      solution:t.referenceSolutionRows.flatMap(r=>r.split('').map(c=>c==='#'?'.':c))};
  };
  // A grid whose listed answers are locked: every square of each one is fixed in the request.
  const locked=(g,list)=>{
    const cells=g.cells.slice(),all=slots(g.width,g.height,g.cells);
    for(const [number,direction] of list)for(const i of find(all,number,direction).cells)cells[i]=g.solution[i];
    return {...g,cells};
  };
  // A partly filled grid: the squares of rows y0..y1 and columns x0..x1 are emptied, so every
  // answer through that region is incomplete and the rest of the grid stays as filled.
  const emptied=(g,y0,y1,x0,x1)=>{
    const solution=g.solution.slice();
    for(let y=y0;y<=y1;y++)for(let x=x0;x<=x1;x++)if(g.cells[y*g.width+x]!=='.')solution[y*g.width+x]=' ';
    return {...g,solution};
  };
  const app=appEngine(true);
  // The request the app sends (QualityOverview.request): the puzzle's vocabulary settings as
  // WordRatings.engineOptions writes them, then the grid, the locked squares, the fill and the
  // policy. tests/QualityOverviewTest.java builds the same request in Java and compares.
  const options=profile=>({minScore:50,banned:banned(),familiarOnly:true,...(profile==='advanced'?{advanced:true}:{})});
  const review=(id,note,profile,g,p)=>{
    app.profile(profile);
    const request={...options(profile),op:'qualityReview',width:g.width,height:g.height,cells:g.cells,solution:g.solution,policy:p};
    cases.push({id,note,profile,request,result:sure(app.call(request))});
  };
  // What the app asks for a grid that still has open squares: every answer in grid order, null
  // where the answer is incomplete (or shorter than three squares), with the puzzle's allowances.
  const partial=(id,note,g,allowedRepeats)=>{
    app.profile('advanced');
    const words=slots(g.width,g.height,g.cells).map(s=>{const w=s.cells.map(i=>g.solution[i]).join('');return s.cells.length<3||/[^A-Z]/.test(w)?null:w;});
    const request={op:'wordFamilies',words,allowedRepeats};
    cases.push({id,note,profile:'advanced',grid:{width:g.width,height:g.height,cells:g.cells,solution:g.solution},request,result:sure(app.call(request))});
  };

  const clean15=grid('open-daily-15-004'),families15=grid('original-15-4'),families21=grid('original-21-4');
  review('daily-clean','15 x 15 pangram fill, both rules required, nothing locked.','advanced',clean15,policy());
  review('daily-families','15 x 15 fill with several answers that share words (STAY SAT, STAY PUT, STAY MAD, TRIP SAT, GOES MAD), both rules required, nothing locked.','advanced',families15,policy());
  review('daily-families-prefer','The same fill with both rules preferred.','advanced',families15,policy({pangram:'prefer',duplication:'prefer'}));
  review('daily-families-off','The same fill with both rules off: nothing is checked.','advanced',families15,policy({pangram:'off',duplication:'off'}));
  review('daily-locked-all','The same fill with every square locked: no fill can change anything.','advanced',{...families15,cells:families15.solution.slice()},policy());
  review('daily-locked-pair','The same fill with 3 Down (STAYSAT) and 13 Down (STAYPUT) locked.','advanced',locked(families15,[[3,1],[13,1]]),policy());
  review('daily-locked-one','The same fill with only 58 Across (STAYMAD) locked.','advanced',locked(families15,[[58,0]]),policy());
  review('daily-allowed-key','The same fill with the word STAY allowed in this puzzle.','advanced',families15,policy({allowedRepeats:['STAY']}));
  review('daily-allowed-answer','The same fill with the answer STAYMAD allowed by name.','advanced',families15,policy({allowedRepeats:['STAYMAD']}));
  // What "Allow in this puzzle" saves for a clear repeat is every word of its family (keys). The
  // list is read from the engine's own answer, so it follows the classifier.
  const everyKey=[...new Set(cases.find(c=>c.id==='daily-families').result.policy.duplication.strict.flatMap(f=>f.keys))].sort();
  review('daily-allowed-all','The same fill with every clear repeat allowed by its words.','advanced',families15,policy({allowedRepeats:everyKey}));
  review('daily-allowed-locked','Locked answers and an allowance together: 3 Down and 13 Down locked, STAY allowed.','advanced',locked(families15,[[3,1],[13,1]]),policy({allowedRepeats:['STAY']}));
  review('daily-advisory','Another 15 x 15 catalog fill, one letter short of a pangram.','advanced',grid('themed-daily-15-053'),policy());
  review('daily-advisory-only','Another 15 x 15 pangram fill.','advanced',grid('themed-daily-15-009'),policy());
  review('daily-also','Another 15 x 15 catalog fill.','advanced',grid('original-15-1'),policy());
  review('daily-crossing','A 15 x 15 fill with a weak answer, two rare answers crossing and a partial phrase.','advanced',grid('original-15-2'),policy());
  review('daily-standard','The same fill reviewed with Advanced off: values are source scores.','standard',grid('original-15-2'),policy());
  review('daily-double','15 x 15 with the double pangram goal and a custom rare-letter target.','advanced',clean15,policy({doublePangram:true,rareLetters:'JQXZ',rareTarget:3}));
  review('sunday-families','21 x 21 catalog fill, both rules required, nothing locked.','advanced',families21,policy());
  review('sunday-locked-allowed','The same 21 x 21 fill with 126 Across and 127 Across (NEED, NEEDS) locked and THAI allowed.','advanced',locked(families21,[[126,0],[127,0]]),policy({allowedRepeats:['THAI']}));
  review('sunday-clean','21 x 21 pangram fill.','advanced',grid('sunday-144-21-013'),policy());
  for(const size of [15,21]){
    const f=JSON.parse(text('fixtures/phase2/rebus-'+size+'.json'));
    const cells=f.cells.slice();
    review('rebus-'+size,size+' x '+size+' with one locked rebus square holding '+f.rebusToken+'.','advanced',{width:f.width,height:f.height,cells,solution:f.solution},policy());
  }

  // Lower left corner emptied, so the answers through it (38 Down TIEVOTE among them) are incomplete.
  const partial15=emptied(families15,12,14,0,3);
  partial('partial-15','15 x 15 with the lower left corner emptied: only the complete answers are compared.',partial15,[]);
  partial('partial-15-allowed','The same partial grid with STAY allowed.',partial15,['STAY']);
  // Lower left corner emptied: 126 Across NEED is incomplete.
  partial('partial-21','21 x 21 with the lower left corner emptied.',emptied(families21,18,20,0,4),[]);
  partial('partial-empty','An empty 15 x 15 grid: no complete answer, nothing to compare.',{...families15,solution:families15.cells.slice()},[]);
  app.profile('advanced');
  for(const [id,note,words,allowedRepeats] of [
    // docs/PLAN-1.1.md section 5 fixes these: an exact duplicate, JET and JETS, LEGO SET and ART
    // SET, ICE CREAM and ICE CUBE are clear repeats; SET and ASSET, CAT and CATCH are not repeats;
    // EMS against OR SO IT SEEMS is not a clear repeat. The Java suites assert exactly that.
    ['families-plan','The repeat cases the 1.1 plan fixes.',
      ['OREO','OREO','JET','JETS','LEGOSET','ARTSET','ICECREAM','ICECUBE','CAT','CATCH','ASSET','SET','EMS','ORSOITSEEMS']],
    ['families-reasons','Answers related in different ways: the same answer, another form, a shared word, a lexicalized form, two long near-identical answers.',
      ['OREO','OREO','JET','JETS','ICECREAM','ICECUBE','EVEN','EVENING','UNDERSTAND','UNDERSTUDY']],
    ['families-also','KIND and KINDS with a derived word (KINDNESS).',['KINDNESS','KIND','KINDS']],
    ['families-controls','Shared letters inside unrelated words.',['CAT','CATCH','SET','ASSET','ART','PART','EMS','ORSOITSEEMS']],
    // The plan's clear repeats with two of them allowed: one by an answer's name, one by the shared word.
    ['families-plan-allowed','The plan cases with the answer JETS and the word SET allowed.',
      ['OREO','OREO','JET','JETS','LEGOSET','ARTSET','ICECREAM','ICECUBE'],['JETS','SET']]]){
    const request={op:'wordFamilies',words,allowedRepeats:allowedRepeats||[]};
    cases.push({id,note,profile:'advanced',request,result:sure(app.call(request))});
  }

  // Without the word-quality inputs the engine cannot check repeats and says so (model false).
  const bare=appEngine(false);
  {
    const request={op:'qualityReview',width:15,height:15,cells:families15.cells,solution:families15.solution,policy:policy()};
    cases.push({id:'daily-no-model',note:'The repeat fill reviewed without the word-quality inputs: repeats are not checked.',profile:'none',request,result:sure(bare.call(request))});
  }

  // Small exact cases on the synthetic dictionary, for the one-line texts of PolicyText.
  const open=Array(18).fill(' '),letters=rows=>rows.join('').split('');
  const mini=(id,note,fills,request)=>cases.push({id,note,profile:'synthetic',request,result:sure(synthetic(...fills)(request))});
  const miniReview=(cells,rows,p)=>({op:'qualityReview',width:6,height:3,cells,solution:letters(rows),policy:p});
  mini('mini-repeat','3 x 6: TEA SET over ART SET, both rules required, nothing locked.',[fillA],miniReview(open,fillA,policy()));
  mini('mini-repeat-locked','The same fill with both repeating rows locked.',[fillA],miniReview(letters(fillA.slice(0,2)).concat(open.slice(12)),fillA,policy()));
  mini('mini-repeat-allowed','The same fill with SET allowed and the pangram rule off.',[fillA],miniReview(open,fillA,policy({pangram:'off',allowedRepeats:['SET']})));
  mini('mini-no-repeat','3 x 6 without a repeat, pangram off.',[fillA,fillB],miniReview(open,fillB,policy({pangram:'off'})));
  mini('mini-rules-off','3 x 6 with both rules off.',[fillA],miniReview(open,fillA,policy({pangram:'off',duplication:'off'})));

  return {
    about:'Unmodified answers of the bundled engine (engine/dist/crossword-engine.js) to the stored requests. Generated by engine/tools/quality-fixtures.mjs; do not edit by hand.',
    cases};
}

export const serialize=doc=>'{\n"about": '+JSON.stringify(doc.about)+',\n"cases": [\n'+doc.cases.map(c=>JSON.stringify(c)).join(',\n')+'\n]\n}\n';

if(process.argv[1]===fileURLToPath(import.meta.url)){
  const doc=generate();
  for(const c of doc.cases){
    const r=c.result,d=r.policy&&r.policy.duplication;
    const family=f=>f.key+'('+f.answers.map(a=>typeof a==='string'?a:a.number+(a.direction?'D':'A')).join(' ')+')';
    console.log(c.id+': '+(d?'missing '+(r.policy.pangram.missing.join('')||'none')+'; strict '+d.strict.map(family).join(' ')+'; advisory '+d.advisory.map(family).join(' ')+
      '; allowed '+d.allowed.map(family).join(' ')+'; locked '+d.lockedConflicts:r.families.map(f=>f.kind+':'+family(f)).join(' ')));
  }
  if(process.argv.includes('--print'))console.log('Nothing written (--print).');
  else{
    fs.mkdirSync(new URL('fixtures/quality-1.1/',root),{recursive:true});
    fs.writeFileSync(new URL(FIXTURE,root),serialize(doc));
    console.log('Wrote '+FIXTURE+' ('+doc.cases.length+' cases). Now run: python3 tests/run_java.py');
  }
}
