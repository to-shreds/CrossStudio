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

test('states: a request the engine refuses is answered with an error, never with a state of its own; a start refused after it took the engine leaves the request before it cancelled',()=>{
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
  // What a refused start does to the request before it. A fill request that is still searching:
  const live=engine(list(stemWords));
  const begin=revision=>{
    live({op:'start',solver:2,revision,width:5,height:10,cells:stemCells(),seed:1,policy:off});
    let s=live({op:'snapshot'});
    for(let i=0;i<400&&!s.solution;i++)s=live({op:'step',revision,budgetMs:20});
    assert.ok(s.solution&&s.searching);
    return s;
  };
  let s=begin(1);
  // A start refused for its grid (size, squares, minimum score) changes nothing: the search goes on.
  let r=live({op:'start',solver:2,revision:2,width:5,height:10,cells:Array(8).fill(' ')});
  assert.equal(r.ok,false);assert.equal(r.error,'Grid dimensions do not match cells.');
  let after=live({op:'snapshot'});
  assert.equal(after.revision,1);assert.equal(after.state,'filled');assert.equal(after.searching,true);
  assert.equal(live({op:'step',revision:1,budgetMs:20}).steps,s.steps+1);
  // A start refused later (revision, policy, vocabulary) has already taken the engine: the request
  // before it is left cancelled, with the fill it had, and the error names the new revision.
  r=live({op:'start',solver:2,revision:3,width:5,height:10,cells:stemCells(),advanced:true});
  assert.deepEqual(r,{ok:false,state:'error',revision:3,error:'Advanced fill needs the word-quality inputs, which have not been loaded.'});
  after=live({op:'snapshot'});
  assert.equal(after.revision,1);assert.equal(after.state,'cancelled');assert.equal(after.searching,false);
  assert.deepEqual(after.solution,s.solution);assert.equal(after.validation.valid,true);
  assert.equal(live({op:'step',revision:1,budgetMs:20}).state,'cancelled','it does not move again');
  // The same when a planner takes the engine, started or refused.
  s=begin(4);
  r=live({op:'repairStart',revision:5,width:5,height:10,cells:stemCells().map((c,i)=>i===0?'A':c),protectedCells:[]});
  assert.equal(r.ok,true,r.error);
  assert.equal(live({op:'repairCancel',revision:5}).state,'cancelled');
  s=begin(6);
  r=live({op:'improveStart',revision:7,width:5,height:10,cells:stemCells(),policy:{duplication:'require'}});
  assert.equal(r.ok,false);
  after=live({op:'snapshot'});
  assert.equal(after.revision,6);assert.equal(after.state,'cancelled');assert.equal(after.searching,false);assert.deepEqual(after.solution,s.solution);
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

test('cancel at each stage: before the first step, before a fill, with a fill in hand (polish and letter stages), twice, and after the end',()=>{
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
  // 4. In the letter stage: a fill is shown, the pangram rule is preferred and letters are missing.
  const letters=engine(list(squareA.concat(squareB)));
  letters({op:'start',solver:2,revision:7,width:3,height:3,cells:open9(),seed:2,policy:{pangram:'prefer',duplication:'off',intensity:'balanced',budgetMs:4000}});
  s=letters({op:'step',revision:7,budgetMs:20});
  for(let i=0;i<50&&s.phase!=='repair';i++)s=letters({op:'step',revision:7,budgetMs:20});
  assert.equal(s.phase,'repair');assert.equal(s.state,'filled');assert.equal(s.searching,true);
  c=letters({op:'cancel',revision:7});
  assert.equal(c.state,'cancelled');assert.equal(c.searching,false);assert.equal(c.phase,'repair');
  assert.deepEqual(c.solution,s.solution);assert.deepEqual(c.validation,s.validation);assert.deepEqual(c.policy,s.policy);
  assert.deepEqual(c.policyDiagnostics,s.policyDiagnostics,'what was proved before the cancel stays');
  assert.equal(c.policyDiagnostics[0].type,'pangram_impossible');
  assert.equal(c.policyReason,null,'a cancelled request has no reason for ending');
  // 5. After the end: the outcome stands (see also the states tests).
  start(4);
  const done=run(call,4);
  assert.equal(done.state,'complete');
  assert.equal(call({op:'cancel',revision:4}).state,'complete');
  // 6. A cancel without a revision cancels the current request, whichever it is.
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
      s=call({op:stepOp,revision:start.revision,budgetMs:current?1:20});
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

// =====================================================================================
// Diagnostics: one shape per type (C4)
// =====================================================================================

const openSquares=cells=>cells.map((c,i)=>c==='.'?-1:i).filter(i=>i>=0);
const ascending=a=>a.every((v,i)=>i===0||a[i-1]<v);
// The answers of a grid in the engine's order: by numbered square, Across before Down.
function answerCells(cells,width) {
  const height=cells.length/width,out=[];
  for(let i=0;i<cells.length;i++){
    if(cells[i]==='.')continue;
    const x=i%width,y=Math.floor(i/width);
    for(const [dx,dy,starts] of [[1,0,x===0||cells[i-1]==='.'],[0,1,y===0||cells[i-width]==='.']]){
      if(!starts)continue;
      const run=[];
      for(let xx=x,yy=y;xx<width&&yy<height&&cells[yy*width+xx]!=='.';xx+=dx,yy+=dy)run.push(yy*width+xx);
      if(run.length>1)out.push({direction:dx?0:1,cells:run});
    }
  }
  return out;
}
// What every exhaustive_contradiction entry must look like, whichever case it reports.
function checkContradiction(d,cells,width,required=[]) {
  assert.equal(d.type,'exhaustive_contradiction');
  assert.ok(typeof d.message==='string'&&d.message.length>20&&d.message.endsWith('.'));
  // detail says what the search found, flat: a type, and the answer or word when there is one.
  assert.equal(typeof d.detail,'object');assert.equal(typeof d.detail.type,'string');
  for(const k of Object.keys(d.detail))assert.ok(['type','slot','word'].includes(k),'detail.'+k);
  assert.equal('detail' in d.detail,false,'detail is never nested');
  const answers=answerCells(cells,width),has=k=>k in d;
  if(has('required')){
    assert.equal(d.required,true);
    assert.deepEqual(keys(d),has('word')?['detail','message','required','type','word']:['detail','message','required','type']);
    if(has('word')){assert.ok(required.includes(d.word));assert.equal(d.detail.word,d.word);assert.ok(d.message.startsWith(d.word+' '));}
  }else if(has('area')){
    assert.equal(d.area,true);
    assert.deepEqual(keys(d),['area','cells','detail','message','type']);
    assert.ok(d.cells.length>0&&ascending(d.cells));
    for(const i of d.cells)assert.notEqual(cells[i],'.','an area holds open squares only');
  }else if(has('number')){
    assert.deepEqual(keys(d),['cells','detail','direction','message','number','type']);
    const named=answers.filter(a=>a.direction===d.direction&&a.cells.join()===d.cells.join());
    assert.equal(named.length,1,'number, direction and cells name one answer of the grid');
    assert.ok(d.message.includes(d.number+(d.direction===0?' Across':' Down')));
    // detail.slot is that answer's place in the engine's order.
    assert.deepEqual(answers[d.detail.slot],named[0]);
  }else assert.deepEqual(keys(d),['detail','message','type']);
}
// Every way to fill an open 3 x 3 grid from a list of three-letter words (no word twice).
function squaresOf(words) {
  const set=new Set(words),found=[];
  for(const a of words)for(const b of words)for(const c of words){
    const rows=[a,b,c],cols=[0,1,2].map(x=>a[x]+b[x]+c[x]);
    if(cols.every(w=>set.has(w))&&new Set(rows.concat(cols)).size===6)found.push(rows.join(''));
  }
  return found;
}

test('diagnostics: the same answer fixed more than once (1.0 request) is one entry per word, with every square once and each answer named',()=>{
  // Three rows ABC: one word, three answers. (1.0 reported two overlapping pairs.)
  let call=engine(list(['ABC','AAA','BBB','CCC']));
  let s=call({op:'start',revision:1,width:3,height:3,cells:'ABCABCABC'.split('')});
  assert.equal(s.state,'impossible');assert.equal(s.searching,false);
  assert.deepEqual(s.diagnostics,[{type:'duplicate_fixed',message:'The same fixed answer appears more than once: ABC',word:'ABC',
    cells:[0,1,2,3,4,5,6,7,8],
    answers:[{number:1,direction:0,cells:[0,1,2]},{number:4,direction:0,cells:[3,4,5]},{number:5,direction:0,cells:[6,7,8]}]}]);
  // A symmetric square: each word is an Across answer and a Down answer that share a square.
  // (1.0 listed the shared square twice.)
  call=engine(list(['CAT','ARE','TEN']));
  s=call({op:'start',revision:1,width:3,height:3,cells:'CATARETEN'.split('')});
  assert.equal(s.state,'impossible');
  assert.deepEqual(s.diagnostics,[
    {type:'duplicate_fixed',message:'The same fixed answer appears more than once: CAT',word:'CAT',cells:[0,1,2,3,6],
      answers:[{number:1,direction:0,cells:[0,1,2]},{number:1,direction:1,cells:[0,3,6]}]},
    {type:'duplicate_fixed',message:'The same fixed answer appears more than once: ARE',word:'ARE',cells:[1,3,4,5,7],
      answers:[{number:2,direction:1,cells:[1,4,7]},{number:4,direction:0,cells:[3,4,5]}]},
    {type:'duplicate_fixed',message:'The same fixed answer appears more than once: TEN',word:'TEN',cells:[2,5,6,7,8],
      answers:[{number:3,direction:1,cells:[2,5,8]},{number:5,direction:0,cells:[6,7,8]}]}]);
  // A 1.1 request never reports duplicate_fixed: with no repeat rule, the locked grid is the fill,
  // and the check lists the repeated words.
  s=call({op:'start',solver:2,revision:2,width:3,height:3,cells:'CATARETEN'.split('')});
  assert.deepEqual(s.diagnostics,[]);
  s=run(call,2);
  assert.equal(s.state,'complete');assert.equal(s.validation.valid,true);
  assert.deepEqual(s.validation.lockedDuplicates,['CAT','ARE','TEN']);
});

test('diagnostics: exhaustive_contradiction has one shape, with the fields of its case at the top and a flat detail',()=>{
  // 1. An area with no lettering (the dead block; brute force for it is in the states test).
  const dead=engine(list(deadBlockWords));
  dead({op:'start',solver:2,revision:1,width:5,height:10,cells:stemCells(),seed:1,policy:off});
  let s=run(dead,1);
  assert.equal(s.state,'impossible');assert.equal(s.diagnostics.length,1);
  checkContradiction(s.diagnostics[0],stemCells(),5);
  assert.equal(s.diagnostics[0].area,true,'this request is ruled out by one area');
  assert.deepEqual(s.diagnostics[0].detail,{type:'area'});
  // 2. Required words that fit one at a time and not together. Both are ten letters, so each
  // needs one of the three long columns, and both end in seven Cs: every stem row would then
  // hold two Cs, and only one three-letter word does (CCA), where seven different ones are needed.
  const pair=['AABCCCCCCC','ABACCCCCCC'];
  let together=0;
  for(const a of stemTens)for(const b of stemTens)for(const c of stemTens){
    const cols=[a,b,c];
    if(new Set(cols).size<3||!pair.every(w=>cols.includes(w)))continue;
    const rows=[3,4,5,6,7,8,9].map(r=>a[r]+b[r]+c[r]);
    if(rows.every(w=>stemThrees.includes(w))&&new Set(rows).size===7)together++;
  }
  assert.equal(together,0,'checked apart from the engine: the two words cannot share the grid');
  const live=engine(list(stemWords));
  live({op:'start',solver:2,revision:1,width:5,height:10,cells:stemCells(),seed:1,policy:off,required:pair});
  s=run(live,1);
  assert.equal(s.state,'impossible');assert.equal(s.solution,null);assert.equal(s.diagnostics.length,1);
  checkContradiction(s.diagnostics[0],stemCells(),5,pair);
  assert.equal(s.diagnostics[0].required,true);assert.equal('word' in s.diagnostics[0],false);
  assert.deepEqual(s.diagnostics[0].detail,{type:'required'});
  // Either word alone is placed, as a whole answer.
  for(const word of pair){
    live({op:'start',solver:2,revision:2,width:5,height:10,cells:stemCells(),seed:1,policy:off,required:[word]});
    const one=run(live,2);
    assert.equal(one.state,'complete');assert.ok(answersOf(one.solution,5).includes(word));checkStemFill(one.solution,stemWords);
  }
  // 3. One required word that fits nowhere: a word of the constructor's own (not in the list)
  // whose letters no crossing word has.
  live({op:'start',solver:2,revision:3,width:5,height:10,cells:stemCells(),seed:1,policy:off,required:['DDDDDDDDDD']});
  s=run(live,3);
  assert.equal(s.state,'impossible');assert.equal(s.diagnostics.length,1);
  checkContradiction(s.diagnostics[0],stemCells(),5,['DDDDDDDDDD']);
  assert.equal(s.diagnostics[0].required,true);assert.equal(s.diagnostics[0].word,'DDDDDDDDDD');
  assert.deepEqual(s.diagnostics[0].detail,{type:'required_unplaceable',word:'DDDDDDDDDD'});
  // 4. A contradiction that surfaces at one answer: no three of these words stack into columns.
  const farm=['CAT','DOG','PIG','FOX','HEN','EMU'];
  assert.deepEqual(squaresOf(farm),[]);
  let call=engine(list(farm));
  call({op:'start',solver:2,revision:1,width:3,height:3,cells:open9(),seed:1});
  s=run(call,1);
  assert.equal(s.state,'impossible');assert.equal(s.diagnostics.length,1);
  checkContradiction(s.diagnostics[0],open9(),3);
  assert.ok('number' in s.diagnostics[0],'this request is ruled out at one answer');
  assert.equal(s.diagnostics[0].message,'No word from the selected word list fits '+s.diagnostics[0].number+(s.diagnostics[0].direction===0?' Across':' Down')+'. Change the blocks or locked letters around it, or use a broader word list.');
  // 5. Words that support every square one at a time and still make no grid: the general case.
  const mix=['ABA','BAB','AAB','BBA','ABB','BAA'];
  assert.deepEqual(squaresOf(mix),[]);
  call=engine(list(mix));
  call({op:'start',solver:2,revision:1,width:3,height:3,cells:open9(),seed:1});
  s=run(call,1);
  assert.equal(s.state,'impossible');assert.equal(s.diagnostics.length,1);
  checkContradiction(s.diagnostics[0],open9(),3);
  // In every case the request ended with a proof and without a fill.
  assert.equal(s.solution,null);assert.equal(s.policyState,'not_found');assert.equal(s.policyReason,'impossible');
});

test('diagnostics: required_no_slot, pangram_impossible, requirements_impossible and locked_repeat each have their fields',()=>{
  // A required word longer than every answer: refused at start, by name.
  let call=engine(dictionary(fillA),synthQuality);
  let s=call({op:'start',solver:2,revision:1,width:6,height:3,cells:open36(),seed:1,required:['ABCDEFG'],policy:dup('off')});
  assert.equal(s.state,'impossible');assert.equal(s.searching,false);assert.equal(s.diagnostics.length,1);
  // The fields the app reads. This entry is written by the Required Words work, which adds a field
  // that says why (`because`, pinned in its own tests); nothing else may appear.
  assert.deepEqual(keys(s.diagnostics[0]).filter(k=>k!=='because'),['message','type','word']);
  assert.equal(s.diagnostics[0].type,'required_no_slot');assert.equal(s.diagnostics[0].word,'ABCDEFG');
  assert.ok(s.diagnostics[0].message.includes('ABCDEFG'),'the message names the word');
  // Letters no answer can hold: the requirement is proved impossible, and the fill is still shown.
  const squareC=['STU','VWX','YZA','SVY','TWZ','UXA'];
  const pangram={pangram:'require',duplication:'off',intensity:'balanced',budgetMs:4000};
  call=engine(list(squareA.concat(squareB)));
  call({op:'start',solver:2,revision:1,width:3,height:3,cells:open9(),seed:1,policy:pangram});
  s=run(call,1);
  assert.equal(s.state,'complete');assert.ok(s.solution);assert.equal(s.policy.qualifies,false);
  assert.equal(s.policyState,'impossible');assert.equal(s.policyReason,'settled_unmet');
  assert.deepEqual(s.diagnostics,[],'the grid has fills: nothing is wrong with the request itself');
  assert.deepEqual(s.policyDiagnostics,[{type:'pangram_impossible',letters:'STUVWXYZ'.split(''),
    message:'No answer that fits the fixed letters and the selected wordlist can hold S, T, U, V, W, X, Y, Z, so no complete fill of this grid can use every letter.'}]);
  // Every letter has an answer somewhere, but no one fill has all 26: every fill was ruled out.
  call=engine(list(squareA.concat(squareB,squareC)));
  call({op:'start',solver:2,revision:1,width:3,height:3,cells:open9(),seed:2,policy:pangram});
  s=run(call,1);
  assert.equal(s.state,'complete');assert.equal(s.policyState,'impossible');assert.equal(s.policy.qualifies,false);
  assert.deepEqual(s.policyDiagnostics.map(keys),[['message','type']]);
  assert.equal(s.policyDiagnostics[0].type,'requirements_impossible');
  // The only fill repeats a word (TEA SET, ART SET): the cause is named.
  call=engine(dictionary(fillA),synthQuality);
  call({op:'start',solver:2,revision:1,width:6,height:3,cells:open36(),seed:3,policy:dup('require')});
  s=run(call,1);
  assert.equal(s.state,'complete');assert.equal(s.policyState,'impossible');assert.equal(s.policy.qualifies,false);
  const repeat=s.policyDiagnostics.find(d=>d.type==='requirements_impossible');
  assert.deepEqual(keys(repeat),['cause','message','type']);assert.equal(repeat.cause,'repeat');
  // Two locked answers of one family (not the same word): the search runs, the fill is shown,
  // and the entry names the family, the answers and their squares.
  call=engine(dictionary(fillA,fillC),synthQuality);
  call({op:'start',solver:2,revision:1,width:6,height:3,cells:typedRows(fillA,2),seed:1,policy:dup('require')});
  s=run(call,1);
  assert.equal(s.state,'complete');assert.equal(s.solution.join(''),fillA.join(''));assert.equal(s.validation.valid,true);
  assert.equal(s.policyState,'impossible');assert.equal(s.policyReason,'locked_repeat');
  assert.deepEqual(s.diagnostics,[]);
  assert.deepEqual(s.policyDiagnostics,[{type:'locked_repeat',
    message:'Locked answers repeat a word (1 Across TEASET, 7 Across ARTSET), so no fill can meet the repeat rule. Unlock one of them or allow the repeat.',
    cells:[0,1,2,3,4,5,6,7,8,9,10,11],
    families:[{key:'SET',answers:[{number:1,direction:0,word:'TEASET',cells:[0,1,2,3,4,5]},{number:7,direction:0,word:'ARTSET',cells:[6,7,8,9,10,11]}]}]}]);
});

// =====================================================================================
// The same word locked twice, in each mode of the repeat rule (C8)
// =====================================================================================

test('a word locked in two answers: required without an allowance ends at once and names them; allowed, preferred or off, the rest is filled and the repeat is reported',()=>{
  // Rows 1 and 3 are locked TEASET; the middle row is open, and NUMBER is the one word that fits it.
  const words=dictionary(['TEASET','NUMBER','TEASET'],fillC);
  const quality={...synthQuality,qualityTokens:synthQuality.qualityTokens+'\nNUMBER;50'};
  const cells='TEASET'.split('').concat(Array(6).fill(' '),'TEASET'.split(''));
  const rows=[[0,1,2,3,4,5],[12,13,14,15,16,17]];
  const begin=extra=>{const call=engine(words,quality);return [call,call({op:'start',revision:1,width:6,height:3,cells,seed:1,...extra})];};
  const lockedRepeat={type:'locked_repeat',
    message:'Locked answers repeat a word (1 Across TEASET, 8 Across TEASET), so no fill can meet the repeat rule. Unlock one of them or allow the repeat.',
    cells:rows.flat(),
    families:[{key:'TEASET',answers:[{number:1,direction:0,word:'TEASET',cells:rows[0]},{number:8,direction:0,word:'TEASET',cells:rows[1]}]}]};
  // Required, no allowance: impossible at once, nothing searched.
  let [call,s]=begin({solver:2,policy:dup('require')});
  assert.equal(s.state,'impossible');assert.equal(s.searching,false);assert.equal(s.steps,0);assert.equal(s.solution,null);
  assert.equal(s.policyState,'not_found');assert.equal(s.policyReason,'locked_repeat');
  assert.deepEqual(s.diagnostics,[lockedRepeat]);
  assert.deepEqual(timeless(call({op:'step',revision:1,budgetMs:20})),timeless(s),'it stays ended');
  // An allowance for another word of the family does not cover the word that is repeated.
  [call,s]=begin({solver:2,policy:dup('require',{allowedRepeats:['SET']})});
  assert.equal(s.state,'impossible');assert.deepEqual(s.diagnostics,[lockedRepeat]);
  // The outcomes below all fill the middle row and keep both locked rows.
  const filled=(extra)=>{
    const [call,first]=begin(extra);
    assert.equal(first.state,'searching');assert.deepEqual(first.diagnostics,[]);
    const end=run(call,1);
    assert.equal(end.state,'complete');assert.equal(end.solution.join(''),'TEASETNUMBERTEASET');
    assert.equal(end.validation.valid,true);assert.deepEqual(end.validation.failures,[]);
    assert.deepEqual(end.validation.lockedDuplicates,['TEASET'],'the check lists the locked repeat');
    assert.deepEqual(end.diagnostics,[]);assert.deepEqual(end.policyDiagnostics,[]);
    // The validate operation gives the same verdict as the reply.
    const v=call({op:'validate',revision:1,solution:end.solution});
    assert.equal(v.valid,true);assert.deepEqual(v.lockedDuplicates,['TEASET']);
    return [call,end];
  };
  const family=f=>[f.key,f.kind,f.reason,f.answers.map(a=>[a.number,a.direction,a.word,a.locked])];
  const both=['TEASET','same',[[1,0,'TEASET',true],[8,0,'TEASET',true]]];
  // Required, with an allowance for the word: the fill qualifies and the repeat is shown as allowed.
  [call,s]=filled({solver:2,policy:dup('require',{allowedRepeats:['TEASET']})});
  assert.equal(s.policy.qualifies,true);assert.equal(s.policyState,'qualified');
  assert.deepEqual(s.policy.duplication.allowed.map(family),[['TEASET','allowed','same',both[2]]]);
  assert.deepEqual(s.policy.duplication.strict,[]);assert.equal(s.policy.duplication.lockedConflicts,0);assert.equal(s.policy.duplication.satisfied,true);
  // Preferred: the fill is kept and the repeat is shown as open (a strict family of locked answers).
  [call,s]=filled({solver:2,policy:dup('prefer')});
  assert.equal(s.policy.qualifies,true,'a preferred rule never blocks a fill');
  assert.deepEqual(s.policy.duplication.strict.map(family),[['TEASET','strict','same',both[2]]]);
  assert.equal(s.policy.duplication.lockedConflicts,1);assert.equal(s.policy.duplication.satisfied,false);
  assert.deepEqual(s.policy.duplication.lockedRepeats.map(f=>[f.key,f.answers.map(a=>a.word)]),[['TEASET',['TEASET','TEASET']]]);
  // Off: no family is reported (the rule is off); the check still lists the repeat.
  [call,s]=filled({solver:2,policy:dup('off')});
  assert.equal(s.policy.qualifies,true);assert.equal(s.policy.duplication.mode,'off');assert.deepEqual(s.policy.duplication.strict,[]);
  // The same fill judged under a required rule (policyReport): valid, and it does not qualify.
  const judged=call({op:'policyReport',revision:1,policy:{pangram:'off',duplication:'require'}});
  assert.equal(judged.validation.valid,true);assert.equal(judged.policy.qualifies,false);
  assert.equal(judged.policy.duplication.lockedConflicts,1);
  // No policy at all behaves like off.
  [call,s]=filled({solver:2});
  assert.equal(s.policy.duplication.mode,'off');
  // A fill that repeats a word in an answer the search chose is still refused, allowance or not.
  [call,s]=begin({solver:2,policy:dup('require',{allowedRepeats:['TEASET']}),cells:'TEASET'.split('').concat(Array(12).fill(' '))});
  const twice=call({op:'validate',revision:1,solution:'TEASETNUMBERTEASET'.split('')});
  assert.equal(twice.valid,false);assert.deepEqual(twice.failures,['duplicate:TEASET']);assert.equal('lockedDuplicates' in twice,false);
  // Requests without "solver":2 keep the 1.0 answer: impossible at start, duplicate_fixed.
  for(const extra of [{},{policy:dup('require')},{policy:dup('require',{allowedRepeats:['TEASET']})}]){
    [call,s]=begin(extra);
    assert.equal(s.state,'impossible');assert.equal(s.searching,false);
    assert.deepEqual(s.diagnostics,[{type:'duplicate_fixed',message:'The same fixed answer appears more than once: TEASET',word:'TEASET',
      cells:rows.flat(),answers:[{number:1,direction:0,cells:rows[0]},{number:8,direction:0,cells:rows[1]}]}]);
  }
});

// =====================================================================================
// The shipped word list
// =====================================================================================

const shipped=()=>({qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt'),
  familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt'),curatedRules:data('curated-rules.txt')});
const exclusions=()=>data('default-exclusions.txt').split(/\r?\n/).map(w=>w.trim()).filter(w=>/^[A-Z]+$/.test(w));
// A 5 x 5 grid without its corners: three- and five-letter answers, ten in all.
const plus=()=>'.   .               .   .'.split('');

test('shipped list: a Curated request refuses an answer only Clean has, before and after questions under Clean, and a Clean request accepts it',()=>{
  const banned=exclusions();
  const curated={banned,profile:'curated',advanced:true},clean={banned};
  const call=engine(data('wordlist.txt'),{...shipped(),...curated});
  // Three-letter words Clean admits and Curated does not, straight from the two word lists.
  const threes=data('wordlist.txt').split(/\r?\n/).map(line=>line.split(';')).filter(([w,score])=>/^[A-Z]{3}$/.test(w)&&Number(score)>=50).map(([w])=>w);
  const admitted=extra=>new Set(call({op:'eligibility',words:threes,...extra}).words.filter(w=>w.eligible).map(w=>w.word));
  const inClean=admitted(clean),inCurated=admitted(curated);
  const cleanOnly=threes.filter(w=>inClean.has(w)&&!inCurated.has(w));
  assert.ok(cleanOnly.length>0,'Clean has three-letter words that Curated leaves out');
  // A Clean fill of an open 3 x 3 grid with one of them in the first row.
  let fill=null,word=null;
  for(const w of cleanOnly.slice(0,40)){
    call({op:'start',solver:2,revision:1,width:3,height:3,cells:w.split('').concat(Array(6).fill(' ')),seed:1,policy:off,...clean});
    const s=run(call,1);
    if(s.state==='complete'){fill=s.solution;word=w;break;}
  }
  assert.ok(fill,'one of them heads a Clean fill');
  // The Curated request, all squares open, so the answer is the search's to choose and must be in the list.
  const start=call({op:'start',solver:2,revision:2,width:3,height:3,cells:open9(),seed:1,policy:off,...curated});
  assert.equal(start.eligibleEntries,call.loaded.eligibleEntries);
  const view=()=>({validate:call({op:'validate',revision:2,solution:fill}),total:call({op:'candidates',revision:2,cell:0,direction:0,limit:5}).total,
    entries:call({op:'snapshot'}).eligibleEntries,report:call({op:'policyReport',revision:2,solution:fill,policy:{}}).validation});
  const before=view();
  assert.equal(before.validate.valid,false);assert.ok(before.validate.failures.includes('ineligible:'+word));
  assert.equal(before.total,inCurated.size,'candidates are the Curated three-letter words');
  // Questions under Clean, as the reviewed reproduction asked them.
  assert.deepEqual(call({op:'eligibility',words:[word],...clean}).words,[{word,eligible:true}]);
  assert.deepEqual(view(),before,'after eligibility under Clean');
  assert.equal(call({op:'dictionaryInfo',...clean}).eligibleEntries,call({op:'eligibility',words:[],...clean}).eligibleEntries);
  assert.equal(call({op:'qualityReview',width:3,height:3,cells:open9(),solution:fill,...clean}).ok,true);
  assert.deepEqual(view(),before,'after dictionaryInfo and qualityReview under Clean');
  // The other way round: a Clean request accepts the fill, whatever is asked under Curated.
  call({op:'start',solver:2,revision:3,width:3,height:3,cells:open9(),seed:1,policy:off,...clean});
  assert.equal(call({op:'validate',revision:3,solution:fill}).valid,true);
  assert.deepEqual(call({op:'eligibility',words:[word],...curated}).words,[{word,eligible:false}]);
  assert.equal(call({op:'validate',revision:3,solution:fill}).valid,true);
  assert.equal(call({op:'candidates',revision:3,cell:0,direction:0,limit:5}).total,inClean.size);
});

for(const current of [false,true])
test((current?'1.1.1':'1.1.0')+' shipped list: a Familiar fill search and a Curated theme search give the same replies with questions under other lists between their steps',()=>{
  const banned=exclusions();
  const familiar={banned,familiarOnly:true,advanced:true},curated={banned,profile:'curated',advanced:true},clean={banned};
  // Questions under two lists that are not the search's own. None of them reads the clock, so
  // with the counted clock an undisturbed engine and a disturbed one must reply alike, step for step.
  const questions=(call,one,two)=>{
    for(const q of [
      {op:'eligibility',words:['OBOE','EPEE'],...one},
      {op:'dictionaryInfo',...one},
      {op:'wordQuality',words:['OBOE','EPEE'],...two},
      {op:'qualityReview',width:3,height:3,cells:open9(),solution:'ABCDEFGHI'.split(''),...two},
      {op:'profileStats'},
    ])assert.equal(call(q).ok,true);
  };
  const layout=JSON.parse(fs.readFileSync(new URL('../../fixtures/layout-catalog.json',import.meta.url),'utf8')).templates.find(t=>t.id==='open-15-4');
  const cells15=layout.rows.flatMap(r=>r.split('').map(c=>c==='#'?'.':' '));
  const audit=JSON.parse(fs.readFileSync(new URL('../../fixtures/layout-audit.json',import.meta.url),'utf8'));
  const checked=audit.layouts[layout.id].fills.find(f=>f.valid.includes('curated')).rows.join('').replaceAll('#','.').split('');
  const themeWord=current?answersOf(checked,15)[0]:'JUKEBOX';
  const rules=current?data('curated-rules.txt'):fs.readFileSync(new URL('../../tests/fixtures/vocabulary-1.1.0/curated-rules.txt',import.meta.url),'utf8');
  const requests=[
    [{op:'start',solver:2,revision:1,width:5,height:5,cells:plus(),seed:1,policy:{pangram:'off',duplication:'require',intensity:'quick',budgetMs:3000},...familiar},'step',[clean,curated]],
    [{op:'themeStart',revision:2,themeWords:[themeWord],layouts:[{id:layout.id,name:layout.name,width:15,height:15,cells:cells15,...(current?{warmSolution:checked}:{})}],maxResults:current?2:1,maxAttempts:3,seed:1,...curated},'themeStep',[clean,familiar]],
  ];
  const drive=disturb=>{
    const call=engine(data('wordlist.txt'),{...shipped(),curatedRules:rules,...familiar});
    const out=[];
    for(const [start,stepOp,foreign] of requests){
      let s=call(start);
      assert.equal(s.ok,true,s.error);
      const replies=[s];
      for(let n=0;s.searching&&n<20000;n++){
        if(disturb)questions(call,...foreign);
        s=call({op:stepOp,revision:start.revision,budgetMs:current?1:20});
        replies.push(s);
      }
      assert.equal(s.searching,false);
      out.push(replies);
    }
    return [call,out];
  };
  const [plain,quiet]=drive(false),[,noisy]=drive(true);
  for(let r=0;r<requests.length;r++){
    assert.ok(quiet[r].length>2,'the search took steps');
    assert.equal(noisy[r].length,quiet[r].length,'the same number of steps');
    for(let i=0;i<quiet[r].length;i++)assert.deepEqual(noisy[r][i],quiet[r][i],requests[r][1]+' reply '+i);
  }
  // The fill is a Familiar fill: every answer is in the Familiar list (asked of the undisturbed engine).
  const end=quiet[0][quiet[0].length-1];
  assert.equal(end.state,'complete');assert.equal(end.validation.valid,true);
  const answers=answersOf(end.solution,5);
  assert.equal(answers.length,10);
  assert.deepEqual(plain({op:'eligibility',words:answers,...familiar}).words.filter(w=>!w.eligible),[]);
  // The theme search placed its answer and filled around it with Curated words.
  const themed=quiet[1][quiet[1].length-1];
  assert.equal(themed.state,'complete');assert.ok(themed.results.length>=1);
  const all=answersOf(themed.results[0].solution,15);
  assert.ok(all.includes(themeWord));
  assert.deepEqual(plain({op:'eligibility',words:all.filter(w=>w!==themeWord),...curated}).words.filter(w=>!w.eligible),[]);
});

test('shipped list: one more ban, one rating or a ban taken back patches a kept profile, and the result is the profile a whole build gives',()=>{
  const banned=exclusions().concat('LANTERN');
  const base={banned,profile:'curated',advanced:true};
  const call=engine(data('wordlist.txt'),{...shipped(),...base});
  const counted=['built','derived','hits','lengthsBuilt','lengthsShared','lexiconsBuilt','lexiconsDerived'];
  let revision=0;
  const cost=settings=>{
    const before=call({op:'profileStats'});
    const s=call({op:'start',solver:2,revision:++revision,width:5,height:5,cells:plus(),seed:1,policy:off,...settings});
    assert.equal(s.ok,true,s.error);
    call({op:'cancel',revision});
    const after=call({op:'profileStats'}),delta={};
    for(const k of counted)if(after[k]!==before[k])delta[k]=after[k]-before[k];
    return delta;
  };
  const same={eligible:true,index:true,lexicon:true};
  const audit=settings=>call({op:'profileStats',audit:true,...settings}).audit;
  const lengths=call({op:'profileStats'}).lengthsBuilt;
  assert.ok(lengths>=15,'one index part per word length of the list: '+lengths);
  assert.deepEqual(cost(base),{hits:1,lexiconsBuilt:1},'the first 1.1 request builds the lexicon');
  assert.deepEqual(audit(base),same,'the index built at load is the one the Crosshare builder gives');
  // Words the list has, to ban and to rate.
  const has=call({op:'eligibility',words:['OBOE','AREA','ERASE','AIRPORT','ELEPHANT'],...base}).words;
  assert.deepEqual(has.map(w=>w.eligible),[true,true,true,true,true]);
  // One more banned word: only its length is built again.
  const oneBan={...base,banned:banned.concat('OBOE')};
  assert.deepEqual(cost(oneBan),{derived:1,lengthsBuilt:1,lengthsShared:lengths-1,lexiconsDerived:1});
  assert.deepEqual(audit(oneBan),same);
  assert.equal(call({op:'eligibility',words:['OBOE'],...oneBan}).words[0].eligible,false);
  // One rating, on top of that ban.
  const rated={...oneBan,ratings:{preferred:['AIRPORT'],discouraged:['ERASE']}};
  assert.deepEqual(cost(rated),{derived:1,lengthsBuilt:2,lengthsShared:lengths-2,lexiconsDerived:1});
  assert.deepEqual(audit(rated),same);
  // Default exclusions taken back: each word returns exactly when a whole build admits it. The
  // one chosen here is a word the list would have (asked under the same settings with no ban).
  const returned=call({op:'eligibility',words:banned,...base,banned:[]}).words.filter(w=>w.eligible).map(w=>w.word)[0];
  assert.ok(returned,'some default exclusion is a word of the list');
  const fewer={...base,banned:banned.filter(w=>w!==returned)};
  const delta=cost(fewer);
  assert.equal(delta.derived,1);assert.equal(delta.built,undefined,'no whole build');
  assert.deepEqual(audit(fewer),same);
  assert.deepEqual(call({op:'eligibility',words:[returned,'OBOE'],...fewer}).words.map(w=>w.eligible),[true,true]);
  // The first settings again. Their profile may have been dropped at the bound by now; it is then
  // made again from a kept one, never from nothing, and is the same profile.
  const again=cost(base);
  assert.equal(again.built,undefined);assert.equal((again.hits||0)+(again.derived||0),1);
  assert.deepEqual(audit(base),same);
  assert.equal(call({op:'eligibility',words:[returned],...base}).words[0].eligible,false);
});

test('shipped list: every reply carries the check and the report of the fill it shows, and while that fill falls short the request says it is still searching',t=>{
  const banned=exclusions();
  const familiar={banned,familiarOnly:true};
  const call=engine(data('wordlist.txt'),{...shipped(),...familiar});
  const layout=JSON.parse(fs.readFileSync(new URL('../../fixtures/layout-catalog.json',import.meta.url),'utf8')).templates.find(t=>t.id==='open-15-4');
  const cells=layout.rows.flatMap(r=>r.split('').map(c=>c==='#'?'.':' '));
  // The first fill of a search with both rules off. It is then shown as hints to a request that
  // requires a pangram and no repeats, so the fills that request shows first need not qualify.
  let s=call({op:'start',solver:2,revision:1,width:15,height:15,cells,seed:1,policy:{pangram:'off',duplication:'off',intensity:'quick',budgetMs:3000},...familiar});
  for(let n=0;s.searching&&!s.solution&&n<20000;n++)s=call({op:'step',revision:1,budgetMs:20});
  assert.ok(s.solution,'a first fill');
  const hints=s.solution;
  const policy={pangram:'require',duplication:'require',intensity:'quick',budgetMs:600};
  s=call({op:'start',solver:2,revision:2,width:15,height:15,cells,hints,seed:1,policy,...familiar});
  assert.equal(s.state,'searching');
  let shown=0,short=0,serial=null;
  for(let n=0;n<20000;n++){
    assert.equal(s.searching,s.state==='searching'||s.state==='filled');
    if(!s.solution){
      assert.equal(s.validation,null);assert.equal(s.policy,null);
      assert.equal(s.policyState,s.searching?'searching':'not_found');
    }else{
      // What the reply says about the requirements follows from the fill it shows: qualified when
      // the fill meets them, else still searching while the search runs and not_found after it
      // (impossible only with a proof, which this request never has).
      assert.equal(s.validation.valid,true);
      assert.equal(s.policyState,s.policy.qualifies?'qualified':s.searching?'searching':'not_found');
      if(s.searching&&!s.policy.qualifies)short++;
      if(s.resultSerial!==serial){
        // A new fill. The separate check and report of this very fill are the ones in the reply.
        serial=s.resultSerial;shown++;
        const again=call({op:'policyReport',solution:s.solution,policy});
        assert.deepEqual(again.policy,s.policy);assert.deepEqual(again.validation,s.validation);
        // And read off the squares here: the letters the report calls missing are the ones the fill lacks.
        const letters=new Set(s.solution.join('').replace(/[^A-Z]/g,''));
        assert.deepEqual(s.policy.pangram.missing,'ABCDEFGHIJKLMNOPQRSTUVWXYZ'.split('').filter(c=>!letters.has(c)));
        assert.equal(s.policy.qualifies,s.policy.pangram.satisfied&&s.policy.duplication.satisfied);
        if(s.policy.qualifies)assert.deepEqual(s.policy.pangram.missing,[]);
        // The locked squares (here only the blocks) are as given.
        for(let i=0;i<cells.length;i++)assert.equal(s.solution[i]==='.',cells[i]==='.');
      }
    }
    if(!s.searching)break;
    s=call({op:'step',revision:2,budgetMs:20});
  }
  assert.equal(s.searching,false);assert.equal(s.state,'complete');assert.ok(shown>=1);
  assert.deepEqual(s.policyDiagnostics,[]);
  // How it ended says the same thing as the report.
  assert.ok(['settled','settled_unmet','budget','budget_unmet'].includes(s.policyReason),s.policyReason);
  assert.equal(['settled','budget'].includes(s.policyReason),s.policy.qualifies);
  // How many replies show a fill that falls short is printed, not asserted: it depends on the
  // route the search takes, and a search that reaches a qualifying fill at once shows none.
  t.diagnostic('fills shown: '+shown+'; replies showing a fill that falls short while searching: '+short);
});
