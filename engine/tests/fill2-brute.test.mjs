// The 1.1 fill solver against brute force. Every instance here is small enough to enumerate, so
// each answer the engine gives (a fill, "impossible", "the repeat rule cannot be met") is compared
// with the full list of fills, which engine/tests/support/brute.mjs produces without engine code.
// The first tests are the reproductions of three defects found by the December 2026 solver review;
// the random comparisons are that review's harness, kept as a regression suite.
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
import {slotsFor,seeded,brute,checkFill,show} from './support/brute.mjs';

const bundle=new vm.Script(fs.readFileSync(new URL('../dist/crossword-engine.js',import.meta.url),'utf8'));
const coreSource=fs.readFileSync(new URL('../src/fill2.js',import.meta.url),'utf8');

// The whole engine in a fresh context. rate: how many ms each Date.now() call advances the clock.
// Math.random is counted, because the engine must never use it.
function engine(words,load={},rate=1/8) {
  const ctx=vm.createContext({});
  vm.runInContext(`(()=>{const Real=Date;let calls=0;const now=()=>Math.floor(calls++*${Number(rate)});
    globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};
    const r=Math.random;let n=0;Math.random=()=>{n++;return r();};globalThis.__randomCalls=()=>n;})();`,ctx);
  bundle.runInContext(ctx);
  const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));
  call.randomCalls=()=>vm.runInContext('__randomCalls()',ctx);
  const loaded=call({op:'loadDictionary',text:words,...load});
  assert.equal(loaded.ok,true,loaded.error);
  return call;
}
function runToEnd(call,revision,maxSteps=300000) {
  let s=call({op:'snapshot'}),steps=0;
  while(s.searching&&steps++<maxSteps)s=call({op:'step',revision,budgetMs:20});
  return s;
}
// The search core alone. counted: a clock that advances 1 ms per call, so step(1) is time-sliced.
function core(counted=false) {
  const ctx=vm.createContext({});
  if(counted)vm.runInContext(`(()=>{const Real=Date;let calls=0;const now=()=>calls++;globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};})();`,ctx);
  vm.runInContext(coreSource+'\nglobalThis.Fill2=Fill2;',ctx);
  return ctx.Fill2;
}

test('a complete search does not skip a word because of the word tried before it (4 x 3, 24 fills)',()=>{
  // Every fill has MMMM as 1-Across. A word over A-F in 1-Across forces MMMM into rows 2 and 3,
  // which fails as a repeat. Before the fix that failed attempt left MMMM marked as used, so MMMM
  // itself was dropped as "a repeat" when its turn came, and the search claimed there was no fill.
  const A='ABCDEF',rows=[],cols=[];
  {const P=[];for(const a of A)for(const b of A)for(const c of A)for(const d of A)if(new Set([a,b,c,d]).size===4)P.push(a+b+c+d);rows.push(...P.slice(0,290));}
  rows.push('GJGJ','JGJG','HKHK','KHKH','ILIL','LILI');
  const pure=alpha=>{const out=[];for(const a of alpha)for(const b of alpha)for(const c of alpha)for(const d of alpha)out.push(a+b+c+d);return out;};
  rows.push(...pure('MNOPQRS'),...pure('TUVWXYZ'));
  for(const p of A)cols.push(p+'MM');
  for(const h of 'GHI')for(const g of 'MNOPQRS')for(const k of 'MNOPQRS')cols.push(h+g+k);
  for(const h of 'JKL')for(const g of 'TUVWXYZ')for(const k of 'TUVWXYZ')cols.push(h+g+k);
  cols.push('MNT','MOU','MPV','MQW');
  const all=rows.concat(cols),words=new Set(all),score=w=>w==='MMMM'?50:100;
  const W=4,H=3,cells=Array(12).fill(' ');
  assert.equal(brute(W,H,cells,words,{}).count,24,'the instance has 24 fills');
  const Fill2=core(),lex=new Fill2.Lexicon(all.map(w=>[w,score(w)])),slots=slotsFor(W,H,cells);
  for(let seed=1;seed<=20;seed++){
    const s=new Fill2.FillSearch(lex,W,H,cells,slots,{random:seeded(seed),complete:true});
    let guard=0;while(!s.completed&&guard++<100000)s.step(20);
    assert.ok(s.solution,'core, seed '+seed+': a fill is found, not a proof');
    assert.deepEqual(checkFill(s.solution,W,H,cells,words),[],'core, seed '+seed+': the fill is valid');
  }
  const text=all.map(w=>w+';'+score(w)).join('\n');
  for(let seed=1;seed<=20;seed++){
    const call=engine(text);
    call({op:'start',solver:2,revision:1,width:W,height:H,cells,seed,policy:{pangram:'off',duplication:'off',intensity:'quick',budgetMs:20000}});
    const s=runToEnd(call,1);
    assert.equal(s.state,'complete','public API, seed '+seed+': '+JSON.stringify(s.diagnostics));
    assert.deepEqual(checkFill(s.solution,W,H,cells,words),[],'public API, seed '+seed+': the fill is valid');
  }
});

test('the repeat rule is never called impossible while a fill without a repeat exists (6 x 3, two fills)',()=>{
  // TOPBOX / MMMMMM / CARBOX repeats BOX. TOPHAT / MMMMMM / CARPET repeats nothing. Before the fix
  // TOPHAT was skipped after TOPBOX (TOP was still marked as in use), the runner reported that
  // every fill repeats a word, and it could end on the fill with the repeat.
  const W=6,H=3,cells=Array(18).fill(' ');
  const list=['TOPBOX;100','TOPHAT;50','CARBOX;100','CARPET;50','MMMMMM;100','TMC','OMA','PMR','BMB','OMO','XMX','HMP','AME','TMT'].map(w=>w.includes(';')?w:w+';100');
  const words=new Set(list.map(l=>l.split(';')[0]));
  const quality={qualityTokens:'TOP;55\nBOX;50\nHAT;50\nCAR;50\nPET;50',phraseLemmas:'TOP BOX\nTOP HAT\nCAR BOX\nCAR PET',scoreCorrections:''};
  const fills=[];brute(W,H,cells,words,{onFill:s=>{fills.push(show(s,W));return false;}});
  assert.deepEqual(fills.sort(),['TOPBOX/MMMMMM/CARBOX','TOPHAT/MMMMMM/CARPET']);
  for(const pangram of ['prefer','off'])for(const seed of [1,2,3,4]){
    const call=engine(list.join('\n'),quality);
    call({op:'start',solver:2,revision:1,width:W,height:H,cells,seed,policy:{pangram,duplication:'require',intensity:'balanced',budgetMs:20000}});
    const s=runToEnd(call,1),label='pangram '+pangram+', seed '+seed;
    assert.equal(s.state,'complete',label);
    assert.equal(show(s.solution,W),'TOPHAT/MMMMMM/CARPET',label+': the fill without a repeat is the one shown');
    assert.equal(s.policy.duplication.strictConflicts,0,label);
    assert.equal(s.policyDiagnostics.some(d=>d.type==='requirements_impossible'),false,label+': the repeat rule is not called impossible');
  }
});

test('another dictionary loaded into the same engine replaces the words solver 2 searches with',()=>{
  const colsOf=r=>[0,1,2,3,4,5].map(c=>r.map(x=>x[c]).join(''));
  const dict=rows=>rows.concat(colsOf(rows)).map(w=>w+';50').join('\n');
  const A=['TEASET','ARTSET','QWERTY'],B=['MOPHEX','LUBING','ZACKED'];
  const W=6,H=3,open=Array(18).fill(' '),lockedM=open.slice();lockedM[0]='M';
  const policy={pangram:'off',duplication:'off',intensity:'quick',budgetMs:3000};
  const start=(call,cells,revision)=>{call({op:'start',solver:2,revision,width:W,height:H,cells,seed:1,policy});return runToEnd(call,revision);};
  const call=engine(dict(A));
  assert.equal(show(start(call,open,1).solution,W),'TEASET/ARTSET/QWERTY');
  assert.equal(call({op:'loadDictionary',text:dict(B)}).ok,true);
  const s1=start(call,open,2);
  assert.equal(s1.state,'complete');
  assert.equal(show(s1.solution,W),'MOPHEX/LUBING/ZACKED','the fill comes from the dictionary loaded last');
  assert.equal(s1.policyDiagnostics.some(d=>d.type==='invalid_result'),false);
  const s2=start(call,lockedM,3);
  assert.equal(s2.state,'complete','a letter locked from the new dictionary is not called impossible');
  assert.equal(show(s2.solution,W),'MOPHEX/LUBING/ZACKED');
});

test('a required word from outside the wordlist counts when a partly locked answer is checked for words',()=>{
  const rows=['MOPHEX','LUBING','ZACKED'],colsOf=r=>[0,1,2,3,4,5].map(c=>r.map(x=>x[c]).join(''));
  const listed=rows.concat(colsOf(rows)).filter(w=>w!=='ZACKED'),words=new Set(listed),text=listed.map(w=>w+';50').join('\n');
  const W=6,H=3;
  for(const [square,letter] of [[-1,''],[12,'Z'],[17,'D']]){
    const cells=Array(18).fill(' ');if(square>=0)cells[square]=letter;
    const call=engine(text);
    const first=call({op:'start',solver:2,revision:1,width:W,height:H,cells,seed:1,required:[{word:'ZACKED'}],policy:{pangram:'off',duplication:'off',intensity:'quick',budgetMs:5000}});
    assert.equal(first.state,'searching','locked '+(letter||'nothing')+': the request is not rejected before the search');
    const s=runToEnd(call,1);
    assert.equal(s.state,'complete','locked '+(letter||'nothing'));
    assert.equal(show(s.solution,W),'MOPHEX/LUBING/ZACKED');
    assert.deepEqual(checkFill(s.solution,W,H,cells,words,{custom:new Set(['ZACKED']),required:['ZACKED']}),[]);
  }
  // An answer that neither the list nor a required word fits is still reported at once.
  const cells=Array(18).fill(' ');cells[12]='Q';
  const call=engine(text);
  const first=call({op:'start',solver:2,revision:1,width:W,height:H,cells,seed:1,required:[{word:'ZACKED'}],policy:{pangram:'off',duplication:'off',intensity:'quick',budgetMs:5000}});
  assert.equal(first.state,'impossible');
  assert.equal(first.diagnostics.some(d=>d.type==='no_candidates'),true);
});

// Found on December 9, 2026 while the seeded builds were written: asking a search for letter homes
// a second time after its first propagation had failed read a root that was never made, and threw.
test('home ranking: a request whose first propagation fails has no homes, however often it is asked',()=>{
  const Fill2=core();
  // Row 1 is AB?, which only ABX fits; no word starts with X, so the third column has no word.
  // Every answer has words of its own: the contradiction appears only when the request is propagated.
  const w=3,h=3,cells='AB       '.split('');
  const lex=new Fill2.Lexicon([['ABX',50],['AAA',50],['BBB',50],['BAB',50],['ABA',50]]);
  const s=new Fill2.FillSearch(lex,w,h,cells,slotsFor(w,h,cells),{random:seeded(1)});
  assert.equal(!!s.infeasible,false,'one by one, the answers all have words');
  for(const letters of ['QZ','JX','QZ']){
    s.startHomes(letters);
    for(let guard=0;!s.homesDone&&guard<1000;guard++)s.stepHomes(5);
    assert.equal(s.homesDone,true);
    assert.equal(Array.from(s.homes.values()).every(list=>list.length===0),true,'no square is ranked');
  }
  // A request that can be filled: squares are ranked, and a letter is ranked once.
  const open='         '.split('');
  const lex2=new Fill2.Lexicon([['ABC',50],['BCA',50],['CAB',50],['AAA',50],['ACB',50],['BAC',50],['CBA',50]]);
  const t=new Fill2.FillSearch(lex2,w,h,open,slotsFor(w,h,open),{random:seeded(1)});
  t.startHomes('A');
  for(let guard=0;!t.homesDone&&guard<1000;guard++)t.stepHomes(5);
  assert.equal(t.homesDone,true);
  assert.equal(t.homes.get('A').length>0,true,'A has ranked squares');
  const first=JSON.stringify(t.homes.get('A'));
  t.startHomes('AB');
  for(let guard=0;!t.homesDone&&guard<1000;guard++)t.stepHomes(5);
  assert.equal(JSON.stringify(t.homes.get('A')),first,'the ranking of A is kept');
  assert.equal(t.homes.get('B').length>0,true,'B has ranked squares');
});

// ---- Random comparisons.
const CORE_TEMPLATES=[
  [5,5,'.   .|     |     |     |.   .'],[5,5,'..   |.    |     |    .|   ..'],[5,5,'   ..|    .|     |.    |..   '],
  [6,6,'.    .|      |      |      |      |.    .'],[7,5,'   .   |   .   |       |   .   |   .   '],[7,3,'   .   |   .   |   .   '],
  [3,3,'   |   |   '],[4,3,'    |    |    '],[4,4,'    |    |    |    '],[5,3,'     |     |     '],[3,5,'   |   |   |   |   '],[5,4,'     |     |     |     '],[4,5,'    |    |    |    |    '],[6,3,'      |      |      ']
];

// Area attempts run one after another on one grid and borrow their three large lookup tables from
// one object (option `tables`) instead of allocating them each time. Borrowing must change nothing:
// every search of a chain gives the fill, the proof and the counts it gives with tables of its own.
test('searches that borrow their lookup tables one after another behave exactly like searches with their own',()=>{
  const Fill2=core(true);
  const runSearch=(s,limit=30000)=>{let guard=0;while(!s.completed&&guard++<limit)s.step(1);return s.completed;};
  let chains=0,compared=0,solved=0,proved=0;
  for(let c=0;c<60;c++){
    const seed=500+c,rnd=seeded(seed*17+3);
    const t=CORE_TEMPLATES[Math.floor(rnd()*CORE_TEMPLATES.length)];
    const w=t[0],h=t[1],cells=t[2].split('|').join('').split('');
    const alphabet='ABCDEFGH'.slice(0,3+Math.floor(rnd()*4));
    const slots=slotsFor(w,h,cells),lengths=Array.from(new Set(slots.map(s=>s.cells.length)));
    const words=new Set();
    for(let p=0;p<2;p++){
      const g=cells.map(ch=>ch==='.'?'.':alphabet[Math.floor(rnd()*alphabet.length)]);
      for(const s of slots)words.add(s.cells.map(i=>g[i]).join(''));
    }
    for(const L of lengths){
      const target=Math.max(1,Math.min(400,Math.floor(Math.pow(alphabet.length,L)*(0.05+rnd()*0.3))));
      let n=0,guard=0;while(n<target&&guard++<target*4){let x='';for(let k=0;k<L;k++)x+=alphabet[Math.floor(rnd()*alphabet.length)];if(!words.has(x)){words.add(x);n++;}}
    }
    const list=Array.from(words),lex=new Fill2.Lexicon(list.map(x=>[x,Math.floor(rnd()*100)]));
    // A chain of different searches on the grid: ordinary and complete runs, a letter requirement,
    // a few squares fixed, words to avoid.
    const plans=[];
    for(let k=0;k<6;k++){
      const fixedCells=cells.slice();
      if(rnd()<0.5)for(let i=0;i<fixedCells.length;i++)if(fixedCells[i]===' '&&rnd()<0.15)fixedCells[i]=alphabet[Math.floor(rnd()*alphabet.length)];
      let need=0;if(rnd()<0.4)need|=1<<(alphabet.charCodeAt(Math.floor(rnd()*alphabet.length))-65);
      const avoid=rnd()<0.3?new Set(list.filter(()=>rnd()<0.05)):null;
      // An ordinary run proves nothing, so every second run of such a search is a complete one:
      // a grid without a fill then ends in a proof instead of running for ever.
      plans.push({cells:fixedCells,opts:{complete:rnd()<0.4,proofEvery:2,needLetters:need,wantLetters:rnd()<0.5?Fill2.ALL26:0,avoid,restartBase:5,scarce:rnd()<0.5?6:0},rs:seed*31+k});
    }
    const run=tables=>plans.map(p=>{
      const s=new Fill2.FillSearch(lex,w,h,p.cells,slotsFor(w,h,p.cells),{random:seeded(p.rs),...p.opts,...(tables?{tables}:{})});
      const done=runSearch(s);
      return {done,solution:s.solution?s.solution.join(''):null,proof:s.proof,exhausted:s.exhausted,nodes:s.nodes,backtracks:s.backtracks,restarts:s.restarts,visits:s.candidateVisits,work:s.work,borrowed:tables?s.ccVer===tables.ccVer&&s.res===tables.res:false};
    });
    const own=run(null),tables={},shared=run(tables);
    chains++;
    for(let k=0;k<plans.length;k++){
      compared++;
      assert.equal(shared[k].borrowed,true,'search '+k+' of chain '+seed+' uses the caller\'s tables');
      const a={...own[k]},b={...shared[k]};delete a.borrowed;delete b.borrowed;
      assert.deepEqual(b,a,'search '+k+' of chain '+seed+' ('+show(plans[k].cells,w)+')');
      if(a.solution)solved++;else if(a.proof)proved++;
    }
  }
  assert.equal(chains,60);
  assert.ok(solved>=40&&proved>=20,'the chains hold both fills and proofs ('+solved+' fills, '+proved+' proofs of '+compared+')');
  // Tables made for one grid are not used for a grid with other answers: they are made again.
  const lex=new Fill2.Lexicon(['AB','BA','AA','BB','ABA','BAB','AAA','BBB'].map(x=>[x,50]));
  const tables={},blank=n=>Array(n).fill(' ');
  const small=new Fill2.FillSearch(lex,2,2,blank(4),slotsFor(2,2,blank(4)),{random:seeded(1),complete:true,tables});
  const first=tables.ccVer;
  assert.equal(small.ccVer,first);
  const large=new Fill2.FillSearch(lex,3,3,blank(9),slotsFor(3,3,blank(9)),{random:seeded(1),complete:true,tables});
  assert.notEqual(tables.ccVer,first,'another grid gets tables of its own size');
  assert.equal(large.ccVer,tables.ccVer);
  assert.equal(large.ccVer.length,large.S*32*26);
  // And a later search starts above every version the one before it reached, so no stored count is taken for a current one.
  const again=new Fill2.FillSearch(lex,3,3,blank(9),slotsFor(3,3,blank(9)),{random:seeded(2),complete:true,tables});
  assert.equal(again.ccVer,large.ccVer);
  assert.ok(Math.min(...again.version)>Math.max(...large.version),'versions of a later search lie above those of the earlier one');
});

// A seed's square is chosen among the ranked squares by room and, more strongly, by what runs
// seeded there showed: the ranking entries carry a count that rises with each run that ended
// without a fill and falls when a run fills. The entries belong to the caller, so the count
// outlives one search.
test('seed squares: a run without a fill counts against its square, a fill counts for it, and the choice follows',()=>{
  const Fill2=core(true);
  const all=[];for(const a of 'ABC')for(const b of 'ABC')for(const c of 'ABC')all.push(a+b+c);
  const blank=n=>Array(n).fill(' ');
  // 1. The weights: equal room and equal counts give equal weights; each failed run multiplies a
  // square's weight by 0.2, a fill (count -2) raises it, and 1.5 bits less room cost a factor e.
  {
    const lex=new Fill2.Lexicon(all.map(x=>[x,50])),cells=blank(9),slots=slotsFor(3,3,cells);
    const homes=new Map([['C',[[0,-10,0],[4,-10,0],[8,-11.5,0]]]]);
    const s=new Fill2.FillSearch(lex,3,3,cells,slots,{random:seeded(1),seedLetters:'C',homes});
    assert.equal(s.prepareRoot(),true);
    const weights=()=>new Map(s.seedOptions('C',[]).map(o=>[o[0],o[1]]));
    let w=weights();
    assert.equal(w.get(0),w.get(4));
    assert.ok(Math.abs(w.get(8)/w.get(0)-Math.exp(-1))<1e-9,'1.5 bits less room: 1/e');
    homes.get('C')[0][2]=2;homes.get('C')[1][2]=-2;
    w=weights();
    assert.ok(Math.abs(w.get(0)/w.get(4)-Math.pow(0.2,4))<1e-12,'two failed runs against one fill');
    // A square near an earlier seed is still nearly ruled out.
    assert.ok(s.seedOptions('C',[1]).find(o=>o[0]===0)[1]<w.get(0)*0.01);
  }
  // 2. A fill: the square the seed stood in gains (count -2), and the fill has the letter there.
  {
    const lex=new Fill2.Lexicon(all.map(x=>[x,50])),cells=blank(9),slots=slotsFor(3,3,cells);
    const entry=[4,-10,0],homes=new Map([['C',[entry]]]);
    const s=new Fill2.FillSearch(lex,3,3,cells,slots,{random:seeded(3),seedLetters:'C',homes,wantLetters:1<<2});
    let guard=0;while(!s.completed&&guard++<20000)s.step(1);
    assert.ok(s.solution,'the open 3 x 3 grid fills');
    assert.equal(s.solution[4],'C');
    assert.ok(entry[2]<0,'the square that led to a fill is preferred afterwards (count '+entry[2]+')');
  }
  // 3. Runs that cannot fill (every 2 x 2 fill of these four words repeats a word): each run that
  // ends counts against the square its seed stood in, within the bound, and the count stays in
  // the caller's entries for the next search, which therefore starts with the other square more often.
  {
    const lex=new Fill2.Lexicon(['AB','BA','AA','BB'].map(x=>[x,50])),cells=blank(4),slots=slotsFor(2,2,cells);
    const homes=new Map([['A',[[0,-5,0],[3,-5,0]]]]);
    const s=new Fill2.FillSearch(lex,2,2,cells,slots,{random:seeded(5),seedLetters:'A',homes,wantLetters:1});
    for(let k=0;k<400;k++)s.step(1);
    assert.equal(s.solution,null);
    assert.ok(s.restarts>=4,'the search restarted ('+s.restarts+' times)');
    const counts=homes.get('A').map(e=>e[2]);
    assert.ok(counts[0]>0&&counts[1]>0,'both squares were tried and counted: '+counts);
    assert.ok(counts[0]<=12&&counts[1]<=12,'counts are bounded: '+counts);
    assert.ok(counts[0]+counts[1]>=Math.min(s.restarts,8),'every ended run was counted ('+counts+' for '+s.restarts+' restarts)');
    // The counts steer the next search of the same request.
    homes.get('A')[0][2]=6;homes.get('A')[1][2]=0;
    const t=new Fill2.FillSearch(lex,2,2,cells,slots,{random:seeded(6),seedLetters:'A',homes});
    assert.equal(t.prepareRoot(),true);
    const w=new Map(t.seedOptions('A',[]).map(o=>[o[0],o[1]]));
    assert.ok(w.get(3)>w.get(0)*1000);
  }
});

test('search core against brute force: letter requirement, repeat families, accept filter, required words, interleaved searches',()=>{
  const Fill2=core(true);
  const failures=[],counts={cases:0,skipped:0};
  const bump=k=>{counts[k]=(counts[k]||0)+1;};
  const fail=(msg,info)=>{if(failures.length<8)failures.push(msg+' '+JSON.stringify(info));else failures.push(msg);};
  const runSearch=(s,budget=1,limit=400000)=>{let guard=0;while(!s.completed&&guard++<limit)s.step(budget);return s.completed;};
  for(let c=0;c<240;c++){
    const seed=1+c,rnd=seeded(seed*13+5);
    const t=CORE_TEMPLATES[Math.floor(rnd()*CORE_TEMPLATES.length)];
    const w=t[0],h=t[1],cells=t[2].split('|').join('').split('');
    const alphabet='ABCDEFGH'.slice(0,2+Math.floor(rnd()*5));
    const lengths=Array.from(new Set(slotsFor(w,h,cells).map(s=>s.cells.length)));
    const words=new Set();
    // Plant 0 to 2 fills so that instances with few fills are common, then add noise words.
    const plants=Math.floor(rnd()*3);
    for(let p=0;p<plants;p++){
      const g=cells.map(ch=>ch==='.'?'.':alphabet[Math.floor(rnd()*alphabet.length)]);
      for(const s of slotsFor(w,h,cells))words.add(s.cells.map(i=>g[i]).join(''));
    }
    for(const L of lengths){
      const total=Math.pow(alphabet.length,L);
      const target=Math.max(1,Math.min(260,Math.floor(total*[0.03,0.08,0.2,0.4][Math.floor(rnd()*4)]*(0.5+rnd()))));
      let n=0,guard=0;while(n<target&&guard++<target*4){let x='';for(let k=0;k<L;k++)x+=alphabet[Math.floor(rnd()*alphabet.length)];if(!words.has(x)){words.add(x);n++;}}
    }
    const lockShare=rnd()<0.5?0:rnd()*0.35;
    for(let i=0;i<cells.length;i++)if(cells[i]===' '&&rnd()<lockShare)cells[i]=alphabet[Math.floor(rnd()*alphabet.length)];
    const slots=slotsFor(w,h,cells),list=Array.from(words);
    const lockedSlot=slots.map(s=>s.cells.every(i=>cells[i]!==' '));
    // Two entirely locked answers that are the same word: the adapter rejects the grid before any search.
    {const lockedWords=slots.filter((s,a)=>lockedSlot[a]).map(s=>s.cells.map(i=>cells[i]).join(''));if(new Set(lockedWords).size!==lockedWords.length){counts.skipped++;continue;}}
    const fills=[];
    const all=brute(w,h,cells,words,{limitNodes:300000,onFill:(g,answers)=>{fills.push({g,answers});return fills.length>3000;}});
    if(all.overflow||all.stopped){counts.skipped++;continue;}
    counts.cases++;
    const lex=new Fill2.Lexicon(list.map(x=>[x,Math.floor(rnd()*100)]));
    const info={seed,w,h,grid:show(cells,w),words:list.length,fills:fills.length};
    const mk=(opts,rs)=>new Fill2.FillSearch(lex,w,h,cells,slots,{random:seeded(rs),...opts});
    // a. letter requirement
    {
      let need=0;const pick=1+Math.floor(rnd()*3);
      for(let k=0;k<pick;k++)need|=1<<(rnd()<0.1?25:alphabet.charCodeAt(Math.floor(rnd()*alphabet.length))-65);
      const has=g=>{let m=0;for(const tok of g)if(tok!=='.')for(const ch of tok)m|=1<<(ch.charCodeAt(0)-65);return (m&need)===need;};
      const truth=fills.some(f=>has(f.g));
      const s=mk({complete:true,needLetters:need},seed+1);
      if(!runSearch(s))bump('need unfinished');
      else if(s.solution){bump('need fill');if(checkFill(s.solution,w,h,cells,words).length||!has(s.solution))fail('needLetters: invalid fill',{...info,need,solution:show(s.solution,w)});}
      else{bump('need proof');if(truth)fail('needLetters: proof but a fill with the letters exists',{...info,need});}
    }
    // b. repeat-family rule: family key = first two letters; some keys and words allowed
    {
      const allowed=new Set();
      if(rnd()<0.4)for(const x of list)if(rnd()<0.05)allowed.add(x);
      if(rnd()<0.4)for(const x of list)if(rnd()<0.05)allowed.add(x.slice(0,2));
      const keysOf=x=>[x,x.slice(0,2)];
      const okFill=f=>{
        for(let a=0;a<slots.length;a++){
          if(lockedSlot[a])continue;
          const x=f.answers[a];if(allowed.has(x))continue;
          for(const k of keysOf(x)){
            if(allowed.has(k))continue;
            for(let b=0;b<slots.length;b++){if(b===a)continue;const y=f.answers[b];if(allowed.has(y))continue;if(keysOf(y).includes(k))return false;}
          }
        }
        return true;
      };
      const truth=fills.some(okFill);
      const s=mk({complete:true,keysOf,allowed},seed+2);
      if(!runSearch(s))bump('keys unfinished');
      else if(s.solution){bump('keys fill');const answers=slots.map(sl=>sl.cells.map(i=>s.solution[i]).join(''));if(checkFill(s.solution,w,h,cells,words).length||!okFill({answers}))fail('keysOf: invalid fill',{...info,solution:show(s.solution,w)});}
      else{bump('keys proof');if(truth)fail('keysOf: proof but a fill without a family repeat exists',info);}
      // The same rule in an ordinary search that turns complete every second run.
      const o=mk({keysOf,allowed,proofEvery:2,restartBase:2,phase:2},seed+3);
      if(!runSearch(o,1,60000))bump('keys ordinary unfinished');
      else if(o.solution){bump('keys ordinary fill');const answers=slots.map(sl=>sl.cells.map(i=>o.solution[i]).join(''));if(checkFill(o.solution,w,h,cells,words).length||!okFill({answers}))fail('keysOf ordinary: invalid fill',{...info,solution:show(o.solution,w)});}
      else{bump('keys ordinary proof');if(truth)fail('keysOf ordinary: proof but a fill without a family repeat exists',{...info,restarts:o.restarts});}
    }
    // c. accept filter
    {
      const pred=g=>{let n=0;for(let i=0;i<g.length;i++)if(g[i]!=='.')n+=g[i].charCodeAt(0)*(i+1);return n%3===seed%3;};
      const truth=fills.some(f=>pred(f.g));
      const s=mk({complete:true,accept:sol=>pred(sol)},seed+4);
      if(!runSearch(s))bump('accept unfinished');
      else if(s.solution){bump('accept fill');if(checkFill(s.solution,w,h,cells,words).length||!pred(s.solution))fail('accept: invalid fill',info);}
      else{bump('accept proof');if(truth)fail('accept: proof but an accepted fill exists',info);}
    }
    // d. three searches interleaved on one random generator: required words, ordinary, region proof
    {
      const required=[];
      const n=1+Math.floor(rnd()*2);
      for(let k=0;k<n;k++){const word=list[Math.floor(rnd()*list.length)];if(!required.some(r=>r.word===word))required.push({word,slots:slots.filter(sl=>sl.expandedLength===word.length).map(sl=>sl.index)});}
      const req=required.map(r=>r.word);
      const truthReq=fills.some(f=>req.every(r=>f.answers.includes(r)));
      const shared=seeded(seed+9);
      const A=new Fill2.FillSearch(lex,w,h,cells,slots,{random:shared,complete:true,required});
      const B=new Fill2.FillSearch(lex,w,h,cells,slots,{random:shared,proofEvery:3,restartBase:3,phase:2,required});
      const C=new Fill2.FillSearch(lex,w,h,cells,slots,{random:shared});
      C.startRegion(slots.map(sl=>sl.index).filter(()=>rnd()<0.6));
      let guard=0;
      while((!A.completed||!B.completed||!C.regionDone)&&guard++<300000){if(!A.completed)A.step(1);if(!B.completed)B.step(1);if(!C.regionDone)C.stepRegion(1);}
      for(const [name,s] of [['interleaved complete',A],['interleaved ordinary',B]]){
        if(!s.completed){bump(name+' unfinished');continue;}
        if(s.solution){bump(name+' fill');if(checkFill(s.solution,w,h,cells,words,{required:req}).length)fail(name+': invalid fill',{...info,req,solution:show(s.solution,w)});if(!truthReq)fail(name+': fill found but brute force has none',{...info,req});}
        else{bump(name+' proof');if(truthReq)fail(name+': proof but a fill with the required words exists',{...info,req});}
      }
      if(!C.regionDone)bump('region unfinished');
      else if(C.regionProof){bump('region proof');if(fills.length)fail('region: proof but a fill exists',info);}
      else bump('region open');
    }
  }
  assert.deepEqual(failures,[],JSON.stringify(counts));
  // The comparison is only worth something if both outcomes occur often and searches finish.
  assert.ok(counts.cases>=120,JSON.stringify(counts));
  for(const k of ['need fill','need proof','keys fill','keys proof','keys ordinary fill','keys ordinary proof','accept fill','accept proof','interleaved complete fill','interleaved complete proof','region proof','region open'])assert.ok(counts[k]>=10,k+' '+JSON.stringify(counts));
  for(const k of Object.keys(counts))assert.ok(!/unfinished/.test(k),k+' '+JSON.stringify(counts));
});

const API_TEMPLATES=[
  [3,3,'   |   |   '],[4,3,'    |    |    '],[4,4,'    |    |    |    '],[5,3,'     |     |     '],[3,5,'   |   |   |   |   '],[5,4,'     |     |     |     '],
  [6,3,'      |      |      '],[5,5,'.   .|     |     |     |.   .'],[5,5,'..   |.    |     |    .|   ..'],[5,5,'     |     |     |     |     '],
  [11,4,'           |           |           |           '],[12,3,'            |            |            '],[9,3,'         |         |         '],
  [6,6,'.    .|      |      |      |      |.    .'],[7,6,'...    |...    |       |       |    ...|    ...'],[8,5,'...     |        |        |        |     ...'],
  [7,7,'...   .|...    |       |       |       |    ...|.   ...'],[13,3,'             |             |             ']
];

// Random requests through the public API: locks, a rebus square, required words (listed or custom,
// with and without a direction limit, placeable or not), hints (a real fill, random letters,
// garbage), reroll, policies, and clocks of different speeds so the plain, complete and prove
// racers all start on small grids. dup: a four-letter alphabet with the repeat rule on.
function apiComparison(cases,dup) {
  const failures=[],counts={cases:0,skipped:0};
  const bump=k=>{counts[k]=(counts[k]||0)+1;};
  const fail=(msg,info)=>{if(failures.length<8)failures.push(msg+' '+JSON.stringify(info));else failures.push(msg);};
  const quality={qualityTokens:'AAA;50',phraseLemmas:'AAA AAA',scoreCorrections:''};
  for(let c=0;c<cases;c++){
    const seed=1+c,rnd=seeded(seed*17+11);
    const t=API_TEMPLATES[Math.floor(rnd()*API_TEMPLATES.length)];
    const w=t[0],h=t[1],cells=t[2].split('|').join('').split('');
    const alphabet=(dup?'ADES':'ABCDEFGH').slice(0,dup?4:2+Math.floor(rnd()*5));
    const base=slotsFor(w,h,cells);
    const lengths=Array.from(new Set(base.map(s=>s.cells.length)));
    const words=new Set();
    const plants=Math.floor(rnd()*3);let planted=null;
    for(let p=0;p<plants;p++){
      const g=cells.map(ch=>ch==='.'?'.':alphabet[Math.floor(rnd()*alphabet.length)]);
      for(const s of base)words.add(s.cells.map(i=>g[i]).join(''));
      planted=g;
    }
    for(const L of lengths){
      const total=Math.pow(alphabet.length,L);
      const target=Math.max(1,Math.min(220,Math.floor(total*[0.02,0.06,0.15,0.35][Math.floor(rnd()*4)]*(0.5+rnd()))));
      let n=0,guard=0;while(n<target&&guard++<target*4){let x='';for(let k=0;k<L;k++)x+=alphabet[Math.floor(rnd()*alphabet.length)];if(!words.has(x)){words.add(x);n++;}}
    }
    // Locks: single letters, sometimes taken from the planted fill; now and then one rebus square.
    const lockShare=rnd()<0.45?0:rnd()*0.3;
    for(let i=0;i<cells.length;i++)if(cells[i]===' '&&rnd()<lockShare)cells[i]=planted&&rnd()<0.7?planted[i]:alphabet[Math.floor(rnd()*alphabet.length)];
    if(rnd()<0.12){
      const open=cells.map((ch,i)=>ch===' '?i:-1).filter(i=>i>=0);
      if(open.length){
        const i=open[Math.floor(rnd()*open.length)];cells[i]=alphabet[Math.floor(rnd()*alphabet.length)]+alphabet[Math.floor(rnd()*alphabet.length)];
        // words that can run through the rebus square
        for(const s of slotsFor(w,h,cells))if(s.cells.includes(i)){for(let k=0;k<6;k++){let x='';for(let p=0;p<s.cells.length;p++)x+=s.cells[p]===i?cells[i]:alphabet[Math.floor(rnd()*alphabet.length)];words.add(x);}}
      }
    }
    const slots=slotsFor(w,h,cells);
    if(slots.some(s=>s.expandedLength>21))continue;
    const lockedSlot=slots.map(s=>s.cells.every(i=>cells[i]!==' '));
    {const lw=slots.filter((s,a)=>lockedSlot[a]).map(s=>s.pattern);if(new Set(lw).size!==lw.length){counts.skipped++;continue;}}
    const list=Array.from(words).filter(x=>x.length>=3&&x.length<=21);
    const wordSet=new Set(list);
    const required=[],custom=new Set(),requiredSlots=new Map();
    if(rnd()<0.45){
      const n=1+Math.floor(rnd()*2);
      for(let k=0;k<n;k++){
        let word;
        const s=slots[Math.floor(rnd()*slots.length)];
        if(rnd()<0.3){word='';for(let p=0;p<s.expandedLength;p++)word+=alphabet[Math.floor(rnd()*alphabet.length)];}
        else{const pool=list.filter(x=>x.length===s.expandedLength);if(!pool.length)continue;word=pool[Math.floor(rnd()*pool.length)];}
        if(required.some(r=>r.word===word))continue;
        const item={word};
        if(rnd()<0.3)item.direction=rnd()<0.5?0:1;
        required.push(item);
        if(!wordSet.has(word))custom.add(word);
        requiredSlots.set(word,new Set(slots.filter(x=>x.expandedLength===word.length&&(item.direction===undefined||x.direction===item.direction)).map(x=>x.index)));
      }
    }
    const reqWords=required.map(r=>r.word);
    // Truth: every fill (bounded), under the strict reading of the limits and under the loose one.
    const fills=[];
    const all=brute(w,h,cells,wordSet,{custom,limitNodes:150000,onFill:(g,answers)=>{fills.push({g,answers});return fills.length>800;}});
    if(all.overflow||all.stopped){counts.skipped++;continue;}
    const strictOK=f=>reqWords.every(r=>f.answers.some((x,a)=>x===r&&(requiredSlots.get(r).has(a)||lockedSlot[a])));
    const looseOK=f=>reqWords.every(r=>f.answers.includes(r));
    const anyStrict=fills.some(strictOK),anyLoose=fills.some(looseOK);
    let hints=null;const hintKind=Math.floor(rnd()*4);
    if(hintKind===1&&fills.length)hints=fills[Math.floor(rnd()*fills.length)].g.slice();
    else if(hintKind===2)hints=cells.map(ch=>ch==='.'?'.':alphabet[Math.floor(rnd()*alphabet.length)]);
    else if(hintKind===3)hints=cells.map(ch=>ch==='.'?'.':rnd()<0.3?'':rnd()<0.5?'J':alphabet[Math.floor(rnd()*alphabet.length)]);
    const pangram=['off','off','prefer','require'][Math.floor(rnd()*4)];
    const duplication=dup?['prefer','require','require'][Math.floor(rnd()*3)]:'off';
    const policy={pangram,duplication,intensity:['quick','balanced'][Math.floor(rnd()*2)],budgetMs:[3000,20000,600000][Math.floor(rnd()*3)]};
    const rate=[1/8,1,8][Math.floor(rnd()*3)];
    const request={solver:2,revision:1,width:w,height:h,cells,seed,policy,...(required.length?{required}:{}),...(hints?{hints}:{}),...(rnd()<0.2?{reroll:true}:{})};
    const info={seed,w,h,grid:show(cells,w),words:list.length,fills:fills.length,required,policy,rate,hintKind};
    const call=engine(list.map(x=>x+';'+(50+Math.floor(rnd()*50))).join('\n'),dup?quality:{},rate);
    const first=call({op:'start',...request});
    if(first.ok===false){fail('start error: '+first.error,info);continue;}
    const s=runToEnd(call,1);
    counts.cases++;
    if(s.searching){fail('still searching after 300000 steps',info);continue;}
    bump('state '+s.state);
    if(s.state==='impossible'){
      if(s.solution)fail('impossible with a solution',info);
      if(anyStrict)fail('impossible but a fill exists',{...info,diagnostics:s.diagnostics,example:show(fills.find(strictOK).g,w)});
      else if(anyLoose)bump('impossible; a fill exists only outside the direction limit');
    }else if(s.state==='complete'){
      const f=checkFill(s.solution,w,h,cells,wordSet,{custom,required:reqWords});
      if(f.length)fail('invalid fill returned',{...info,failures:f,solution:show(s.solution,w)});
      else{
        const answers=slots.map(sl=>sl.cells.map(i=>s.solution[i]).join(''));
        if(!strictOK({answers}))fail('fill ignores a required word direction limit',{...info,solution:show(s.solution,w)});
      }
      if(!s.validation||!s.validation.valid)fail('complete without a valid validation',info);
      if(s.policyState==='impossible'){
        bump('policy impossible');
        // Judge every brute-force fill with the engine's own report.
        let better=null;
        for(const fl of fills){if(!looseOK(fl))continue;const r=call({op:'policyReport',policy,solution:fl.g});if(r.ok&&r.policy.qualifies){better=fl;break;}}
        if(better)fail('policy proof but a qualifying fill exists',{...info,shown:show(s.solution,w),qualifying:show(better.g,w),policyDiagnostics:s.policyDiagnostics.map(d=>d.type+(d.cause?'/'+d.cause:''))});
      }else if(s.policyDiagnostics.some(d=>d.type==='requirements_impossible')&&s.policy.qualifies)fail('qualified fill shown together with a requirements_impossible diagnostic',{...info,shown:show(s.solution,w)});
      const letters=s.policyDiagnostics.find(d=>d.type==='pangram_impossible');
      if(letters){const used=new Set();for(const fl of fills)for(const tok of fl.g)if(tok!=='.')for(const ch of tok)used.add(ch);const wrong=letters.letters.filter(L=>used.has(L));if(wrong.length)fail('pangram_impossible names a letter some fill holds',{...info,wrong});}
      if(s.policy.qualifies!==true&&s.policyState==='qualified')fail('qualified without qualifies',info);
    }else if(s.state==='no_completion_found'){
      if(anyStrict)bump('no_completion_found although a fill exists');
    }else fail('unexpected state '+s.state,info);
    if(s.policyDiagnostics&&s.policyDiagnostics.some(d=>d.type==='invalid_result'))fail('a search result failed validation',{...info,state:s.state});
    if(call.randomCalls()>0)fail('Math.random was called '+call.randomCalls()+' times',info);
  }
  return {failures,counts};
}

test('public API against brute force: every fill is valid and every "impossible" is true',()=>{
  const {failures,counts}=apiComparison(220,false);
  assert.deepEqual(failures,[],JSON.stringify(counts));
  assert.ok(counts.cases>=110&&counts['state impossible']>=40&&counts['state complete']>=25,JSON.stringify(counts));
});

test('public API against brute force with the repeat rule on: no false "every fill repeats"',()=>{
  const {failures,counts}=apiComparison(120,true);
  assert.deepEqual(failures,[],JSON.stringify(counts));
  assert.ok(counts.cases>=50,JSON.stringify(counts));
});
