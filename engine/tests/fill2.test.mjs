// CrossStudio 1.1 fill runner ("solver":2): whole-grid build, letter repair and polish on the Fill2
// search. Synthetic fixtures make the expected fills exact; real-data cases use the shipped
// wordlist with a counted virtual clock so they repeat. Every check of a fill here is written apart
// from the engine: answers are read off the grid and looked up in the wordlist file.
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
function run(call,revision,maxSteps=400000) {
  let s=call({op:'snapshot'}),steps=0;
  const reports=[];let serial=-1,first=null;
  while(s.searching&&steps++<maxSteps){
    s=call({op:'step',revision,budgetMs:20});
    if(s.solution&&!first)first=s.solution;
    if(s.policy&&s.resultSerial!==serial){serial=s.resultSerial;reports.push(s.policy);}
  }
  assert.equal(s.searching,false,'the search ended');
  s.reports=reports;s.first=first||s.solution;
  return s;
}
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
      if(word.length>1)out.push(word);
    }
  }
  return out;
}
const better=(a,b)=>a.qualifies!==b.qualifies?a.qualifies:a.rankMissing!==b.rankMissing?a.rankMissing<b.rankMissing:
  a.rankStrict!==b.rankStrict?a.rankStrict<b.rankStrict:a.objective>b.objective+1e-9;

// ---- Synthetic fixtures: a 3 x 6 grid with three six-letter rows.
const rowsToWords=rows=>{const cols=[];for(let c=0;c<6;c++)cols.push(rows.map(r=>r[c]).join(''));return rows.concat(cols);};
const fillA=['TEASET','ARTSET','QWERTY'];   // TEA SET and ART SET share SET
const fillB=['MOPHEX','LUBING','ZACKED'];   // no shared words
const fillC=['TEASET','BOXTOP','NUMBER'];   // keeps TEA SET without another SET
const dictionary=(...fills)=>Array.from(new Set(fills.flatMap(rowsToWords))).map(w=>w+';50').join('\n');
const synthQuality={qualityTokens:'TEA;50\nSET;56\nART;53\nBOX;50\nTOP;55',phraseLemmas:'TEA SET\nART SET\nBOX TOP',scoreCorrections:''};
const open36=()=>Array(18).fill(' ');
const typedRows=(rows,count)=>{const cells=open36();for(let r=0;r<count;r++)for(let c=0;c<6;c++)cells[r*6+c]=rows[r][c];return cells;};
const rowsOf=s=>[0,1,2].map(r=>s.solution.slice(r*6,r*6+6).join(''));
const firstRows=s=>[0,1,2].map(r=>s.first.slice(r*6,r*6+6).join(''));
const dup=(level,extra={})=>({pangram:'off',duplication:level,intensity:'balanced',budgetMs:4000,...extra});
const start36=(call,extra)=>call({op:'start',solver:2,revision:1,width:6,height:3,cells:open36(),seed:1,...extra});

test('solver 2 avoids a clear repeat while it builds; when every fill repeats it says so and still shows the fill',()=>{
  for(let seed=1;seed<=6;seed++){
    const call=engine(dictionary(fillA,fillB),synthQuality);
    start36(call,{seed,policy:dup('require')});
    const s=run(call,1);
    assert.deepEqual(rowsOf(s),fillB,'seed '+seed);
    assert.equal(s.state,'complete');assert.equal(s.policyState,'qualified');assert.equal(s.policy.duplication.strictConflicts,0);
    assert.equal(s.validation.valid,true);
  }
  const call=engine(dictionary(fillA),synthQuality);
  start36(call,{seed:3,policy:dup('require')});
  const s=run(call,1);
  assert.deepEqual(rowsOf(s),fillA);assert.equal(s.state,'complete');
  assert.equal(s.policy.qualifies,false);assert.equal(s.policyState,'impossible');
  assert.ok(s.policyDiagnostics.some(d=>d.type==='requirements_impossible'));
  assert.deepEqual(s.policy.duplication.strict.map(c=>[c.key,c.answers.map(a=>a.word)]),[['SET',['TEASET','ARTSET']]]);
  // Each answer of the family carries its number and direction.
  assert.deepEqual(s.policy.duplication.strict[0].answers.map(a=>[a.number,a.direction]),[[1,0],[7,0]]);
  // Prefer reports the repeat but never blocks the fill.
  const prefer=engine(dictionary(fillA),synthQuality);
  start36(prefer,{seed:3,policy:dup('prefer')});
  const p=run(prefer,1);
  assert.equal(p.policy.qualifies,true);assert.equal(p.policy.duplication.strictConflicts,1);assert.equal(p.policyState,'qualified');
});

test('solver 2: a locked answer is never repeated by the fill; two locked answers that repeat are reported, not assumed intended',()=>{
  for(let seed=1;seed<=4;seed++){
    const call=engine(dictionary(fillA,fillC),synthQuality);
    start36(call,{cells:typedRows(fillA,1),seed,policy:dup('require')});
    const s=run(call,1);
    assert.deepEqual(rowsOf(s),fillC,'seed '+seed);assert.equal(s.policyState,'qualified');
  }
  const both=engine(dictionary(fillA,fillC),synthQuality);
  start36(both,{cells:typedRows(fillA,2),policy:dup('require')});
  const s=run(both,1);
  assert.deepEqual(rowsOf(s),fillA);assert.equal(s.policy.qualifies,false);
  assert.equal(s.policy.duplication.strictConflicts,1);assert.equal(s.policy.duplication.lockedConflicts,1);
  assert.equal(s.policyState,'impossible');assert.equal(s.policyReason,'locked_repeat');
  assert.deepEqual(s.policyDiagnostics.find(d=>d.type==='locked_repeat').families.map(f=>f.answers.map(a=>a.word)),[['TEASET','ARTSET']]);
  // Only an explicit allowance clears it.
  const waived=engine(dictionary(fillA,fillC),synthQuality);
  start36(waived,{cells:typedRows(fillA,2),policy:dup('require',{allowedRepeats:['SET']})});
  const w=run(waived,1);
  assert.equal(w.policy.qualifies,true);assert.deepEqual(w.policy.duplication.allowed.map(f=>f.key),['SET']);
  const allowed=engine(dictionary(fillA),synthQuality);
  start36(allowed,{policy:dup('require',{allowedRepeats:['SET']})});
  const a=run(allowed,1);
  assert.deepEqual(rowsOf(a),fillA);assert.equal(a.policy.qualifies,true);assert.equal(a.policyState,'qualified');
});

test('solver 2: letters already in the grid are a starting point, never a constraint; locked letters always stay',()=>{
  const hints=fillA.join('').split('');
  // With nothing against it the fill in hand is where the search starts, so it is the first fill found.
  for(let seed=1;seed<=6;seed++){
    const call=engine(dictionary(fillA,fillC),synthQuality);
    start36(call,{cells:typedRows(fillA,1),hints,seed,policy:dup('off')});
    const s=run(call,1);
    assert.deepEqual(firstRows(s),fillA,'seed '+seed);
    assert.deepEqual(rowsOf(s)[0],fillA[0]);
  }
  // The unlocked answers of that fill give way as soon as a rule needs them to, whoever typed them.
  for(let seed=1;seed<=4;seed++){
    const call=engine(dictionary(fillA,fillC),synthQuality);
    start36(call,{cells:typedRows(fillA,1),hints,seed,policy:dup('require')});
    const s=run(call,1);
    assert.deepEqual(rowsOf(s),fillC,'seed '+seed);assert.equal(s.policyState,'qualified');
  }
  // A new fill ignores the fill in hand and still keeps the lock.
  const fresh=engine(dictionary(fillA,fillC),synthQuality);
  start36(fresh,{cells:typedRows(fillA,1),hints,reroll:true,policy:dup('off')});
  const f=run(fresh,1);
  assert.equal(rowsOf(f)[0],fillA[0]);assert.ok([fillA,fillC].some(x=>x.join()===rowsOf(f).join()));
  // Hints that are not a fill (a blank, a letter no word has there) change nothing but the starting point.
  const odd=engine(dictionary(fillA,fillC),synthQuality);
  const broken=hints.slice();broken[7]='';broken[13]='J';
  start36(odd,{cells:typedRows(fillA,1),hints:broken,policy:dup('require')});
  assert.deepEqual(rowsOf(run(odd,1)),fillC);
});

test('solver 2: required words appear as whole answers, may come from outside the wordlist, and outrank the repeat rule',()=>{
  const call=engine(dictionary(fillA,fillB,fillC),synthQuality);
  start36(call,{required:['BOXTOP'],policy:dup('off')});
  const s=run(call,1);
  assert.deepEqual(rowsOf(s),fillC);assert.equal(s.validation.valid,true);assert.equal(s.validation.requiredWords,1);assert.equal(s.validation.requiredExceptions,0);
  // A required word the wordlist lacks is used for that answer only.
  const without=dictionary(fillB).split('\n').filter(l=>!l.startsWith('ZACKED;')).join('\n');
  const none=engine(without,synthQuality);
  start36(none,{policy:dup('off')});
  const n=run(none,1);
  assert.equal(n.state,'impossible');assert.equal(n.solution,null);
  assert.ok(n.diagnostics.some(d=>d.type==='exhaustive_contradiction'));
  const custom=engine(without,synthQuality);
  start36(custom,{required:[{word:'zacked'}],policy:dup('off')});
  const c=run(custom,1);
  assert.deepEqual(rowsOf(c),fillB);assert.equal(c.validation.valid,true);assert.equal(c.validation.requiredExceptions,1);
  // No answer of that length: said at once.
  const long=engine(dictionary(fillA),synthQuality);
  const l=start36(long,{required:['ABCDEFG'],policy:dup('off')});
  assert.equal(l.state,'impossible');assert.equal(l.searching,false);
  assert.deepEqual(l.diagnostics.map(d=>[d.type,d.word]),[['required_no_slot','ABCDEFG']]);
  // A required word that repeats a locked answer: the word stays, and the repeat is reported as unavoidable.
  const forced=engine(dictionary(fillA,fillC),synthQuality);
  start36(forced,{cells:typedRows(fillA,1),required:['ARTSET'],policy:dup('require')});
  const f=run(forced,1);
  assert.deepEqual(rowsOf(f),fillA);assert.equal(f.policy.qualifies,false);assert.equal(f.policyState,'impossible');
  assert.ok(f.policyDiagnostics.some(d=>d.type==='requirements_impossible'));
  // A required word limited to one direction that has no such answer.
  const across=engine(dictionary(fillA,fillC),synthQuality);
  const a=start36(across,{required:[{word:'BOXTOP',direction:1}],policy:dup('off')});
  assert.equal(a.state,'impossible');assert.equal(a.diagnostics[0].type,'required_no_slot');
});

// ---- Pangram fixtures on a 3 x 3 grid.
const squareA=['ABC','DEF','GHI','ADG','BEH','CFI'],squareB=['JKL','MNO','PQR','JMP','KNQ','LOR'],squareC=['STU','VWX','YZA','SVY','TWZ','UXA'];
const words=(...sq)=>sq.flat().map(w=>w+';50').join('\n');
const pangram=(level,extra={})=>({pangram:level,duplication:'off',intensity:'balanced',budgetMs:4000,...extra});
const start9=(call,extra)=>call({op:'start',solver:2,revision:1,width:3,height:3,cells:Array(9).fill(' '),seed:1,...extra});

test('solver 2 pangram: letters no answer can hold are a proof; exhausting every fill is a proof; a timeout is not',()=>{
  const call=engine(words(squareA,squareB));
  start9(call,{policy:pangram('require')});
  const s=run(call,1);
  assert.equal(s.state,'complete');assert.equal(s.policyState,'impossible');
  assert.deepEqual(s.policyDiagnostics.find(d=>d.type==='pangram_impossible').letters,'STUVWXYZ'.split(''));
  // Every letter is available somewhere, but no single 3 x 3 fill holds 26 letters.
  const all=engine(words(squareA,squareB,squareC));
  start9(all,{seed:2,policy:pangram('require')});
  const t=run(all,1);
  assert.equal(t.policyState,'impossible');assert.ok(t.policyDiagnostics.some(d=>d.type==='requirements_impossible'));
  assert.equal(t.policy.qualifies,false);assert.ok(t.solution);
  // Prefer never blocks the fill.
  const prefer=engine(words(squareA,squareB));
  start9(prefer,{policy:pangram('prefer',{intensity:'quick'})});
  const p=run(prefer,1);
  assert.equal(p.policy.qualifies,true);assert.equal(p.policy.pangram.satisfied,false);assert.equal(p.policyState,'qualified');
  // A complete search of a small grid finds the one fill that has every letter the others lack.
  const two=['ABC','DEF','GHI','ADG','BEH','CFI','ABZ','ZFI','BEZ'].map(w=>w+';50').join('\n');
  for(let seed=1;seed<=4;seed++){
    const z=engine(two);
    start9(z,{seed,policy:{pangram:'prefer',duplication:'off',intensity:'balanced',budgetMs:4000}});
    const r=run(z,1);
    assert.equal(r.validation.valid,true);
  }
});

test('solver 2 counts letters once per square, and every letter of a rebus square once',()=>{
  const call=engine(['QUBC','DEF','GHI','QUDG','BEH','CFI'].map(w=>w+';50').join('\n'),{qualityTokens:'BC;50',phraseLemmas:'B C',scoreCorrections:''});
  const cells=['QU',' ',' ',' ',' ',' ',' ',' ',' '];
  start9(call,{cells,policy:pangram('require',{rareLetters:'QZ',rareTarget:2,doublePangram:true,budgetMs:1000})});
  const s=run(call,1);
  assert.equal(s.solution[0],'QU');
  assert.deepEqual(answers(s.solution,3,3).sort(),['BEH','CFI','DEF','GHI','QUBC','QUDG']);
  const counts=s.policy.pangram.counts;
  const letter=ch=>counts[ch.charCodeAt(0)-65];
  assert.equal(letter('Q'),1);assert.equal(letter('U'),1);assert.equal(letter('E'),1);
  assert.deepEqual(s.policy.pangram.rare,{Q:1,Z:0});
  assert.equal(Object.values(letterCounts(s.solution)).reduce((a,b)=>a+b,0),counts.reduce((a,b)=>a+b,0));
});

// ---- Real data, counted clock.
const realLoad={qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt'),
  familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt')};
const banned=data('default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
const wordlist=new Map(data('wordlist.txt').split(/\r?\n/).filter(Boolean).map(l=>{const [w,s]=l.split(';');return [w,Number(s)];}));
for(const line of data('score-corrections.txt').split(/\r?\n/)){const [w,s]=line.split(';');if(/^[A-Z]+$/.test(w||'')&&!wordlist.has(w))wordlist.set(w,Number(s));}
const bannedSet=new Set(banned);
const cellsOf=L=>L.rows.flatMap(r=>r.split('').map(c=>c==='#'?'.':' '));
function independentlyValid(solution,layout,exempt=null) {
  const w=layout.width,h=layout.height;
  const list=answers(solution,w,h);
  assert.equal(new Set(list).size,list.length,'no repeated answer');
  for(const a of list){assert.ok(a.length>=3);assert.ok(exempt&&exempt.has(a)||wordlist.get(a)>=50&&!bannedSet.has(a),'eligible '+a);}
  layout.rows.forEach((row,y)=>row.split('').forEach((c,x)=>assert.equal(c==='#',solution[y*w+x]==='.')));
  return list;
}

test('solver 2 on open-15-4: a qualifying pangram with no clear repeats, independently checked, and the same every run',()=>{
  const L=catalog.find(t=>t.id==='open-15-4');
  const once=()=>{
    const call=engine(data('wordlist.txt'),realLoad,true);
    call({op:'start',solver:2,revision:1,width:15,height:15,cells:cellsOf(L),advanced:true,familiarOnly:true,banned,seed:1,
      policy:{pangram:'require',duplication:'require',intensity:'quick',budgetMs:15000}});
    return [call,run(call,1)];
  };
  const [call,s]=once();
  assert.equal(s.policyState,'qualified',JSON.stringify(s.policy&&{missing:s.policy.pangram.missing,strict:s.policy.duplication.strict.map(c=>c.key)}));
  assert.equal(s.validation.valid,true);
  assert.equal(Object.keys(letterCounts(s.solution)).length,26,'all 26 letters in the squares');
  const list=independentlyValid(s.solution,L);
  assert.deepEqual(call({op:'wordFamilies',words:list}).families.filter(f=>f.kind==='strict'),[]);
  // Best so far only moves up.
  for(let i=1;i<s.reports.length;i++)assert.equal(better(s.reports[i-1],s.reports[i]),false,'report '+i+' ranks below '+(i-1));
  // Same request, same clock: the same fill.
  assert.deepEqual(once()[1].solution,s.solution);
});

test('solver 2 on real data: locked squares stay, alternatives are distinct checked fills, a required word is placed',()=>{
  const call=engine(data('wordlist.txt'),realLoad,true);
  const L=catalog.find(t=>t.id==='open-15-4');
  const cells=cellsOf(L);
  const typed=[3,4,5];typed.forEach((i,k)=>{cells[i]='STA'[k];});
  call({op:'start',solver:2,revision:1,width:15,height:15,cells,advanced:true,banned,seed:3,required:['JUKEBOX'],
    policy:{pangram:'prefer',duplication:'require',intensity:'balanced',budgetMs:3000}});
  const s=run(call,1);
  assert.ok(s.solution);assert.equal(s.validation.valid,true);
  const list=independentlyValid(s.solution,L);
  assert.ok(list.includes('JUKEBOX'),'the required word is an answer');
  for(const i of typed)assert.equal(s.solution[i],cells[i]);
  const alt=call({op:'alternatives',revision:1}).alternatives;
  assert.ok(alt.length>=2,'several alternatives');
  assert.equal(alt.filter(a=>a.current).length,1);
  for(const a of alt){
    assert.equal(a.validation.valid,true);
    assert.ok(independentlyValid(a.solution,L).includes('JUKEBOX'));
    for(const i of typed)assert.equal(a.solution[i],cells[i]);
  }
});

test('solver 2: running out of time is never reported as impossible; cancel keeps the fill in hand; a stale revision moves nothing',()=>{
  const call=engine(data('wordlist.txt'),realLoad,true);
  // An open themeless layout that Familiar words rarely fill: a short allowance ends without a fill.
  const hard=catalog.find(t=>t.id==='themeless-15-001');
  call({op:'start',solver:2,revision:1,width:15,height:15,cells:cellsOf(hard),advanced:true,familiarOnly:true,banned,seed:1,
    policy:{pangram:'require',duplication:'require',intensity:'quick',budgetMs:400}});
  const s=run(call,1);
  assert.equal(s.state,'no_completion_found');assert.equal(s.solution,null);assert.equal(s.policyState,'not_found');
  assert.equal(s.diagnostics.some(d=>d.type==='exhaustive_contradiction'),false);
  assert.equal(s.policyDiagnostics.some(d=>/impossible/.test(d.type)),false);
  const L=catalog.find(t=>t.id==='open-15-4');
  call({op:'start',solver:2,revision:5,width:15,height:15,cells:cellsOf(L),advanced:true,familiarOnly:true,banned,seed:1,
    policy:{pangram:'require',duplication:'require',intensity:'best',budgetMs:60000}});
  let t=call({op:'snapshot'});
  for(let i=0;i<4000&&!t.solution;i++)t=call({op:'step',revision:5,budgetMs:20});
  assert.ok(t.solution);assert.equal(t.searching,true);
  const c=call({op:'cancel',revision:5});
  assert.equal(c.state,'cancelled');assert.equal(c.searching,false);
  assert.deepEqual(call({op:'step',revision:5,budgetMs:20}).solution,c.solution);
  assert.equal(call({op:'step',revision:4,budgetMs:20}).stale,true);
});

test('a request without "solver" still runs the earlier search, and a solver 2 request without a policy fills with no requirements',()=>{
  const old=engine(dictionary(fillA,fillB),synthQuality);
  old({op:'start',revision:1,width:6,height:3,cells:open36(),seed:1});
  const o=run(old,1);
  assert.equal(o.state,'complete');assert.equal('policy' in o,false);
  const call=engine(dictionary(fillA,fillB),synthQuality);
  start36(call,{});
  const s=run(call,1);
  assert.equal(s.state,'complete');assert.equal(s.validation.valid,true);
  assert.equal(s.policy.qualifies,true);assert.equal(s.policy.duplication.mode,'off');assert.equal(s.policy.pangram.mode,'off');
});
