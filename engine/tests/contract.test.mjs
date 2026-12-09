// CrossStudio 1.1 engine contract (engine/API.md, "1.1 additions"): what a caller can rely on
// from a "solver":2 request and from the operations around it. Each test names the rule it pins.
// Synthetic word lists make the expected results exact and small enough to check by hand or by
// brute force in this file; the counted clock makes every time slice repeat. The last tests use
// the shipped word list. Where a test claims something about a fill, the fill is checked here,
// apart from the engine.
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
const source=fs.readFileSync(new URL('../dist/crossword-engine.js',import.meta.url),'utf8');
const data=name=>fs.readFileSync(new URL('../../data/'+name,import.meta.url),'utf8');

function engine(words,load={},virtual=true) {
  const ctx=vm.createContext({});
  // Counted clock: every Date.now() call advances time, so time-sliced searches repeat exactly.
  if(virtual)vm.runInContext(`(()=>{const Real=Date;let calls=0;const now=()=>Math.floor(calls++/8);
    globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};})();`,ctx);
  vm.runInContext(source,ctx);
  const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));
  const loaded=call({op:'loadDictionary',text:words,...load});
  assert.equal(loaded.ok,true,loaded.error);
  call.loaded=loaded;
  return call;
}
function run(call,revision,maxSteps=400000) {
  let s=call({op:'snapshot'}),steps=0;
  while(s.searching&&steps++<maxSteps)s=call({op:'step',revision,budgetMs:20});
  assert.equal(s.searching,false,'the search ended');
  return s;
}
// The Across and Down answers of a grid, read off its squares.
function answersOf(solution,width) {
  const height=solution.length/width,out=[];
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
const list=(words,score=50)=>words.map(w=>w+';'+score).join('\n');
const keys=o=>Object.keys(o).sort();
// A reply without the one field that is a clock reading.
const timeless=reply=>{const copy={...reply};delete copy.elapsedMs;return copy;};
const off={pangram:'off',duplication:'off',intensity:'quick',budgetMs:8000};
const dup=(level,extra={})=>({pangram:'off',duplication:level,intensity:'quick',budgetMs:4000,...extra});

// ---- Fixture 1: 3 x 3 letter squares. Each list fills the open grid in exactly two ways (the
// square and its transpose), and words of different lists share no letter, so they never mix.
const squareA=['ABC','DEF','GHI','ADG','BEH','CFI'],squareB=['JKL','MNO','PQR','JMP','KNQ','LOR'];
const open9=()=>Array(9).fill(' ');
const fillOfA='ABCDEFGHI'.split(''),fillOfB='JKLMNOPQR'.split('');
// A at score 60 and B at score 40: the default minimum (50) admits A only, a minimum of 30 both.
// XYZ exists only as a score correction, so only an Advanced list has it.
const world=list(squareA,60)+'\n'+list(squareB,40);
// (The quality model needs one phrase lemma to load; this one names no word of the lists.)
const worldLoad={familiarText:squareB.join('\n'),qualityTokens:'ABC;50\nDEF;45\nJKL;40',phraseLemmas:'QQ QQ',scoreCorrections:'XYZ;70'};

// ---- Fixture 2: "block and stem", a 5 x 10 grid. Rows 0 to 2 are five squares wide (the block);
// rows 3 to 9 keep only columns 1 to 3 (the stem). Fifteen answers: three of five letters, nine of
// three letters (columns 0 and 4 of the block, and the seven stem rows), three of ten letters.
// Words use A and B in the block; the stem rows all hold a C, so they never serve as block columns.
const stemCells=()=>{const cells=[];for(let y=0;y<10;y++)for(let x=0;x<5;x++)cells.push(y<3||(x>=1&&x<=3)?' ':'.');return cells;};
const ab=n=>Array.from({length:1<<n},(_,k)=>k.toString(2).padStart(n,'0').replace(/0/g,'A').replace(/1/g,'B'));
const oddBs=w=>w.split('B').length%2===0;
const stemTails=['CCCCCCC','AAABBBC','ABCABCA'];
const stemRows=[0,1,2,3,4,5,6].map(r=>stemTails.map(t=>t[r]).join(''));   // CAA CAB CAC CBA CBB CBC CCA
const stemThrees=ab(3).filter(oddBs).concat(stemRows);
const stemTens=ab(3).filter(oddBs).flatMap(head=>stemTails.map(tail=>head+tail));
// Fillable: any five-letter word may be a block row.
const stemWords=ab(5).concat(stemThrees,stemTens);
// Not fillable: every block row has an even number of Bs and every block column an odd number
// (columns 0 and 4 are odd three-letter words, columns 1 to 3 start with an odd head). Five odd
// columns make an odd total and three even rows an even one, so the block has no lettering,
// although each square alone can hold A or B.
const deadBlockWords=ab(5).filter(w=>!oddBs(w)).concat(stemThrees,stemTens);
const stemQuality={qualityTokens:'AAB;30\nABA;30',phraseLemmas:'QQ QQ',scoreCorrections:''};
// A fill of the block-and-stem grid, checked without the engine: every answer in the list, none twice.
function checkStemFill(solution,words) {
  const found=answersOf(solution,5);
  assert.equal(found.length,15);
  for(const word of found)assert.ok(words.includes(word),word+' is in the word list');
  assert.equal(new Set(found).size,found.length,'no answer twice');
}

// ---- Fixture 3: a 6 x 3 grid with three six-letter rows (as in fill2.test.mjs).
const rowsToWords=rows=>{const cols=[];for(let c=0;c<6;c++)cols.push(rows.map(r=>r[c]).join(''));return rows.concat(cols);};
const fillA=['TEASET','ARTSET','QWERTY'];   // TEA SET and ART SET share SET
const fillC=['TEASET','BOXTOP','NUMBER'];
const dictionary=(...fills)=>list(Array.from(new Set(fills.flatMap(rowsToWords))));
const synthQuality={qualityTokens:'TEA;50\nSET;56\nART;53\nBOX;50\nTOP;55',phraseLemmas:'TEA SET\nART SET\nBOX TOP',scoreCorrections:''};
const open36=()=>Array(18).fill(' ');
const typedRows=(rows,count)=>{const cells=open36();for(let r=0;r<count;r++)for(let c=0;c<6;c++)cells[r*6+c]=rows[r][c];return cells;};

// =====================================================================================
// The state machine of a solver 2 request
// =====================================================================================

test('states: a request goes from searching through filled to complete, a shown fill is never withdrawn, and nothing moves after the end',()=>{
  const call=engine(list(stemWords));
  assert.deepEqual(call({op:'snapshot'}),{ok:true,state:'idle',revision:0},'before any request');
  let s=call({op:'start',solver:2,revision:7,width:5,height:10,cells:stemCells(),seed:1,policy:off});
  // The reply to start: nothing found yet, and every field already present.
  assert.equal(s.ok,true);assert.equal(s.revision,7);assert.equal(s.state,'searching');assert.equal(s.searching,true);
  assert.equal(s.solution,null);assert.equal(s.validation,null);assert.equal(s.policy,null);
  assert.equal(s.policyState,'searching');assert.equal(s.policyReason,null);
  assert.deepEqual(s.diagnostics,[]);assert.deepEqual(s.policyDiagnostics,[]);
  assert.equal(s.steps,0);assert.equal(s.improvements,0);assert.equal(s.phase,'construct');
  assert.equal(s.eligibleEntries,stemWords.length);assert.equal(s.alternativesCount,0);
  const seen=[s.state];
  while(s.searching){
    const before=s;
    s=call({op:'step',revision:7,budgetMs:20});
    if(s.state!==seen[seen.length-1])seen.push(s.state);
    assert.equal(s.steps,before.steps+1);
    if(s.solution){
      // With a fill: checked, reported, and no longer "searching" as a state (the search may go on).
      assert.notEqual(s.state,'searching');
      assert.equal(s.validation.valid,true);assert.equal(typeof s.policy.qualifies,'boolean');
      checkStemFill(s.solution,stemWords);
    }else{assert.equal(s.state,'searching');assert.equal(s.validation,null);assert.equal(s.policy,null);}
    if(before.solution){
      assert.ok(s.solution,'a fill once shown stays');
      // resultSerial changes exactly when the shown fill does.
      assert.equal(s.resultSerial!==before.resultSerial,s.solution.join('')!==before.solution.join(''));
    }
  }
  assert.deepEqual(seen,['searching','filled','complete']);
  assert.equal(s.state,'complete');assert.equal(s.policyState,'qualified');assert.equal(s.policyReason,'settled');
  assert.ok(s.alternativesCount>=1);
  // After the end nothing moves: a step, a cancel and a snapshot all give the same reply.
  const end=timeless(s);
  assert.deepEqual(timeless(call({op:'step',revision:7,budgetMs:20})),end);
  assert.deepEqual(timeless(call({op:'cancel',revision:7})),end,'a late cancel does not relabel a finished request');
  assert.deepEqual(timeless(call({op:'snapshot'})),end);
  // The validate operation agrees with the validation in the reply.
  const v=call({op:'validate',revision:7,solution:s.solution});
  assert.equal(v.valid,true);assert.equal(v.revision,7);
});

test('states: a grid that is not a crossword ends at once as invalid_grid, and a request that cannot be filled as impossible, each saying why',()=>{
  const call=engine(list(squareA));
  // Four corner squares, each alone: every answer is one square long, and nothing is connected.
  let s=call({op:'start',solver:2,revision:1,width:3,height:3,cells:[' ','.',' ','.','.','.',' ','.',' '],policy:off});
  assert.equal(s.state,'invalid_grid');assert.equal(s.searching,false);assert.equal(s.solution,null);assert.equal(s.policyState,'not_found');
  assert.deepEqual(s.diagnostics,[
    {type:'short_entries',message:'Every Across and Down answer needs at least three squares.',cells:[0,2,6,8]},
    {type:'disconnected',message:'The open squares must form one connected grid.'}]);
  // Stepping an ended request changes nothing, and a late cancel does not relabel it.
  assert.deepEqual(timeless(call({op:'step',revision:1,budgetMs:20})),timeless(s));
  assert.deepEqual(timeless(call({op:'cancel',revision:1})),timeless(s));
  // Two 3 x 3 blocks side by side with a wall between them: every answer is long enough, but the grid is in two pieces.
  s=call({op:'start',solver:2,revision:2,width:7,height:3,cells:'   .      .      .   '.split(''),policy:off});
  assert.equal(s.state,'invalid_grid');
  assert.deepEqual(s.diagnostics,[{type:'disconnected',message:'The open squares must form one connected grid.'}]);
  // One square short of a second row: connected, but one answer is a single square.
  s=call({op:'start',solver:2,revision:3,width:4,height:3,cells:'       .   .'.split(''),policy:off});
  assert.equal(s.state,'invalid_grid');
  assert.deepEqual(s.diagnostics,[{type:'short_entries',message:'Every Across and Down answer needs at least three squares.',cells:[3]}]);
  // A locked letter no word has: impossible before any search, one diagnostic for each answer through the square.
  s=call({op:'start',solver:2,revision:4,width:3,height:3,cells:['Z',' ',' ',' ',' ',' ',' ',' ',' '],policy:off});
  assert.equal(s.state,'impossible');assert.equal(s.searching,false);assert.equal(s.solution,null);
  assert.equal(s.policyState,'not_found');assert.equal(s.steps,0);
  assert.deepEqual(s.diagnostics,[
    {type:'no_candidates',message:'1 Across has no matching words in the selected dictionary.',number:1,direction:0,pattern:'Z  ',cells:[0,1,2]},
    {type:'no_candidates',message:'1 Down has no matching words in the selected dictionary.',number:1,direction:1,pattern:'Z  ',cells:[0,3,6]}]);
  assert.deepEqual(timeless(call({op:'cancel',revision:4})),timeless(s),'a proof is not relabeled by a late cancel');
  // A request with every square locked has nothing to search. start never carries a fill, so the
  // reply to start says searching; the first step ends the request with the locked letters as its fill.
  s=call({op:'start',solver:2,revision:5,width:3,height:3,cells:fillOfA,policy:off});
  assert.equal(s.state,'searching');assert.equal(s.searching,true);assert.equal(s.solution,null);
  s=call({op:'step',revision:5,budgetMs:20});
  assert.equal(s.state,'complete');assert.equal(s.searching,false);assert.deepEqual(s.solution,fillOfA);assert.equal(s.steps,1);
  assert.equal(s.validation.valid,true);assert.equal(s.policyState,'qualified');assert.equal(s.policyReason,'nothing_to_change');
});

test('states: impossible needs a proof; an allowance that ends first is no_completion_found and claims nothing',()=>{
  // The block of this grid has no lettering (see the fixture). Brute force, apart from the engine:
  // no three even rows give five odd columns.
  const even=ab(5).filter(w=>!oddBs(w)),odd3=ab(3).filter(oddBs);
  let exists=false;
  for(const a of even)for(const b of even)for(const c of even)if([0,1,2,3,4].every(x=>odd3.includes(a[x]+b[x]+c[x])))exists=true;
  assert.equal(exists,false);
  const dead=engine(list(deadBlockWords));
  let s=dead({op:'start',solver:2,revision:1,width:5,height:10,cells:stemCells(),seed:1,policy:off});
  assert.equal(s.state,'searching','nothing is wrong with any single answer, so the request starts');
  s=run(dead,1);
  assert.equal(s.state,'impossible');assert.equal(s.solution,null);assert.equal(s.policyState,'not_found');assert.equal(s.policyReason,'impossible');
  assert.equal(s.diagnostics.length,1);
  const d=s.diagnostics[0];
  assert.equal(d.type,'exhaustive_contradiction');assert.equal(d.area,true);
  // The area named holds the whole block.
  for(let i=0;i<15;i++)assert.ok(d.cells.includes(i),'block square '+i);
  // The same grid with every five-letter word allowed has a fill, and the engine finds it.
  const live=engine(list(stemWords));
  live({op:'start',solver:2,revision:1,width:5,height:10,cells:stemCells(),seed:1,policy:off});
  const t=run(live,1);
  assert.equal(t.state,'complete');checkStemFill(t.solution,stemWords);
  // All fifty squares open, every row even and every ten-letter column odd: no fill exists either
  // (ten even rows, five odd columns), but seeing that takes all fifteen answers at once. With
  // half a second the search neither fills the grid nor proves anything, and it says exactly that.
  const tight=engine(list(ab(5).filter(w=>!oddBs(w)).concat(ab(10).filter(oddBs))));
  tight({op:'start',solver:2,revision:1,width:5,height:10,cells:Array(50).fill(' '),seed:1,policy:{...off,budgetMs:500}});
  const u=run(tight,1);
  assert.equal(u.state,'no_completion_found');assert.equal(u.solution,null);assert.equal(u.searching,false);
  assert.equal(u.policyState,'not_found');assert.equal(u.policyReason,'budget_no_fill');
  assert.deepEqual(u.diagnostics,[],'no proof is claimed');assert.deepEqual(u.policyDiagnostics,[]);
  assert.ok(u.elapsedMs>=500&&u.elapsedMs<600,'it ended at its allowance: '+u.elapsedMs);
});

test('states: a request the engine refuses is answered with an error, never with a state of its own',()=>{
  const call=engine(list(squareA));
  const refused=(args,message)=>{
    const r=call(args);
    assert.deepEqual(keys(r),['error','ok','revision','state']);
    assert.equal(r.ok,false);assert.equal(r.state,'error');assert.equal(r.error,message);
  };
  refused({op:'no such operation'},'Unknown engine operation.');
  refused({op:'start',solver:2,revision:1,width:2,height:3,cells:Array(6).fill(' ')},'Grid dimensions must be between 3 and 21.');
  refused({op:'start',solver:2,revision:1,width:3,height:3,cells:Array(8).fill(' ')},'Grid dimensions do not match cells.');
  refused({op:'start',solver:2,revision:-1,width:3,height:3,cells:open9()},'A nonnegative integer revision is required.');
  refused({op:'start',solver:2,revision:1,width:3,height:3,cells:open9(),policy:{duplication:'require'}},
    'Repeated-word checks need the word-quality inputs, which have not been loaded.');
  refused({op:'start',solver:2,revision:1,width:3,height:3,cells:open9(),advanced:true},'Advanced fill needs the word-quality inputs, which have not been loaded.');
  refused({op:'start',solver:2,revision:1,width:3,height:3,cells:open9(),familiarOnly:true},'The familiar vocabulary list has not been loaded.');
  // With no current request, the operations that need one say so in the same shape.
  for(const op of ['candidates','validate','policyReport'])refused({op,cell:0,solution:[]},'No current grid.');
  // The ones that only report have an empty answer.
  assert.equal(call({op:'snapshot'}).state,'idle');assert.equal(call({op:'step'}).state,'idle');assert.equal(call({op:'cancel'}).state,'idle');
  assert.deepEqual(call({op:'alternatives'}).alternatives,[]);
});

// =====================================================================================
// Stale revisions
// =====================================================================================

test('stale revision: step, snapshot, candidates, alternatives and cancel answer for the current request, flagged stale, and move nothing',()=>{
  const call=engine(list(stemWords));
  call({op:'start',solver:2,revision:10,width:5,height:10,cells:stemCells(),seed:1,policy:off});
  for(let i=0;i<3;i++)call({op:'step',revision:10,budgetMs:20});
  // A newer request replaces the old one.
  call({op:'start',solver:2,revision:11,width:5,height:10,cells:stemCells(),seed:2,policy:off});
  let s=call({op:'step',revision:11,budgetMs:20});
  for(let i=0;i<400&&!s.solution;i++)s=call({op:'step',revision:11,budgetMs:20});
  assert.ok(s.solution&&s.searching,'the current request has a fill and is still searching');
  const now=timeless(call({op:'snapshot'}));
  assert.equal('stale' in now,false,'a snapshot without a revision is never stale');
  assert.equal('stale' in call({op:'snapshot',revision:11}),false);
  const staleSnapshot=reply=>{assert.equal(reply.stale,true);assert.deepEqual(timeless(reply),{...now,stale:true});};
  staleSnapshot(call({op:'step',revision:10,budgetMs:20}));
  staleSnapshot(call({op:'snapshot',revision:10}));
  // candidates for an old revision returns no words: the snapshot of the current request instead.
  const c=call({op:'candidates',revision:10,cell:0,direction:0});
  staleSnapshot(c);assert.equal('candidates' in c,false);
  staleSnapshot(call({op:'cancel',revision:10}));
  assert.deepEqual(call({op:'alternatives',revision:10}),{ok:true,revision:11,stale:true,alternatives:[]});
  // None of that moved the current request: same steps, same fill, still searching.
  assert.deepEqual(timeless(call({op:'snapshot'})),now);
  // The same operations with the current revision do answer.
  assert.ok(call({op:'candidates',revision:11,cell:0,direction:0}).total>0);
  assert.ok(call({op:'alternatives',revision:11}).alternatives.length>=1);
  assert.equal(call({op:'step',revision:11,budgetMs:20}).steps,now.steps+1);
  // validate and policyReport take no revision of their own: they answer for the current grid and say which it is.
  assert.equal(call({op:'validate',solution:s.solution}).revision,11);
  assert.equal(call({op:'policyReport',solution:s.solution,policy:{}}).revision,11);
});

// =====================================================================================
// Cancel
// =====================================================================================

test('cancel at each stage: before the first step, before a fill, with a fill in hand, twice, and after the end',()=>{
  const call=engine(list(stemWords));
  const start=(revision,extra={})=>call({op:'start',solver:2,revision,width:5,height:10,cells:stemCells(),seed:1,policy:off,...extra});
  // 1. Straight after start.
  start(1);
  let c=call({op:'cancel',revision:1});
  assert.equal(c.state,'cancelled');assert.equal(c.searching,false);assert.equal(c.solution,null);assert.equal(c.validation,null);
  assert.equal(c.policyState,'not_found');assert.equal(c.steps,0);
  // A cancelled request does not move again.
  assert.deepEqual(timeless(call({op:'step',revision:1,budgetMs:20})),timeless(c));
  assert.deepEqual(timeless(call({op:'cancel',revision:1})),timeless(c),'cancelling twice changes nothing');
  // 2. While building, before any fill (the dead block never gets one).
  const dead=engine(list(deadBlockWords));
  dead({op:'start',solver:2,revision:2,width:5,height:10,cells:stemCells(),seed:1,policy:off});
  let s=null;
  for(let i=0;i<10;i++)s=dead({op:'step',revision:2,budgetMs:20});
  assert.equal(s.state,'searching');assert.equal(s.phase,'construct');assert.equal(s.solution,null);
  c=dead({op:'cancel',revision:2});
  assert.equal(c.state,'cancelled');assert.equal(c.searching,false);assert.equal(c.solution,null);assert.equal(c.policyState,'not_found');
  assert.deepEqual(c.diagnostics,[],'stopping early proves nothing');
  // 3. With a fill in hand, while the search is still improving it: the fill, its check and its report stay.
  start(3);
  s=call({op:'snapshot'});
  for(let i=0;i<400&&!s.solution;i++)s=call({op:'step',revision:3,budgetMs:20});
  assert.ok(s.solution&&s.searching);assert.equal(s.state,'filled');assert.equal(s.phase,'polish');
  c=call({op:'cancel',revision:3});
  assert.equal(c.state,'cancelled');assert.equal(c.searching,false);
  assert.deepEqual(c.solution,s.solution);assert.equal(c.resultSerial,s.resultSerial);
  assert.deepEqual(c.validation,s.validation);assert.deepEqual(c.policy,s.policy);
  assert.equal(c.policyState,'qualified','the fill in hand meets the (absent) requirements');
  checkStemFill(c.solution,stemWords);
  // The operations for the request still answer after the cancel.
  assert.equal(call({op:'validate',revision:3,solution:c.solution}).valid,true);
  assert.ok(call({op:'alternatives',revision:3}).alternatives.some(a=>a.current));
  assert.ok(call({op:'candidates',revision:3,cell:0,direction:0}).candidates.some(w=>w.verified));
  // 4. After the end: the outcome stands (see also the states tests).
  start(4);
  const done=run(call,4);
  assert.equal(done.state,'complete');
  assert.equal(call({op:'cancel',revision:4}).state,'complete');
  // 5. A cancel without a revision cancels the current request, whichever it is.
  start(5);
  assert.equal(call({op:'cancel'}).state,'cancelled');
  // A 1.0 request keeps the 1.0 rule: cancel marks it cancelled even after it has ended.
  const old=engine(list(squareA));
  old({op:'start',revision:6,width:3,height:3,cells:open9()});
  let o=old({op:'snapshot'});
  for(let i=0;i<2000&&o.searching;i++)o=old({op:'step',revision:6,budgetMs:20});
  assert.equal(o.state,'complete');
  assert.equal(old({op:'cancel',revision:6}).state,'cancelled');
});

// =====================================================================================
// Vocabulary profiles: every operation runs under the profile of its own request (C1)
// =====================================================================================

test('profiles: the current request keeps its word list whatever other operations ask about, and the session is not changed by a question',()=>{
  const call=engine(world,worldLoad);
  assert.equal(call.loaded.eligibleEntries,6);
  // The request: the default minimum score, so only square A can fill it.
  call({op:'start',solver:2,revision:1,width:3,height:3,cells:open9(),seed:1,policy:off});
  const s=run(call,1);
  assert.equal(s.state,'complete');assert.equal(s.eligibleEntries,6);
  for(const word of answersOf(s.solution,3))assert.ok(squareA.includes(word),word);
  // Everything a caller can ask about the request and the session, gathered in one object.
  const view=()=>({
    snapshot:timeless(call({op:'snapshot'})),
    validateOwn:call({op:'validate',revision:1,solution:s.solution}),
    validateB:call({op:'validate',revision:1,solution:fillOfB}),
    candidates:call({op:'candidates',revision:1,cell:0,direction:0,limit:50}),
    report:call({op:'policyReport',revision:1,solution:fillOfB,policy:{}}),
    alternatives:call({op:'alternatives',revision:1}),
    info:call({op:'dictionaryInfo'}),
    review:call({op:'qualityReview',width:3,height:3,cells:open9(),solution:s.solution}),
    quality:call({op:'wordQuality',words:['ABC','JKL']}),
  });
  const before=view();
  assert.equal(before.validateOwn.valid,true);
  // Square B is below the request's minimum score: every one of its answers is refused.
  assert.equal(before.validateB.valid,false);
  assert.deepEqual(before.validateB.failures.slice().sort(),squareB.map(w=>'ineligible:'+w).sort());
  assert.equal(before.candidates.total,6);assert.equal('quality' in before.candidates.candidates[0],false);
  assert.equal(before.report.validation.valid,false);assert.equal(before.report.policy.valueKind,'source score');
  assert.equal(before.info.eligibleEntries,6);assert.equal(before.review.policy.valueKind,'source score');
  // Questions under other settings. Each is answered under its own settings...
  const both={minScore:30};
  let r=call({op:'eligibility',words:['JKL','ABC','XYZ'],...both});
  assert.equal(r.eligibleEntries,12);assert.deepEqual(r.words.map(w=>w.eligible),[true,true,false]);
  assert.deepEqual(view(),before,'after eligibility under a lower minimum');
  r=call({op:'eligibility',words:['JKL','ABC'],...both,familiarOnly:true});
  assert.equal(r.eligibleEntries,6);assert.deepEqual(r.words.map(w=>w.eligible),[true,false]);
  assert.deepEqual(view(),before,'after eligibility under Familiar');
  r=call({op:'eligibility',words:['XYZ','JKL'],advanced:true});
  assert.equal(r.eligibleEntries,7);assert.deepEqual(r.words.map(w=>w.eligible),[true,false]);
  assert.deepEqual(view(),before,'after eligibility under Advanced');
  r=call({op:'eligibility',words:['ABC','DEF'],banned:['abc']});
  assert.equal(r.eligibleEntries,5);assert.deepEqual(r.words.map(w=>w.eligible),[false,true]);
  assert.deepEqual(view(),before,'after eligibility with a ban');
  // ...including the operations that select another profile for the length of their own call.
  r=call({op:'dictionaryInfo',...both,banned:['ABC']});
  assert.equal(r.eligibleEntries,11);
  assert.deepEqual(view(),before,'after dictionaryInfo under other settings');
  r=call({op:'qualityReview',width:3,height:3,cells:open9(),solution:fillOfB,advanced:true,...both});
  assert.equal(r.policy.valueKind,'quality');
  assert.deepEqual(view(),before,'after qualityReview under Advanced');
  r=call({op:'wordQuality',words:['ABC'],advanced:true});
  assert.equal(r.ok,true);
  assert.deepEqual(view(),before,'after wordQuality under Advanced');
  r=call({op:'profileStats',audit:true,...both});
  assert.deepEqual(r.audit,{eligible:true,index:true,lexicon:null});
  assert.deepEqual(view(),before,'after an audit of another profile');
  // A request that names another list is validated under that list, and from then on it is the current request.
  call({op:'start',solver:2,revision:2,width:3,height:3,cells:open9(),seed:1,policy:off,...both,banned:squareA});
  const t=run(call,2);
  assert.equal(t.eligibleEntries,6);
  for(const word of answersOf(t.solution,3))assert.ok(squareB.includes(word),word);
  assert.equal(call({op:'validate',revision:2,solution:fillOfB}).valid,true);
  assert.equal(call({op:'validate',revision:2,solution:fillOfA}).valid,false);
  assert.equal(call({op:'dictionaryInfo'}).eligibleEntries,6,'the session follows the last request that started work');
});

test('profiles: a fill search in progress and each planner give the same replies with and without questions under other profiles between their steps',()=>{
  // None of these questions reads the clock, so with the counted clock an undisturbed engine and a
  // disturbed one must return exactly the same replies, step for step. Under every one of the
  // foreign profiles the words the searches use are not eligible at all, so a search that picked
  // up a foreign profile could not give the same replies.
  const foreign=call=>{
    for(const question of [
      {op:'eligibility',words:['AAB'],minScore:90},
      {op:'eligibility',words:['AAB'],minScore:90,advanced:true,ratings:{preferred:['AAB'],discouraged:['ABA']}},
      {op:'dictionaryInfo',minScore:90},
      {op:'wordQuality',words:['AAB','ABC'],minScore:90,advanced:true},
      {op:'qualityReview',width:3,height:3,cells:open9(),solution:fillOfA,minScore:90,advanced:true},
      {op:'profileStats'},
    ])assert.equal(call(question).ok,true);
  };
  const drive=(make,start,stepOp,disturb)=>{
    const call=make();
    let s=call(start);
    assert.equal(s.ok,true,s.error);
    const replies=[s];
    for(let n=0;s.searching&&n<5000;n++){
      if(disturb)foreign(call);
      s=call({op:stepOp,revision:start.revision,budgetMs:20});
      replies.push(s);
    }
    assert.equal(s.searching,false);
    return replies;
  };
  const same=(label,make,start,stepOp,check)=>{
    const plain=drive(make,start,stepOp,false),disturbed=drive(make,start,stepOp,true);
    assert.ok(plain.length>1,label+': the search took steps');
    assert.equal(disturbed.length,plain.length,label+': the same number of steps');
    for(let i=0;i<plain.length;i++)assert.deepEqual(disturbed[i],plain[i],label+': reply '+i);
    check(plain[plain.length-1]);
  };
  const stem=()=>engine(list(stemWords),stemQuality);
  // A 1.1 fill request.
  same('solver 2',stem,{op:'start',solver:2,revision:1,width:5,height:10,cells:stemCells(),seed:1,policy:off},'step',
    end=>{assert.equal(end.state,'complete');checkStemFill(end.solution,stemWords);});
  // The same grid as a 1.0 request with a fill policy.
  same('1.0 request',stem,{op:'start',revision:1,width:5,height:10,cells:stemCells(),seed:1,policy:{pangram:'off',duplication:'off',intensity:'quick',budgetMs:1500}},'step',
    end=>{assert.ok(end.solution);checkStemFill(end.solution,stemWords);});
  // Repair: a typed A over J K L has no fill; the planner proposes changes and checks each fill.
  const squares=()=>engine(list(squareA.concat(squareB)),stemQuality);
  const typed=open9();typed[0]='A';typed[1]='K';typed[2]='L';
  same('repair',squares,{op:'repairStart',revision:2,width:3,height:3,cells:typed,protectedCells:[]},'repairStep',
    end=>{assert.equal(end.state,'complete');assert.ok(end.proposals.length>=1);assert.deepEqual(end.proposals[0].changedCells,[0]);});
  // Improve: from the square of lower-scored words toward the higher-scored one.
  const ranked=()=>engine(list(squareA,50)+'\n'+list(squareB,80),stemQuality);
  same('improve',ranked,{op:'improveStart',revision:3,width:3,height:3,cells:open9(),solution:fillOfA,seed:1,policy:{pangram:'off',duplication:'off',intensity:'balanced',budgetMs:1500}},'improveStep',
    end=>{assert.equal(end.state,'complete');assert.ok(end.proposals.some(p=>p.better&&answersOf(p.solution,3).every(w=>squareB.includes(w))));});
});

test('profiles: one is kept per set of settings, the least recently used is dropped at the limit, and what a request still uses is never dropped',()=>{
  const call=engine(world,worldLoad);
  const limit=call({op:'profileStats'}).limit;
  assert.ok(limit>=2&&limit<=8,'a small bound: '+limit);
  // A current request under its own settings, and a session that then moves to another profile.
  call({op:'start',solver:2,revision:1,width:3,height:3,cells:open9(),seed:1,policy:off,minScore:30});
  run(call,1);
  call({op:'improveStart',revision:2,width:3,height:3,cells:open9(),solution:fillOfA,policy:{pangram:'off',duplication:'off',budgetMs:500}});
  let stats=call({op:'profileStats'});
  const session=stats.profiles.find(p=>p.session),current=stats.profiles.find(p=>p.current);
  assert.ok(session&&current&&session.serial!==current.serial,'two profiles are in use');
  assert.equal(current.eligibleEntries,12);assert.equal(session.eligibleEntries,6);
  // Many other settings, one after another.
  for(let score=31;score<31+limit+3;score++)assert.equal(call({op:'eligibility',words:['ABC'],minScore:score}).ok,true);
  stats=call({op:'profileStats'});
  assert.equal(stats.profiles.length,limit,'the cache is bounded');
  assert.ok(stats.evicted>=3);
  assert.ok(stats.profiles.some(p=>p.serial===session.serial&&p.session),'the session profile is still kept');
  assert.ok(stats.profiles.some(p=>p.serial===current.serial&&p.current),'the current request keeps its profile');
  // A question never builds an index or a lexicon: only a request that searches or lists words does.
  assert.ok(stats.profiles.filter(p=>!p.session&&!p.current).every(p=>!p.indexed&&!p.lexicon));
  // The dropped settings are simply built again when asked for.
  assert.equal(call({op:'eligibility',words:['JKL'],minScore:31}).words[0].eligible,true);
  assert.equal(call({op:'snapshot'}).eligibleEntries,12);
});

test('profiles: loading quality inputs rebuilds only the profiles that read them, a search in progress keeps its list, and a new dictionary forgets every profile',()=>{
  const call=engine(world,worldLoad);
  // Three kept profiles: Standard (the session), Advanced, and Standard with a lower minimum.
  assert.equal(call({op:'eligibility',words:['XYZ'],advanced:true}).eligibleEntries,7);
  assert.equal(call({op:'eligibility',words:['XYZ'],minScore:30}).eligibleEntries,12);
  // A request in progress under Advanced.
  call({op:'start',solver:2,revision:1,width:3,height:3,cells:open9(),seed:1,policy:off,advanced:true});
  assert.equal(call({op:'snapshot'}).eligibleEntries,7);
  let before=call({op:'profileStats'});
  // New quality inputs: one more correction (NEW). They are data for later requests.
  const reloaded=call({op:'loadQuality',qualityTokens:worldLoad.qualityTokens,phraseLemmas:'QQ QQ',scoreCorrections:'XYZ;70\nNEW;70'});
  assert.equal(reloaded.ok,true);assert.equal(reloaded.corrections,2);
  assert.equal(call({op:'snapshot'}).eligibleEntries,7,'the request in progress keeps the list it started with');
  assert.equal(call({op:'validate',revision:1,solution:'NEWDEFGHI'.split('')}).failures.includes('ineligible:NEW'),true);
  let after=call({op:'profileStats'});
  assert.equal(after.built,before.built,'nothing is rebuilt by the load itself');
  // The Standard profiles are answered from the cache; Advanced is built again and has the new word.
  assert.equal(call({op:'eligibility',words:['XYZ'],minScore:30}).eligibleEntries,12);
  after=call({op:'profileStats'});
  assert.equal(after.built,before.built);assert.equal(after.hits,before.hits+1);
  const again=call({op:'eligibility',words:['NEW','XYZ'],advanced:true});
  assert.equal(again.eligibleEntries,8);assert.deepEqual(again.words.map(w=>w.eligible),[true,true]);
  assert.equal(call({op:'profileStats'}).built,before.built+1);
  // A request started now runs under the new Advanced list.
  call({op:'start',solver:2,revision:2,width:3,height:3,cells:open9(),seed:1,policy:off,advanced:true});
  assert.equal(call({op:'snapshot'}).eligibleEntries,8);
  // Another dictionary: nothing built from the old one survives.
  assert.equal(call({op:'loadDictionary',text:list(squareB)}).eligibleEntries,6);
  const fresh=call({op:'profileStats'});
  assert.equal(fresh.profiles.length,1);assert.equal(fresh.profiles[0].session,true);
  assert.deepEqual(call({op:'snapshot'}),{ok:true,state:'idle',revision:2});
  assert.equal(call({op:'eligibility',words:['ABC','JKL']}).words.map(w=>w.eligible).join(),'false,true');
});

// =====================================================================================
// What a start costs, as counts of what is built (C10)
// =====================================================================================

test('start latency: the same settings build nothing; one ban or one rating rebuilds one word length; a switch to another list and back builds nothing',()=>{
  const call=engine(list(stemWords),stemQuality);
  let revision=0;
  const counted=['built','derived','hits','lengthsBuilt','lengthsShared','lexiconsBuilt','lexiconsDerived'];
  const stats=()=>call({op:'profileStats'});
  // What one start builds, as the change in each counter. The request is cancelled at once.
  const cost=(extra,solver=2)=>{
    const before=stats();
    const s=call({op:'start',...(solver===2?{solver:2,policy:off}:{}),revision:++revision,width:5,height:10,cells:stemCells(),seed:1,...extra});
    assert.equal(s.ok,true,s.error);assert.equal(s.state,'searching');
    call({op:'cancel',revision});
    const after=stats(),delta={};
    for(const k of counted)if(after[k]!==before[k])delta[k]=after[k]-before[k];
    return delta;
  };
  const audit=extra=>call({op:'profileStats',audit:true,...extra}).audit;
  const same={eligible:true,index:true,lexicon:true};
  // Loading built the one profile, with one index part per word length (3, 5 and 10 letters).
  const loaded=stats();
  assert.ok(loaded.limit>=3,'the steps below need three kept profiles');
  assert.equal(loaded.built,1);assert.equal(loaded.derived,0);assert.equal(loaded.lengthsBuilt,3);assert.equal(loaded.lexiconsBuilt,0);
  // The first 1.1 start adds the Fill2 lexicon, once.
  assert.deepEqual(cost({}),{hits:1,lexiconsBuilt:1});
  assert.deepEqual(cost({}),{hits:1},'nothing changed: nothing is built');
  assert.deepEqual(audit({}),same);
  // One more banned word (three letters): the list is copied and patched, and only the
  // three-letter part of the index and of the lexicon is built again.
  const oneBan={banned:['CAA']};
  assert.deepEqual(cost(oneBan),{derived:1,lengthsBuilt:1,lengthsShared:2,lexiconsDerived:1});
  assert.deepEqual(audit(oneBan),same,'the patched profile is identical to one built from nothing');
  assert.deepEqual(cost(oneBan),{hits:1},'the same ban again');
  assert.deepEqual(cost({}),{hits:1},'the ban removed again: the earlier profile is still there');
  // One rating changed (a five-letter word): the same word list, one length rebuilt.
  const oneRating={ratings:{preferred:['AAAAB'],discouraged:[]}};
  assert.deepEqual(cost(oneRating),{derived:1,lengthsBuilt:1,lengthsShared:2,lexiconsDerived:1});
  assert.deepEqual(audit(oneRating),same);
  // A ban of a word that is not in the list at all: a new profile, and every part shared.
  const noChange={...oneRating,banned:['ZZZZ']};
  assert.deepEqual(cost(noChange),{derived:1,lengthsShared:3,lexiconsDerived:1});
  assert.deepEqual(audit(noChange),same);
  // A ban of three letters and a rating of five that no kept profile has: two lengths, whichever
  // kept profile it starts from.
  const two={banned:['CBA'],ratings:{preferred:['BBBBB'],discouraged:[]}};
  assert.deepEqual(cost(two),{derived:1,lengthsBuilt:2,lengthsShared:1,lexiconsDerived:1});
  assert.deepEqual(audit(two),same);
  // Other list settings build a whole profile, once. Switching back builds nothing, because the
  // profile a request was just working under is never dropped; nor does switching again.
  const other={minScore:40};
  assert.deepEqual(cost(other),{built:1,lengthsBuilt:3,lexiconsBuilt:1});
  assert.deepEqual(cost(two),{hits:1},'back to the profile before');
  assert.deepEqual(cost(other),{hits:1},'and to the other list again');
  assert.deepEqual(audit(other),same);
  // A 1.0 request under a kept profile builds nothing either, and one under a new ban only
  // patches (it needs no Fill2 lexicon).
  assert.deepEqual(cost(other,1),{hits:1});
  assert.deepEqual(cost({...other,banned:['CAB']},1),{derived:1,lengthsBuilt:1,lengthsShared:2});
  // A fill under a patched profile is a fill of exactly that list.
  const patched={banned:['AAAAA'],ratings:{preferred:['AAAAB'],discouraged:[]}};
  call({op:'start',solver:2,revision:++revision,width:5,height:10,cells:stemCells(),seed:1,policy:off,...patched});
  const s=run(call,revision);
  assert.equal(s.state,'complete');checkStemFill(s.solution,stemWords.filter(w=>w!=='AAAAA'));
  assert.deepEqual(audit(patched),same);
});

test('candidates: the order and the fields are the 1.0 ones (current fill first, then rating, quality, score, word), and only the limit is cut',()=>{
  // Six three-letter words with ties on every level of the order.
  const words='AAB;60\nABA;60\nBAA;70\nBBB;50\nBAB;50\nABB;40';
  const call=engine(words,{qualityTokens:'AAB;55',phraseLemmas:'QQ QQ',scoreCorrections:''});
  const cells=open9();
  const names=reply=>reply.candidates.map(w=>w.word);
  // Standard: score, then the word.
  call({op:'start',revision:1,width:3,height:3,cells,minScore:40});
  let c=call({op:'candidates',revision:1,cell:0,direction:0});
  assert.deepEqual(names(c),['BAA','AAB','ABA','BAB','BBB','ABB']);assert.equal(c.total,6);
  assert.deepEqual(c.candidates[0],{word:'BAA',score:70,verified:false,cellTokens:['B','A','A']});
  assert.deepEqual(names(call({op:'candidates',revision:1,cell:0,direction:0,limit:2})),['BAA','AAB']);
  assert.equal(call({op:'candidates',revision:1,cell:0,direction:0,limit:2}).total,6,'total counts every match, not the ones returned');
  // Ratings: Preferred first, Discouraged last, each named.
  call({op:'start',revision:2,width:3,height:3,cells,minScore:40,ratings:{preferred:['ABB'],discouraged:['BAA']}});
  c=call({op:'candidates',revision:2,cell:0,direction:0});
  assert.deepEqual(names(c),['ABB','AAB','ABA','BAB','BBB','BAA']);
  assert.deepEqual(c.candidates[0],{word:'ABB',score:40,verified:false,cellTokens:['A','B','B'],rating:'preferred'});
  assert.equal(c.candidates[5].rating,'discouraged');assert.equal('rating' in c.candidates[1],false);
  // A locked answer elsewhere in the grid is not offered again, and a pattern narrows the list.
  const locked=open9();locked[6]='A';locked[7]='A';locked[8]='B';locked[0]='B';
  call({op:'start',revision:3,width:3,height:3,cells:locked,minScore:40});
  c=call({op:'candidates',revision:3,cell:1,direction:0});
  assert.equal(c.pattern,'B  ');assert.deepEqual(names(c),['BAA','BAB','BBB']);
  // Advanced: quality decides before score, and each word carries its quality.
  call({op:'start',revision:4,width:3,height:3,cells,minScore:40,advanced:true});
  c=call({op:'candidates',revision:4,cell:0,direction:0});
  assert.equal(c.total,6);
  const q=call({op:'wordQuality',words:names(c)}).words.map(w=>w.quality);
  assert.deepEqual(c.candidates.map(w=>w.quality),q);
  for(let i=1;i<c.candidates.length;i++){
    const a=c.candidates[i-1],b=c.candidates[i];
    assert.ok(a.quality>b.quality||a.quality===b.quality&&(a.score>b.score||a.score===b.score&&a.word<b.word),a.word+' before '+b.word);
  }
});
