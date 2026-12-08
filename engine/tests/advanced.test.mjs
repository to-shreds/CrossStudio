import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
const source=fs.readFileSync(new URL('../dist/crossword-engine.js',import.meta.url),'utf8');
const data=name=>fs.readFileSync(new URL('../../data/'+name,import.meta.url),'utf8');
const quality={qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt')};
function engine(words,load={}) {
  const ctx=vm.createContext({});vm.runInContext(source,ctx);
  const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));
  const loaded=call({op:'loadDictionary',text:words,...load});
  assert.equal(loaded.ok,true,loaded.error);
  return call;
}
function until(call,revision,maxMs=4000) {
  const start=Date.now();let s=call({op:'snapshot'});
  while(s.searching&&Date.now()-start<maxMs)s=call({op:'step',revision,budgetMs:10});
  return s;
}
// A 3 x 3 square and its transpose use the same six answers, so compare answer sets.
const rows=s=>{const across=[0,1,2].map(r=>s.solution.slice(r*3,r*3+3).join('')),down=[0,1,2].map(c=>[0,1,2].map(r=>s.solution[r*3+c]).join(''));return across.concat(down).sort();};
const set=words=>words.slice().sort();
const open=()=>Array(9).fill(' ');
// Two disjoint word squares: exactly two complete fills of an open 3 x 3 grid exist.
const squareA=['ABC','DEF','GHI','ADG','BEH','CFI'],squareB=['JKL','MNO','PQR','JMP','KNQ','LOR'];
const twoSquares=squareA.concat(squareB).map(w=>w+';50').join('\n');

test('without Advanced or ratings the 0.3.0 path and outputs are unchanged',()=>{
  for(let seed=1;seed<=6;seed++){
    const plain=engine(twoSquares),empty=engine(twoSquares);
    const a=until(plain,1,plain({op:'start',revision:1,width:3,height:3,cells:open(),seed})&&4000);
    const b=until(empty,1,empty({op:'start',revision:1,width:3,height:3,cells:open(),seed,advanced:false,ratings:{preferred:[],discouraged:[]}})&&4000);
    assert.deepEqual(a.solution,b.solution);assert.equal(a.state,b.state);
    assert.equal('advanced' in a,false);assert.equal('preferredAnswers' in a.validation,false);
  }
  const info=engine(twoSquares)({op:'dictionaryInfo'});
  assert.deepEqual(Object.keys(info).sort(),['eligibleEntries','entries','familiarEntries','ok']);
});

test('Excluded answers are never filled; Discouraged answers only when the grid needs them',()=>{
  for(let seed=1;seed<=6;seed++){
    let call=engine(twoSquares);
    call({op:'start',revision:1,width:3,height:3,cells:open(),seed,ratings:{discouraged:['ABC']}});
    let s=until(call,1);
    assert.equal(s.state,'complete');assert.deepEqual(rows(s),set(squareB));
    assert.equal(s.validation.discouraged===undefined,true);assert.equal(s.validation.discouragedAnswers,0);
    call=engine(twoSquares);
    call({op:'start',revision:1,width:3,height:3,cells:open(),seed,banned:['JKL'],ratings:{discouraged:['ABC']}});
    s=until(call,1);
    assert.equal(s.state,'complete','a Discouraged answer is still used when nothing else completes the grid');
    assert.deepEqual(rows(s),set(squareA));assert.equal(s.validation.discouragedAnswers,1);
    assert.ok(!s.solution.join('').includes('JKL'));
  }
});

test('Preferred answers are tried first and a banned word is never treated as preferred',()=>{
  for(let seed=1;seed<=6;seed++){
    const call=engine(twoSquares);
    // Preferred answers are tried first in every slot they fit, so the first witness is square B.
    const first=call({op:'start',revision:1,width:3,height:3,cells:open(),seed,ratings:{preferred:squareB}});
    let s=first.solution?first:call({op:'step',revision:1,budgetMs:50});
    while(!s.solution&&s.searching)s=call({op:'step',revision:1,budgetMs:50});
    assert.deepEqual(rows(s),set(squareB));assert.equal(s.validation.preferredAnswers,6);
    const banned=engine(twoSquares);
    banned({op:'start',revision:1,width:3,height:3,cells:open(),seed,banned:['MNO'],ratings:{preferred:['MNO']}});
    s=until(banned,1);assert.deepEqual(rows(s),set(squareA));assert.equal(s.validation.preferredAnswers||0,0);
  }
});

test('typed answers are never rated, counted or replaced, whatever their rating',()=>{
  const call=engine(twoSquares);
  const cells=open();cells[0]='A';cells[1]='B';cells[2]='C';
  call({op:'start',revision:1,width:3,height:3,cells,ratings:{discouraged:['ABC']}});
  const s=until(call,1);
  assert.equal(s.state,'complete');assert.deepEqual(rows(s),set(squareA));
  assert.equal(s.validation.discouragedAnswers,0,'the typed ABC is not an automatic answer');
  // A fully typed word outside the list is accepted, not flagged as a failure.
  const typed=engine(twoSquares);
  const own=['X','Y','Z','D','E','F','G','H','I'];
  const t=typed({op:'start',revision:1,width:3,height:3,cells:own});
  assert.notEqual(t.state,'invalid_grid');assert.equal(t.diagnostics.some(d=>/XYZ/.test(d.message||'')),false);
});

test('a previous fill with a Discouraged answer is only a repair hint',()=>{
  const call=engine(twoSquares);
  const warm=['A','B','C','D','E','F','G','H','I'];
  let s=call({op:'start',revision:1,width:3,height:3,cells:open(),warmSolution:warm});
  assert.equal(s.state,'filled','without ratings the checked previous fill is reused at once');
  s=call({op:'start',revision:2,width:3,height:3,cells:open(),warmSolution:warm,ratings:{discouraged:['GHI']}});
  assert.notEqual(s.state,'filled');
  s=until(call,2);assert.deepEqual(rows(s),set(squareB));
});

test('candidate lists mark ratings and put Preferred first and Discouraged last',()=>{
  const call=engine('ABC;50\nABD;60\nABE;55\nAXX;50\nBXX;50\nCXX;50\nDXX;50\nEXX;50\n');
  const cells=open();cells[0]='A';cells[1]='B';
  call({op:'start',revision:1,width:3,height:3,cells,ratings:{preferred:['ABE'],discouraged:['ABD']}});
  const list=call({op:'candidates',revision:1,cell:0,direction:0}).candidates.map(c=>[c.word,c.rating||'']);
  assert.deepEqual(list,[['ABE','preferred'],['ABC',''],['ABD','discouraged']]);
});

test('Advanced needs its quality data and never silently falls back',()=>{
  const call=engine(twoSquares);
  const r=call({op:'start',revision:1,width:3,height:3,cells:open(),advanced:true});
  assert.equal(r.ok,false);assert.match(r.error,/Advanced fill needs/);
  const loaded=call({op:'loadQuality',...quality});
  assert.equal(loaded.ok,true);assert.equal(loaded.corrections,214);
  const s=until(call,2,call({op:'start',revision:2,width:3,height:3,cells:open(),advanced:true})&&4000);
  assert.equal(s.advanced,true);assert.equal(s.state,'complete');
});

test('Advanced tries the best-scored answers first',()=>{
  // Square A uses everyday words; square B uses letter strings that no frequency source knows.
  const real=['SIR','ORE','NAP','SON','IRA','REP'],junk=['QXZ','JVK','WPF','QJW','XVP','ZKF'];
  const words=real.concat(junk).map(w=>w+';50').join('\n');
  for(let seed=1;seed<=8;seed++){
    const call=engine(words);call({op:'loadQuality',...quality});
    let s=call({op:'start',revision:1,width:3,height:3,cells:open(),seed,advanced:true});
    while(!s.solution&&s.searching)s=call({op:'step',revision:1,budgetMs:50});
    assert.deepEqual(rows(s),set(real),'seed '+seed);
    assert.ok(s.validation.minQuality>=40&&s.validation.averageQuality>=60);
  }
});

test('phrases run together are scored fairly and corrections join only Advanced',()=>{
  const familiar={familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt')};
  const call=engine('ICEDTEA;50\nONTHEGO;50\nHASOUT;50\nEPEE;50\n',familiar);
  const loaded=call({op:'loadQuality',...quality,...familiar});
  assert.ok(loaded.familiarCorrections>0&&loaded.familiarCorrections<=214);
  // One open row between two rows of blocks gives a single slot of the chosen length.
  const strip=n=>[].concat(Array(n).fill('.'),Array(n).fill(' '),Array(n).fill('.'));
  const list=(revision,n,extra)=>{const s=call({op:'start',revision,width:n,height:3,cells:strip(n),...extra});return [s,call({op:'candidates',revision,cell:n,direction:0}).candidates];};
  // PIECEOFCAKE scored 0 upstream; its corrected entry is eligible in Advanced only, in every profile.
  let [s,c]=list(1,11,{});
  assert.equal(s.eligibleEntries,4);assert.equal(c.length,0);
  [s,c]=list(2,11,{advanced:true});
  assert.ok(s.eligibleEntries>4);
  const cake=c.find(x=>x.word==='PIECEOFCAKE');
  assert.ok(cake,'PIECEOFCAKE is eligible in Advanced');assert.ok(cake.quality>=60,'quality '+cake.quality);
  [s,c]=list(3,11,{advanced:true,familiarOnly:true});
  assert.ok(c.some(x=>x.word==='PIECEOFCAKE'),'a familiar corrected phrase also joins the Familiar profile');
  [s,c]=list(4,7,{advanced:true});
  const seven=c,q=w=>seven.find(x=>x.word===w).quality;
  assert.ok(q('ONTHEGO')>=90&&q('ICEDTEA')>=45,'phrase scores '+q('ONTHEGO')+' '+q('ICEDTEA'));
  [s,c]=list(5,6,{advanced:true});
  assert.ok(c.find(x=>x.word==='HASOUT').quality<q('ONTHEGO'),'an unproven split ranks below a confirmed phrase');
});
