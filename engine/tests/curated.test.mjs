// CrossStudio 1.1 Curated vocabulary profile: what it admits and leaves out, that every search
// path honors it, and that the other profiles and personal exclusions are unchanged by it.
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
const source=fs.readFileSync(new URL('../dist/crossword-engine.js',import.meta.url),'utf8');
const data=name=>fs.readFileSync(new URL('../../data/'+name,import.meta.url),'utf8');
const catalog=JSON.parse(fs.readFileSync(new URL('../../fixtures/layout-catalog.json',import.meta.url),'utf8')).templates;
const banned=data('default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
const inputs={text:data('wordlist.txt'),qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt'),
  familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt'),curatedRules:data('curated-rules.txt')};

function engine(load=inputs,virtual=false) {
  const ctx=vm.createContext({});
  if(virtual)vm.runInContext(`(()=>{const Real=Date;let calls=0;const now=()=>Math.floor(calls++/8);
    globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};})();`,ctx);
  vm.runInContext(source,ctx);
  const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));
  const loaded=call({op:'loadDictionary',banned,...load});
  assert.equal(loaded.ok,true,loaded.error);
  call.loaded=loaded;
  return call;
}
const historical={...inputs,curatedRules:readHistoricalRules()};
function readHistoricalRules(){
  return fs.readFileSync(new URL('../../tests/fixtures/vocabulary-1.1.0/curated-rules.txt',import.meta.url),'utf8');
}
const strict={...inputs,curatedRules:fs.readFileSync(new URL('../../tests/fixtures/vocabulary-1.1.1/curated-rules.txt',import.meta.url),'utf8')};
const shared=engine(historical);
const admits=(words,extra)=>{const r=shared({op:'eligibility',words,banned,...extra});assert.equal(r.ok,true,r.error);return Object.fromEntries(r.words.map(w=>[w.word,w.eligible]));};
const curated={profile:'curated'};

test('the three profiles have their pinned sizes, and Curated adds its Advanced corrections separately',()=>{
  assert.equal(shared.loaded.curatedAvailable,true);
  const size=extra=>shared({op:'eligibility',words:[],banned,...extra}).eligibleEntries;
  assert.equal(size({}),120264);
  assert.equal(size({familiarOnly:true}),64831);
  // Changed on purpose in 1.1 development (95,783 and 95,997 before): a form now follows its word.
  // 1,237 forms of Curated words came in (VEXES, EPEES), 47 forms whose word is removed, outside
  // Curated or no longer read as a form went out (JUDDS, ESTOS), and seven forced entries joined
  // the [remove] list. The full lists are in tests/evidence/1.1/curated-form-rule-changes.txt.
  assert.equal(size(curated),96966);
  assert.equal(size({...curated,advanced:true}),97180);
  assert.equal(size({minScore:40}),183597);
});

test('Curated leaves out the reviewed removals and unsupported entries, and admits readily clueable words Familiar drops',()=>{
  const c=admits(['CORA','INA','LILI','YASIR','EPALAB','HASOUT','IMARET','EOLITHS','ASTO','REAIR','ISTUNK','WEGOOD','METHREE',
    'OBOE','EON','QUIP','VEX','ZITI','JINX','EPEE','ABATE','ABALONE','LYNX','ZEAL','OREO','TGIF','NBA','FBI','DNA','MRI','GPS','EMT',
    'TOUSLED','SCHLOCK','UPROOTS','MISSALS','HANGSOUT','GETARAISE','INANUTSHELL','ZEBRA','JAZZ'],curated);
  for(const w of ['CORA','INA','LILI','YASIR','EPALAB','HASOUT','IMARET','EOLITHS','ASTO','REAIR','ISTUNK','WEGOOD','METHREE'])assert.equal(c[w],false,w+' is left out');
  for(const w of ['OBOE','EON','QUIP','VEX','ZITI','JINX','EPEE','ABATE','ABALONE','LYNX','ZEAL','OREO','TGIF','NBA','FBI','DNA','MRI','GPS','EMT',
    'TOUSLED','SCHLOCK','UPROOTS','MISSALS','HANGSOUT','GETARAISE','INANUTSHELL','ZEBRA','JAZZ'])assert.equal(c[w],true,w+' is admitted');
  // A form follows its word. Plurals and verb forms of the reviewed short words are in although
  // the frequency model does not list them; forms of removed answers are out although it does,
  // and although Familiar admits one of them (EPALABS).
  const forms=admits(['VEXES','EPEES','QTIPS','ADZES','JETES','JILTS','NIXES','HEXED','JUDDS','KITTS','THEAS','TITOS','EPALABS',
    'ARIES','BREAD','BREED','LILIES','RAPPED','RAPPING','REESES','ESTOS','AVIAS','AAAS','ARLENES','EDNAS','ERNESTS','HELENES','DIANNES','ACUMENS','STRIFES',
    'ARLENE','EDNA','ERNEST','ACUMEN','STRIFE'],curated);
  for(const w of ['VEXES','EPEES','QTIPS','ADZES','JETES','JILTS','NIXES','HEXED'])assert.equal(forms[w],true,w+' follows its word in');
  for(const w of ['JUDDS','KITTS','THEAS','TITOS','EPALABS'])assert.equal(forms[w],false,w+' follows its removed word out');
  // Ordinary words that only look like forms of a removed name stay in.
  for(const w of ['ARIES','BREAD','BREED','LILIES','RAPPED','RAPPING','REESES'])assert.equal(forms[w],true,w+' is a word of its own');
  // A form whose word is not in Curated is out, and a three- or four-letter form enters only through the reviewed list.
  for(const w of ['ESTOS','AVIAS','AAAS'])assert.equal(forms[w],false,w+' has no word in Curated to follow');
  // Seven forced plurals seen in recorded fills are reviewed removals; the words themselves stay.
  for(const w of ['ARLENES','EDNAS','ERNESTS','HELENES','DIANNES','ACUMENS','STRIFES'])assert.equal(forms[w],false,w+' is a reviewed removal');
  for(const w of ['ARLENE','EDNA','ERNEST','ACUMEN','STRIFE'])assert.equal(forms[w],true,w+' stays');
  // YAZIR was reported but is not in the pinned source list under any profile.
  assert.equal(admits(['YAZIR'],{minScore:40}).YAZIR,false);
  // The other profiles are what they were: Familiar still drops OBOE and keeps CORA; Clean keeps both.
  const f=admits(['OBOE','CORA','ABATE','JINX'],{familiarOnly:true});
  assert.deepEqual(f,{OBOE:false,CORA:true,ABATE:false,JINX:true});
  const clean=admits(['OBOE','CORA','IMARET','ASTO'],{});
  assert.deepEqual(clean,{OBOE:true,CORA:true,IMARET:true,ASTO:true});
});

test('Curated holds every Familiar word except the reviewed removals, and nothing outside the source list at its score',()=>{
  const rules=readHistoricalRules().split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
  const at=rules.indexOf('[restore]');
  const remove=new Set(rules.slice(1,at)),restore=rules.slice(at+1);
  // 130 since seven forced plurals were added in 1.1 development (123 before).
  assert.equal(rules[0],'[remove]');assert.equal(remove.size,130);assert.equal(restore.length,1817);
  assert.equal(restore.some(w=>remove.has(w)),false,'no word is in both lists');
  assert.ok(restore.every(w=>w.length===3||w.length===4),'the reviewed list holds only three- and four-letter answers');
  const words=data('wordlist.txt').split(/\r?\n/).filter(Boolean).map(l=>l.split(';')).filter(([w,s])=>Number(s)>=50&&!banned.includes(w)).map(([w])=>w);
  const fam=admits(words,{familiarOnly:true}),cur=admits(words,curated);
  // Changed on purpose in 1.1 development (35 before): a form follows its word, so a Familiar form
  // of a removed answer is dropped with it. Nothing else may be dropped, and the repeat classifier
  // must itself call each such answer a form of a removed one.
  let dropped=0;const followers=[];
  for(const w of words)if(fam[w]&&!cur[w]){dropped++;if(!remove.has(w))followers.push(w);}
  assert.deepEqual(followers,['EPALABS']);
  for(const w of followers){
    const r=shared({op:'wordFamilies',words:[w,...remove]});
    assert.equal(r.ok,true,r.error);
    assert.ok(r.families.some(f=>f.kind==='strict'&&f.reason==='forms'&&f.answers.includes(w)&&f.answers.some(x=>remove.has(x))),w+' is Familiar, so only a reviewed removal or a form of one may drop it');
  }
  assert.equal(dropped,36);
  // A restored word below the profile's source score stays out: the rules never raise a score.
  const low=data('wordlist.txt').split(/\r?\n/).filter(Boolean).map(l=>l.split(';')).filter(([w,s])=>Number(s)<50).map(([w])=>w);
  const lowCur=admits(low.slice(0,4000),curated);
  assert.equal(Object.values(lowCur).some(Boolean),false);
  // Personal exclusions always win, restored or not.
  assert.equal(shared({op:'eligibility',words:['OBOE','QUIP'],banned:banned.concat(['oboe']),profile:'curated'}).words[0].eligible,false);
});

test('Curated needs its rules, the familiarity model and the word-quality inputs, and says which is missing',()=>{
  const {curatedRules,...noRules}=inputs;
  const a=engine(noRules);
  assert.match(a({op:'eligibility',words:['OBOE'],profile:'curated'}).error,/Curated vocabulary rules/);
  const {qualityTokens,phraseLemmas,scoreCorrections,...noQuality}=inputs;
  const b=engine(noQuality);
  assert.match(b({op:'eligibility',words:['OBOE'],profile:'curated'}).error,/word-quality inputs/);
  const vmctx=vm.createContext({});vm.runInContext(source,vmctx);
  const bad=JSON.parse(vmctx.CrosswordEngine.command(JSON.stringify({op:'loadDictionary',...inputs,curatedRules:'[restore]\nnot a word'})));
  assert.equal(bad.ok,false);assert.match(bad.error,/Invalid Curated vocabulary rules/);
});

const cellsOf=L=>L.rows.flatMap(r=>r.split('').map(c=>c==='#'?'.':' '));
function answers(solution,width,height) {
  const out=[];
  for(let i=0;i<solution.length;i++){
    if(solution[i]==='.')continue;
    const x=i%width,y=Math.floor(i/width);
    for(const [dx,dy,starts] of [[1,0,x===0||solution[i-1]==='.'],[0,1,y===0||solution[i-width]==='.']]){
      if(!starts)continue;
      let word='',xx=x,yy=y;
      while(xx<width&&yy<height&&solution[yy*width+xx]!=='.'){word+=solution[yy*width+xx];xx+=dx;yy+=dy;}
      if(word.length>1)out.push(word);
    }
  }
  return out;
}

for(const [version,dataSet,expectedSize] of [['1.1.0',historical,97180],['1.1.1',strict,27148],['1.1.2',inputs,97181]])
test(version+' every search path fills with Curated words only: both solvers, candidates, repair, improve and theme placement',()=>{
  const call=engine(dataSet,true);
  const L=catalog.find(t=>t.id==='open-15-4'),cells=cellsOf(L);
  const onlyCurated=solution=>{
    const list=answers(solution,15,15);
    const r=call({op:'eligibility',words:list,banned,profile:'curated',advanced:true});
    assert.deepEqual(r.words.filter(w=>!w.eligible).map(w=>w.word),[]);
    return list;
  };
  // Solver 2.
  call({op:'start',solver:2,revision:1,width:15,height:15,cells,banned,profile:'curated',advanced:true,seed:2,
    policy:{pangram:'require',duplication:'require',intensity:'quick',budgetMs:6000}});
  let s=call({op:'snapshot'});
  while(s.searching)s=call({op:'step',revision:1,budgetMs:20});
  // Current reviewed input, distinct from the original profile sizes pinned above.
  assert.equal(s.profile,'curated');assert.equal(s.eligibleEntries,expectedSize);
  assert.ok(s.solution);assert.equal(s.validation.valid,true);onlyCurated(s.solution);
  const kept=s.solution;
  // Candidate list for one answer of that grid.
  const list=call({op:'candidates',revision:1,cell:cells.indexOf(' '),direction:0,limit:200}).candidates.map(c=>c.word);
  assert.ok(list.length>0);
  assert.deepEqual(call({op:'eligibility',words:list,banned,profile:'curated',advanced:true}).words.filter(w=>!w.eligible),[]);
  // A fill holding a Clean-only word fails the independent validation under Curated.
  const blank=cells.indexOf(' ');
  const withJunk=kept.slice();'ASTO'.split('').forEach((ch,k)=>{withJunk[blank+k]=ch;});
  assert.equal(call({op:'validate',revision:1,solution:withJunk}).valid,false);
  // The earlier search, without solver 2 (it keeps looking after its first fill; one fill is enough here).
  call({op:'start',revision:2,width:15,height:15,cells,banned,profile:'curated',advanced:true,seed:2});
  s=call({op:'snapshot'});
  for(let i=0;i<20000&&!s.solution&&s.searching;i++)s=call({op:'step',revision:2,budgetMs:20});
  assert.ok(s.solution);assert.equal(s.profile,'curated');onlyCurated(s.solution);
  call({op:'cancel',revision:2});
  // Improve a corner of the solver 2 fill.
  const region=[];for(let y=9;y<15;y++)for(let x=9;x<15;x++)if(cells[y*15+x]!=='.')region.push(y*15+x);
  let p=call({op:'improveStart',revision:3,width:15,height:15,cells,solution:kept,region,banned,profile:'curated',advanced:true,seed:4,
    policy:{pangram:'prefer',duplication:'require',intensity:'quick',budgetMs:3000}});
  assert.equal(p.ok,true,p.error);
  while(p.searching)p=call({op:'improveStep',revision:3,budgetMs:20});
  for(const proposal of p.proposals||[])onlyCurated(proposal.solution);
  // Repair: two typed answers whose crossing cannot be filled (no answer starts QZ).
  const stuck=cells.slice();
  'QUICK'.split('').forEach((ch,k)=>{stuck[3+k]=ch;});'JAZZMEN'.split('').forEach((ch,k)=>{stuck[15+1+k]=ch;});
  // Under the reviewed list, use a known completion. QZ followed by a blank has no
  // eligible completion. All squares outside these two corrupt letters and the hole stay held.
  const local=version!=='1.1.0', repairCells=local?kept.slice():stuck;
  let protectedCells=[];
  if(local){
    repairCells[blank]='Q'; repairCells[blank+1]='Z'; repairCells[blank+2]=' ';
    protectedCells=repairCells.flatMap((t,i)=>t!=='.' && (i<blank || i>blank+2)?[i]:[]);
  }
  let r=call({op:'repairStart',revision:4,width:15,height:15,cells:repairCells,protectedCells,banned,profile:'curated',advanced:true,seed:1,budgetMs:6000});
  assert.equal(r.ok,true,r.error);
  for(let i=0;i<200000&&r.searching;i++)r=call({op:'repairStep',revision:4,budgetMs:20});
  assert.ok(r.proposals.length>0,'a repair is found');
  for(const proposal of r.proposals){
    // Every answer the repair filled in is a Curated word; the typed answers are the constructor's own.
    const typedWords=new Set(['QUICK','JAZZMEN']);
    const list=answers(proposal.solution,15,15).filter(w=>!typedWords.has(w));
    const check=call({op:'eligibility',words:list,banned,profile:'curated',advanced:true}).words.filter(w=>!w.eligible).map(w=>w.word);
    const changedAnswers=proposal.changes.map(c=>c.after);
    assert.deepEqual(check.filter(w=>!changedAnswers.includes(w)),[]);
  }
  // Theme placement: the fill around the placed answers uses Curated words only.
  const themeWord=local?answers(kept,15,15)[0]:'JUKEBOX';
  let t=call({op:'themeStart',revision:5,themeWords:[themeWord],layouts:[{id:L.id,name:L.name||L.id,width:15,height:15,cells,...(local?{warmSolution:kept}:{})}],maxResults:1,maxAttempts:3,
    banned,profile:'curated',advanced:true,seed:1});
  assert.equal(t.ok,true,t.error);
  for(let i=0;i<200000&&t.state==='searching';i++)t=call({op:'themeStep',revision:5,budgetMs:20});
  assert.equal(t.state,'complete');assert.ok(t.results.length>0,'a placement with a checked fill');
  const themed=answers(t.results[0].solution,15,15).filter(w=>w!==themeWord);
  assert.deepEqual(call({op:'eligibility',words:themed,banned,profile:'curated',advanced:true}).words.filter(w=>!w.eligible),[]);
});

test('archived 1.1.1 strict admissions use whole expressions, common words and reviewed references',()=>{
  const call=engine(strict);
  const negative=['ITOOSINGAMERICA','TYROL','INA','LILI','YASIR','YAZIR','CORA'];
  for(const mode of [{minScore:40},{},{familiarOnly:true},{profile:'curated'}])for(const advanced of [false,true]){
    const result=call({op:'eligibility',words:negative,banned,advanced,ratings:{preferred:negative},...mode});
    assert.equal(result.ok,true,result.error);
    for(const w of result.words)assert.equal(w.eligible,false,w.word+' across profiles');
  }
  const positives=['PEDALTOTHEMETAL','LONGWEEKEND','ALARMSYSTEM','BOBDYLAN','QUIZSHOW','INANUTSHELL','EPEES','TOUSLED','VEXES','JINX'];
  const marginal=['SNAPLESS','STEPLOG','ESPTEST','HASTERT','MANSCARA','IMARET','EOLITHS'];
  const r=call({op:'eligibility',profile:'curated',banned,words:[...positives,...marginal]});
  for(const w of r.words)assert.equal(w.eligible,positives.includes(w.word),w.word);
  assert.equal(call({op:'eligibility',profile:'curated',words:['JINX'],banned:[...banned,'JINX']}).words[0].eligible,false);
});

test('retained edits of the old IPUZ and a checked current starter distinguish impossible from solvable', () => {
  const call = engine(strict, true);
  const readFixture = path => JSON.parse(fs.readFileSync(new URL('../../fixtures/' + path, import.meta.url), 'utf8'));
  const oldSolution = readFixture('benchmarks/daily15-reviewed.json').solution;
  const starters = JSON.parse(fs.readFileSync(new URL('../../tests/fixtures/vocabulary-1.1.1/retained-corner.json',import.meta.url),'utf8'));
  const currentSolution = starters.find(fill => fill.valid.includes('familiar') && fill.rows)
    .rows.join('').replaceAll('#', '.').split('');

  function fillMissing(solution, revision) {
    const cells = solution.slice();
    cells.fill(' ', 0, 3);
    let result = call({op: 'start', revision, solver: 2, width: 15, height: 15, cells,
      enteredCells: cells, hints: cells, banned, familiarOnly: true, advanced: true, seed: 1,
      policy: {pangram: 'prefer', duplication: 'require', intensity: 'quick', budgetMs: 1500}});
    while (result.searching) result = call({op: 'step', revision, budgetMs: 20});
    return result;
  }

  const incompatible = fillMissing(oldSolution, 90);
  assert.equal(incompatible.state, 'impossible');
  assert.equal(incompatible.diagnostics[0].pattern, ' ASOUT');
  const completed = fillMissing(currentSolution, 91);
  assert.equal(completed.validation.valid, true);
  assert.deepEqual(completed.solution.slice(3), currentSolution.slice(3));
});


test('normal 1.1.2 restores coverage with all hard bans and soft editorial ranking',()=>{
  const call=engine();
  const negative=['ITOOSINGAMERICA','TYROL','CORA','INA','LILI','YASIR','YAZIR'];
  for(const [options,counts] of [[{familiarOnly:true},[64852,65063]],[curated,[96967,97181]],[{},[120258,120472]],[{minScore:40},[183591,183805]]]){
    for(const advanced of [false,true]){
      const result=call({op:'eligibility',...options,banned,advanced,ratings:{preferred:negative},words:[...negative,'PEDALTOTHEMETAL','LONGWEEKEND','ALARMSYSTEM']});
      assert.equal(result.eligibleEntries,counts[Number(advanced)]);
      for(const w of result.words)assert.equal(w.eligible,!negative.includes(w.word),w.word);
    }
  }
  const words=['STEPLOG','SNAPLESS','HASTERT','JUKEBOX','PEDALTOTHEMETAL'];
  const info=engine=>engine({op:'wordQuality',profile:'curated',advanced:true,words,banned}).words;
  for(const w of call({op:'eligibility',profile:'curated',advanced:true,words,banned}).words)assert.equal(w.eligible,true,w.word);
  const previous=info(shared), current=info(call);
  current.forEach((w,i)=>{assert.equal(w.quality,Math.max(0,previous[i].quality-(i<3?15:0)),w.word);});
  for(const w of call({op:'eligibility',profile:'curated',words:['IMARET','EOLITHS','EPALAB','HASOUT'],banned}).words)assert.equal(w.eligible,false,w.word);
});
