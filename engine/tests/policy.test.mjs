// CrossStudio editorial policies (1.0 search, 1.1 repeat families): pangram coverage, repeated-word families, the policy search,
// Improve fill and alternatives. Synthetic fixtures make the expected answers exact; real-data
// cases use the shipped wordlist and quality inputs with a counted virtual clock so they repeat.
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
const source=fs.readFileSync(new URL('../dist/crossword-engine.js',import.meta.url),'utf8');
const data=name=>fs.readFileSync(new URL('../../data/'+name,import.meta.url),'utf8');
const catalog=JSON.parse(fs.readFileSync(new URL('../../fixtures/layout-catalog.json',import.meta.url),'utf8')).templates;

function engine(words,load={},virtual=false) {
  const ctx=vm.createContext({});
  // Counted clock: every Date.now() call advances time, so time-sliced searches repeat exactly.
  if(virtual)vm.runInContext(`(()=>{const Real=Date;let calls=0;const now=()=>Math.floor(calls++/8);
    globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};})();`,ctx);
  vm.runInContext(source,ctx);
  const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));
  const loaded=call({op:'loadDictionary',text:words,...load});
  assert.equal(loaded.ok,true,loaded.error);
  return call;
}
function run(call,revision,maxSteps=200000) {
  let s=call({op:'snapshot'}),steps=0;
  const reports=[];let serial=-1;
  while(s.searching&&steps++<maxSteps){
    s=call({op:'step',revision,budgetMs:20});
    if(s.policy&&s.resultSerial!==serial){serial=s.resultSerial;reports.push(s.policy);}
  }
  s.reports=reports;
  return s;
}
// Independent checks, written apart from the engine.
function letterCounts(solution) {
  const counts={};
  for(const token of solution){if(token==='.')continue;for(const ch of token)counts[ch]=(counts[ch]||0)+1;}
  return counts;
}
function answers(solution,width,height) {
  const out=[];
  for(let i=0;i<solution.length;i++){
    if(solution[i]==='.')continue;
    const x=i%width,y=Math.floor(i/width);
    for(const [dx,dy,starts] of [[1,0,x===0||solution[i-1]==='.'],[0,1,y===0||solution[i-width]==='.']]){
      if(!starts)continue;
      let word='',xx=x,yy=y;
      while(xx<width&&yy<height&&solution[yy*width+xx]!=='.'){word+=solution[yy*width+xx];xx+=dx;yy+=dy;}
      out.push(word);
    }
  }
  return out;
}
const better=(a,b)=>a.qualifies!==b.qualifies?a.qualifies:a.rankMissing!==b.rankMissing?a.rankMissing<b.rankMissing:
  a.rankStrict!==b.rankStrict?a.rankStrict<b.rankStrict:a.objective>b.objective+1e-9;

// ---- Synthetic repeated-word fixtures: a 3 x 6 grid with three six-letter rows.
const rowsToWords=rows=>{const cols=[];for(let c=0;c<6;c++)cols.push(rows.map(r=>r[c]).join(''));return rows.concat(cols);};
const fillA=['TEASET','ARTSET','QWERTY'];   // TEA SET and ART SET share SET
const fillB=['MOPHEX','LUBING','ZACKED'];   // no shared words
const fillC=['TEASET','BOXTOP','NUMBER'];   // keeps TEA SET without another SET
const dictionary=(...fills)=>Array.from(new Set(fills.flatMap(rowsToWords))).map(w=>w+';50').join('\n');
const synthQuality={qualityTokens:'TEA;50\nSET;56\nART;53\nBOX;50\nTOP;55',phraseLemmas:'TEA SET\nART SET\nBOX TOP',scoreCorrections:''};
const open36=()=>Array(18).fill(' ');
const typedRows=(rows,count)=>{const cells=open36();for(let r=0;r<count;r++)for(let c=0;c<6;c++)cells[r*6+c]=rows[r][c];return cells;};
const rowsOf=s=>[0,1,2].map(r=>s.solution.slice(r*6,r*6+6).join(''));
const dup=(level,extra={})=>({pangram:'off',duplication:level,intensity:'balanced',budgetMs:4000,...extra});

test('repeated-word families on the shipped data: clear repeats, false-positive controls and advisories',()=>{
  const call=engine(data('wordlist.txt'),{qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt')});
  const kinds=words=>call({op:'wordFamilies',words}).families.map(f=>f.kind+':'+f.key);
  assert.deepEqual(kinds(['LEGOSET','ARTSET']),['strict:SET']);
  assert.deepEqual(kinds(['SET','SETS']),['strict:SET']);
  assert.deepEqual(kinds(['ICECREAM','ICECUBE']),['strict:ICE']);
  assert.deepEqual(kinds(['TRY','TRIED']),['strict:TRY']);
  assert.deepEqual(kinds(['RUN','RUNNING']),['strict:RUN']);
  assert.deepEqual(kinds(['BOX','BOXES']),['strict:BOX']);
  assert.deepEqual(kinds(['CITY','CITIES']),['strict:CITY']);
  assert.deepEqual(kinds(['STOP','STOPPED']),['strict:STOP']);
  assert.deepEqual(kinds(['ERA','NEWERA']),['strict:ERA']);
  // Not repeats: shared letters inside unrelated words.
  for(const pair of [['CAT','CATCH'],['SET','ASSET'],['ART','PART'],['ORE','OREGANO'],['SET','SUNSET']])assert.deepEqual(kinds(pair),[],pair.join('/'));
  // Worth a look, not a clear repeat.
  assert.deepEqual(kinds(['EVEN','EVENING']),['advisory:EVEN']);
  assert.deepEqual(kinds(['TAKEOUT','WORKOUT']),['advisory:OUT']);
  assert.deepEqual(kinds(['KINDNESS','KIND']),['advisory:KIND']);
  assert.deepEqual(kinds(['JET','JETS']),['strict:JET']);
  // OR SO IT SEEMS holds SEEMS, a form of SEEM; it does not hold the unrelated letters EMS.
  assert.deepEqual(kinds(['ORSOITSEEMS','SEEMS']),['strict:SEEM']);
  assert.deepEqual(kinds(['EMS','ORSOITSEEMS']),[]);
  // One family per repeated word, with every answer that holds it: three answers are one family,
  // not three pairs, and two repeated words are two families.
  const three=call({op:'wordFamilies',words:['LEGOSET','OAK','ARTSET','SETS']}).families;
  assert.equal(three.length,1);
  assert.deepEqual([three[0].kind,three[0].key,three[0].reason,three[0].answers,three[0].indexes],['strict','SET','shared',['LEGOSET','ARTSET','SETS'],[0,2,3]]);
  assert.deepEqual(kinds(['LEGOSET','ARTSET','SETS','ICECREAM','ICECUBE']),['strict:SET','strict:ICE']);
  assert.equal(call({op:'wordFamilies',words:['SET','SETS']}).families[0].reason,'forms');
  // Typing or locking an answer says nothing about intent: the repeat stays a clear repeat.
  for(const authored of [[true,true],[true,false]])
    assert.equal(call({op:'wordFamilies',words:['LEGOSET','ARTSET'],authored}).families[0].kind,'strict');
  // Only an explicit allowance (the shared word, or one of the answers) clears it, and it stays listed.
  assert.equal(call({op:'wordFamilies',words:['LEGOSET','ARTSET'],allowedRepeats:['set']}).families[0].kind,'allowed');
  assert.equal(call({op:'wordFamilies',words:['LEGOSET','ARTSET'],allowedRepeats:['ARTSET']}).families[0].kind,'allowed');
  // Allowing one answer does not clear a repeat between the others.
  assert.equal(call({op:'wordFamilies',words:['LEGOSET','ARTSET','SET'],allowedRepeats:['ARTSET']}).families[0].kind,'strict');
  // An incomplete answer (null) is skipped, so a partial grid can be checked.
  assert.deepEqual(call({op:'wordFamilies',words:['LEGOSET',null,'ARTSET']}).families.map(f=>f.indexes),[[0,2]]);
  // 1.1: the forms the 1.0 classifier missed because it took the first known candidate (the
  // name CHANG for CHANGED, WINN for WINNING, PASSE for PASSES) and did not follow chains.
  for(const [a,b,key] of [['CHANGE','CHANGED','CHANGE'],['SERVE','SERVING','SERVE'],['WIN','WINNING','WIN'],['PUT','PUTTING','PUT'],
    ['PASS','PASSES','PASS'],['CARRY','CARRIES','CARRY'],['MEETING','MEETINGS','MEET'],['SPRING','SPRINGS','SPRING'],['SPEED','SPEEDS','SPEED'],
    ['USE','USED','USE'],['ICE','ICED','ICE'],['TIE','TIED','TIE'],['MEET','MEETINGS','MEET'],['MAN','MEN','MAN'],['EAT','ATE','EAT']])
    assert.deepEqual(kinds([a,b]),['strict:'+key],a+'/'+b);
  // 1.1: look-alikes the 1.0 classifier tied, and its wrong splits (BUY SIN, FIT SIN, PEE PER).
  for(const pair of [['ARE','ARES'],['MAR','MARS'],['LAO','LAOS'],['VEGA','VEGAS'],['INN','INNING'],['WICK','WICKED'],['RUG','RUGGED'],
    ['BUYSIN','SIN'],['FITSIN','SIN'],['PEEPER','PEE'],['RIPEST','RIP'],['PARSEC','PAR'],['DECLAW','LAW'],['HAT','HATED'],['HOPE','HOPPED']])
    assert.deepEqual(kinds(pair),[],pair.join('/'));
  assert.deepEqual(kinds(['BUYSIN','BUY']),['strict:BUY']);
  // Three forms of one word are one family, wherever they sit.
  const forms3=call({op:'wordFamilies',words:['CHANGED','OAK','CHANGE','CHANGING']}).families;
  assert.deepEqual(forms3.map(f=>[f.kind,f.key,f.reason,f.indexes]),[['strict','CHANGE','forms',[0,2,3]]]);
  // An uncertain form is worth a look, never a clear repeat: LEAVES is LEAVE plus S, or LEAF.
  assert.deepEqual(kinds(['LEAF','LEAVES']),['advisory:LEAF']);
  assert.deepEqual(kinds(['LEAVE','LEAVES']),['strict:LEAVE']);
});

// ---- The labeled pairs. Every label in fixtures/repeats-1.1/pairs.json was decided by reading
// the pair; the classifier must meet each one. Pairs marked known_limit are labeled as they
// should be and are known not to be met yet; they are pinned too, so the list stays true.
const pairFixture=JSON.parse(fs.readFileSync(new URL('../../fixtures/repeats-1.1/pairs.json',import.meta.url),'utf8'));
test('labeled answer pairs: clear repeats are reported, coincidences are not, uncertain ones are never clear repeats',()=>{
  const classes=Object.keys(pairFixture.classes);
  assert.deepEqual(classes,['strict','none','advisory_at_most']);
  const seen=new Set(),counts={};
  for(const p of pairFixture.pairs){
    assert.ok(/^[A-Z]{3,21}$/.test(p.a)&&/^[A-Z]{3,21}$/.test(p.b)&&p.a!==p.b,'answers '+p.a+'/'+p.b);
    assert.ok(classes.includes(p.expect),'class of '+p.a+'/'+p.b);
    assert.ok(typeof p.note==='string'&&p.note.length>3&&typeof p.group==='string','note of '+p.a+'/'+p.b);
    const id=[p.a,p.b].sort().join('/');assert.ok(!seen.has(id),'listed twice: '+id);seen.add(id);
    counts[p.expect]=(counts[p.expect]||0)+1;
  }
  assert.deepEqual(counts,pairFixture.counts);
  assert.ok(counts.strict>=1000&&counts.none>=400&&counts.advisory_at_most>=60,'the fixture keeps its breadth');
  const call=engine(data('wordlist.txt'),{qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt')});
  const wrong=[],fixedLimits=[];
  for(const p of pairFixture.pairs){
    const r=call({op:'wordFamilies',words:[p.a,p.b]});
    const clear=r.families.some(f=>f.kind==='strict'&&f.indexes.length===2);
    const got=clear?'strict':r.families.length?'advisory':'none';
    const met=p.expect==='strict'?clear:p.expect==='none'?got==='none':!clear;
    if(p.known_limit){if(met)fixedLimits.push(p.a+'/'+p.b);}
    else if(!met)wrong.push(p.a+'/'+p.b+' should be '+p.expect+', is '+got);
    // The solver prunes on shared strict keys, so the two views must agree for every pair.
    const shared=r.keys[0].strict.some(k=>r.keys[1].strict.includes(k));
    assert.equal(shared,clear,'strict keys and families disagree on '+p.a+'/'+p.b);
  }
  assert.deepEqual(wrong,[]);
  // A known limit that is now met is good news: take its known_limit mark off in the fixture.
  assert.deepEqual(fixedLimits,[]);
});

test('classifier caches follow the loaded data: new quality inputs or a new dictionary change the keys at once',()=>{
  const strictOf=(call,word)=>call({op:'wordFamilies',words:[word]}).keys[0].strict;
  // Quality inputs: TEA SET is a documented phrase, then it is not, then it is again.
  const phrase={qualityTokens:'TEA;50\nSET;56\nJETS;40',phraseLemmas:'TEA SET',scoreCorrections:''};
  const single={qualityTokens:'TEA;50\nSET;56\nTEASET;30\nJETS;40',phraseLemmas:'ART SET',scoreCorrections:''};
  const call=engine('TEASET;50\nJET;50\nJETS;50',phrase);
  assert.deepEqual(strictOf(call,'TEASET'),['SET','TEA','TEASET']);
  assert.equal(call({op:'loadQuality',...single}).ok,true);
  assert.deepEqual(strictOf(call,'TEASET'),['TEASET']);
  assert.equal(call({op:'loadQuality',...phrase}).ok,true);
  assert.deepEqual(strictOf(call,'TEASET'),['SET','TEA','TEASET']);
  // Dictionary: JETS is a form of JET only while JET is a known word. (Loading a dictionary
  // drops the quality inputs, so they are passed again.)
  assert.deepEqual(strictOf(call,'JETS'),['JET']);
  assert.equal(call({op:'loadDictionary',text:'TEASET;50\nJETS;50',...phrase}).ok,true);
  assert.deepEqual(strictOf(call,'JETS'),['JETS']);
  assert.deepEqual(strictOf(call,'TEASET'),['SET','TEA','TEASET']);
  assert.equal(call({op:'loadDictionary',text:'TEASET;50\nJET;50\nJETS;50',...single}).ok,true);
  assert.deepEqual(strictOf(call,'JETS'),['JET']);
  assert.deepEqual(strictOf(call,'TEASET'),['TEASET']);
});

test('Require avoidance finds the fill without a repeat; it proves none exists when every fill repeats',()=>{
  for(let seed=1;seed<=6;seed++){
    const call=engine(dictionary(fillA,fillB),synthQuality);
    call({op:'start',revision:1,width:6,height:3,cells:open36(),seed,policy:dup('require')});
    const s=run(call,1);
    assert.deepEqual(rowsOf(s),fillB,'seed '+seed);
    assert.equal(s.policyState,'qualified');assert.equal(s.policy.duplication.strictConflicts,0);
  }
  const call=engine(dictionary(fillA),synthQuality);
  call({op:'start',revision:1,width:6,height:3,cells:open36(),seed:3,policy:dup('require')});
  const s=run(call,1);
  // The checked fill stays on screen, labeled as missing the requirement, and the search proves why.
  assert.deepEqual(rowsOf(s),fillA);assert.equal(s.state,'complete');
  assert.equal(s.policy.qualifies,false);assert.equal(s.policyState,'impossible');
  assert.ok(s.policyDiagnostics.some(d=>d.type==='requirements_impossible'));
  assert.deepEqual(s.policy.duplication.strict.map(c=>[c.key,c.answers.map(a=>a.word)]),[['SET',['TEASET','ARTSET']]]);
  // Prefer reports the repeat but never blocks the fill.
  const prefer=engine(dictionary(fillA),synthQuality);
  prefer({op:'start',revision:1,width:6,height:3,cells:open36(),seed:3,policy:dup('prefer')});
  const p=run(prefer,1);
  assert.equal(p.policy.qualifies,true);assert.equal(p.policy.duplication.strictConflicts,1);assert.equal(p.policyState,'qualified');
});

test('fixed answers: automatic fill avoids repeating one; two fixed answers that repeat are reported, never assumed intended; allowed repeats qualify',()=>{
  for(let seed=1;seed<=4;seed++){
    const call=engine(dictionary(fillA,fillC),synthQuality);
    call({op:'start',revision:1,width:6,height:3,cells:typedRows(fillA,1),seed,policy:dup('require')});
    const s=run(call,1);
    assert.deepEqual(rowsOf(s),fillC,'seed '+seed);assert.equal(s.policyState,'qualified');
  }
  const both=engine(dictionary(fillA,fillC),synthQuality);
  both({op:'start',revision:1,width:6,height:3,cells:typedRows(fillA,2),seed:1,policy:dup('require')});
  const s=run(both,1);
  // The fill is shown, the repeat is still a clear repeat, and the engine says no search can cure it.
  assert.deepEqual(rowsOf(s),fillA);assert.equal(s.policy.qualifies,false);
  assert.equal('intentional' in s.policy.duplication,false);
  assert.equal(s.policy.duplication.strictConflicts,1);assert.equal(s.policy.duplication.lockedConflicts,1);
  assert.deepEqual(s.policy.duplication.lockedRepeats.map(f=>[f.key,f.answers.map(a=>a.word)]),[['SET',['TEASET','ARTSET']]]);
  assert.equal(s.policyState,'impossible');
  const locked=s.policyDiagnostics.find(d=>d.type==='locked_repeat');
  assert.deepEqual(locked.families.map(f=>f.answers.map(a=>a.word)),[['TEASET','ARTSET']]);
  // The same two fixed answers with the repeat allowed qualify, and the family stays listed as allowed.
  const waived=engine(dictionary(fillA,fillC),synthQuality);
  waived({op:'start',revision:1,width:6,height:3,cells:typedRows(fillA,2),seed:1,policy:dup('require',{allowedRepeats:['SET']})});
  const w=run(waived,1);
  assert.equal(w.policy.qualifies,true);assert.equal(w.policy.duplication.lockedConflicts,0);
  assert.deepEqual(w.policy.duplication.allowed.map(f=>f.key),['SET']);
  const allowed=engine(dictionary(fillA),synthQuality);
  allowed({op:'start',revision:1,width:6,height:3,cells:open36(),seed:1,policy:dup('require',{allowedRepeats:['SET']})});
  const a=run(allowed,1);
  assert.equal(a.policy.qualifies,true);assert.equal(a.policy.duplication.allowed.length,1);
  // Repeated-word checks need the quality inputs; the engine says so instead of guessing.
  const bare=engine(dictionary(fillA));
  const refused=bare({op:'start',revision:1,width:6,height:3,cells:open36(),seed:1,policy:dup('require')});
  assert.equal(refused.ok,false);assert.match(refused.error,/word-quality inputs/);
});

// ---- Pangram fixtures on a 3 x 3 grid.
const squareA=['ABC','DEF','GHI','ADG','BEH','CFI'],squareB=['JKL','MNO','PQR','JMP','KNQ','LOR'],squareC=['STU','VWX','YZA','SVY','TWZ','UXA'];
const words=(...sq)=>sq.flat().map(w=>w+';50').join('\n');
const pangram=(level,extra={})=>({pangram:level,duplication:'off',intensity:'balanced',budgetMs:4000,...extra});

test('pangram: letters no answer can hold are a proof; exhausting every fill is a proof; a timeout is not',()=>{
  const call=engine(words(squareA,squareB));
  call({op:'start',revision:1,width:3,height:3,cells:Array(9).fill(' '),seed:1,policy:pangram('require')});
  const s=run(call,1);
  assert.equal(s.state,'complete');assert.equal(s.policyState,'impossible');
  const proof=s.policyDiagnostics.find(d=>d.type==='pangram_impossible');
  assert.deepEqual(proof.letters,'STUVWXYZ'.split(''));
  // Every letter is available somewhere, but no single 3 x 3 fill holds 26 letters.
  const all=engine(words(squareA,squareB,squareC));
  all({op:'start',revision:1,width:3,height:3,cells:Array(9).fill(' '),seed:2,policy:pangram('require')});
  const t=run(all,1);
  assert.equal(t.policyState,'impossible');assert.ok(t.policyDiagnostics.some(d=>d.type==='requirements_impossible'));
  assert.equal(t.policy.qualifies,false);assert.ok(t.solution);
  // Prefer never blocks the fill.
  const prefer=engine(words(squareA,squareB));
  prefer({op:'start',revision:1,width:3,height:3,cells:Array(9).fill(' '),seed:1,policy:pangram('prefer',{intensity:'quick'})});
  const p=run(prefer,1);
  assert.equal(p.policy.qualifies,true);assert.equal(p.policy.pangram.satisfied,false);
});

test('letters are counted once per square, and every letter of a rebus square counts once',()=>{
  const call=engine(['QUBC','DEF','GHI','QUDG','BEH','CFI'].map(w=>w+';50').join('\n'),{qualityTokens:'BC;50',phraseLemmas:'B C',scoreCorrections:''});
  const cells=['QU',' ',' ',' ',' ',' ',' ',' ',' '];
  call({op:'start',revision:1,width:3,height:3,cells,seed:1,policy:pangram('require',{rareLetters:'QZ',rareTarget:2,doublePangram:true,budgetMs:1000})});
  const s=run(call,1);
  // The fill or its transpose: both use the same six answers.
  assert.deepEqual(answers(s.solution,3,3).sort(),['BEH','CFI','DEF','GHI','QUBC','QUDG']);
  const counts=s.policy.pangram.counts;
  const letter=ch=>counts[ch.charCodeAt(0)-65];
  assert.equal(letter('Q'),1);assert.equal(letter('U'),1);assert.equal(letter('E'),1);
  assert.deepEqual(s.policy.pangram.rare,{Q:1,Z:0});assert.deepEqual(s.policy.pangram.rareDeficits,{Q:1,Z:2});
  assert.equal(s.policy.pangram.doubleMissing.length,26);
  assert.equal(Object.values(letterCounts(s.solution)).reduce((a,b)=>a+b,0),counts.reduce((a,b)=>a+b,0));
});

test('without a policy the 0.4.1 path reports nothing new; a running policy search cancels cleanly',()=>{
  const call=engine(words(squareA,squareB));
  call({op:'start',revision:1,width:3,height:3,cells:Array(9).fill(' '),seed:1});
  const s=run(call,1);
  for(const key of ['policy','policyState','alternativesCount','intensity'])assert.equal(key in s,false,key);
  const real=engine(data('wordlist.txt'),{qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt')});
  const L=catalog.find(t=>t.id==='open-15-4');
  real({op:'start',revision:5,width:15,height:15,cells:L.rows.flatMap(r=>r.split('').map(c=>c==='#'?'.':' ')),advanced:true,seed:1,
    policy:{pangram:'require',duplication:'require',intensity:'best',budgetMs:60000}});
  let t=real({op:'snapshot'});
  for(let i=0;i<400&&!(t.solution&&t.phase==='policy');i++)t=real({op:'step',revision:5,budgetMs:20});
  assert.equal(t.phase,'policy');assert.equal(t.searching,true);
  const kept=t.solution;
  const c=real({op:'cancel',revision:5});
  assert.equal(c.state,'cancelled');assert.equal(c.searching,false);
  assert.deepEqual(real({op:'step',revision:5,budgetMs:20}).solution,c.solution);
  assert.ok(c.solution&&kept);
  // A stale revision never moves a newer search.
  assert.equal(real({op:'step',revision:4,budgetMs:20}).stale,true);
});

// ---- Real data, counted clock.
const realLoad={qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt')};
const banned=data('default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
const wordlist=new Map(data('wordlist.txt').split(/\r?\n/).filter(Boolean).map(l=>{const [w,s]=l.split(';');return [w,Number(s)];}));
const bannedSet=new Set(banned);
function independentlyValid(solution,layout,typed=null) {
  const w=layout.width,h=layout.height;
  const list=answers(solution,w,h);
  assert.equal(new Set(list).size,list.length,'no repeated answer');
  for(const a of list){assert.ok(a.length>=3);assert.ok(typed&&typed.has(a)||wordlist.get(a)>=50&&!bannedSet.has(a),'eligible '+a);}
  layout.rows.forEach((row,y)=>row.split('').forEach((c,x)=>assert.equal(c==='#',solution[y*w+x]==='.')));
  return list;
}

for(const [id,seed] of [['open-15-4',1],['original-21-4',2]])test('a qualifying pangram with no clear repeats on '+id+' (independently checked)',()=>{
  const call=engine(data('wordlist.txt'),realLoad,true);
  const L=catalog.find(t=>t.id===id);
  call({op:'start',revision:1,width:L.width,height:L.height,cells:L.rows.flatMap(r=>r.split('').map(c=>c==='#'?'.':' ')),advanced:true,banned,seed,
    policy:{pangram:'require',duplication:'require',intensity:'quick',budgetMs:L.width===21?90000:30000}});
  const s=run(call,1);
  assert.equal(s.policyState,'qualified',JSON.stringify(s.policy&&{missing:s.policy.pangram.missing,strict:s.policy.duplication.strict.map(c=>c.key)}));
  const counts=letterCounts(s.solution);
  assert.equal(Object.keys(counts).length,26,'all 26 letters in the squares');
  const list=independentlyValid(s.solution,L);
  const families=call({op:'wordFamilies',words:list}).families.filter(f=>f.kind==='strict');
  assert.deepEqual(families,[]);
  // Best so far only moves up.
  for(let i=1;i<s.reports.length;i++)assert.equal(better(s.reports[i-1],s.reports[i]),false,'report '+i+' ranks below '+(i-1));
});

test('Improve selected region changes only open squares inside it; alternatives are distinct checked fills',()=>{
  const call=engine(data('wordlist.txt'),realLoad,true);
  const L=catalog.find(t=>t.id==='open-15-4');
  const cells=L.rows.flatMap(r=>r.split('').map(c=>c==='#'?'.':' '));
  const typed=[3,4,5];typed.forEach((i,k)=>{cells[i]='STA'[k];});   // a few typed letters stay fixed
  call({op:'start',revision:1,width:15,height:15,cells,advanced:true,banned,seed:3,policy:{pangram:'prefer',duplication:'require',intensity:'balanced',budgetMs:8000}});
  const s=run(call,1);
  assert.ok(s.solution);
  const alt=call({op:'alternatives',revision:1}).alternatives;
  assert.ok(alt.length>=2,'several alternatives');
  assert.equal(alt.filter(a=>a.current).length,1);
  for(const a of alt){
    assert.equal(a.validation.valid,true);independentlyValid(a.solution,L);
    for(const i of typed)assert.equal(a.solution[i],cells[i]);
  }
  for(let i=0;i<alt.length;i++)for(let j=i+1;j<alt.length;j++){
    const differ=answers(alt[i].solution,15,15).filter((w,k)=>w!==answers(alt[j].solution,15,15)[k]).length;
    assert.ok(differ>=2,'alternatives differ in at least two answers');
  }
  // A region in the lower right corner.
  const region=[];for(let y=9;y<15;y++)for(let x=9;x<15;x++)if(cells[y*15+x]!=='.')region.push(y*15+x);
  let p=call({op:'improveStart',revision:2,width:15,height:15,cells,solution:s.solution,region,advanced:true,banned,seed:4,
    policy:{pangram:'prefer',duplication:'require',intensity:'balanced',budgetMs:6000}});
  while(p.searching)p=call({op:'improveStep',revision:2,budgetMs:20});
  assert.ok(['complete','no_improvement'].includes(p.state),p.state);
  const inside=new Set(region);
  for(const proposal of p.proposals){
    assert.equal(proposal.validation.valid,true);independentlyValid(proposal.solution,L);
    proposal.solution.forEach((v,i)=>{if(!inside.has(i))assert.equal(v,s.solution[i],'outside the region at '+i);});
    for(const c of proposal.changes)assert.notEqual(c.from,c.to);
  }
  if(p.state==='no_improvement')assert.ok(p.diagnostics.some(d=>d.type==='region_too_small'));
  // A region of typed squares has nothing to improve.
  const none=call({op:'improveStart',revision:3,width:15,height:15,cells,solution:s.solution,region:typed,advanced:true,banned,seed:4,policy:{pangram:'prefer',duplication:'require'}});
  assert.equal(none.state,'nothing_to_change');
});

test('quality review: a stateless report of one complete grid that leaves the running search alone',()=>{
  const call=engine(dictionary(fillA),synthQuality);
  call({op:'start',revision:1,width:6,height:3,cells:open36(),seed:3,policy:dup('require')});
  const s=run(call,1);
  const review=call({op:'qualityReview',width:6,height:3,cells:open36(),solution:s.solution,policy:dup('require')});
  assert.equal(review.ok,true);assert.equal(review.model,true);
  assert.equal(review.answers.length,9);
  assert.ok(review.answers.every(a=>a.word.length===a.cells.length&&a.authored===false&&Array.isArray(a.flags)));
  assert.deepEqual(review.policy.duplication.strict.map(c=>c.key),['SET']);
  assert.equal(review.threeLetter,6);
  // The search it reviewed is untouched.
  const after=call({op:'snapshot'});assert.deepEqual(after.solution,s.solution);assert.equal(after.revision,1);
  // A typed answer is marked authored; an incomplete fill is refused.
  const typed=open36();for(let i=0;i<6;i++)typed[i]=s.solution[i];
  const r2=call({op:'qualityReview',width:6,height:3,cells:typed,solution:s.solution,policy:dup('require')});
  assert.equal(r2.answers.find(a=>a.direction===0&&a.number===1).authored,true);
  assert.throws(()=>{const r=call({op:'qualityReview',width:6,height:3,cells:open36(),solution:[],policy:dup('require')});if(!r.ok)throw Error(r.error);});
});
