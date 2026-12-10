// CrossStudio 1.1 app wiring on the solver-2 path: `settle` (keep a chosen fill exactly instead of
// searching again), the lock-model request shapes the app sends (stage 1: entered letters as a
// temporary scope; stage 2 and explicit searches: locked letters only, everything shown as hints),
// conflicting locks, and `candidates` with the letters to match supplied by the app.
// Synthetic 3 x 6 fixtures make every expected fill exact.
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
const source=fs.readFileSync(new URL('../dist/crossword-engine.js',import.meta.url),'utf8');

function engine(words,load={}) {
  const ctx=vm.createContext({});
  vm.runInContext(source,ctx);
  const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));
  const loaded=call({op:'loadDictionary',text:words,...load});
  assert.equal(loaded.ok,true,loaded.error);
  return call;
}
function run(call,revision,maxSteps=400000) {
  let s=call({op:'snapshot'}),steps=0;
  while(s.searching&&steps++<maxSteps)s=call({op:'step',revision,budgetMs:20});
  assert.equal(s.searching,false,'the search ended');
  return s;
}
const rowsToWords=rows=>{const cols=[];for(let c=0;c<6;c++)cols.push(rows.map(r=>r[c]).join(''));return rows.concat(cols);};
const fillA=['TEASET','ARTSET','QWERTY'];   // TEA SET and ART SET share SET: a strict repeat
const fillC=['TEASET','BOXTOP','NUMBER'];   // keeps TEA SET without another SET
const fillD=['TEASET','BOXTOP','NUMBAT'];   // differs from fillC only in the last row
const dictionary=(...fills)=>Array.from(new Set(fills.flatMap(rowsToWords))).map(w=>w+';50').join('\n');
const synthQuality={qualityTokens:'TEA;50\nSET;56\nART;53\nBOX;50\nTOP;55',phraseLemmas:'TEA SET\nART SET\nBOX TOP',scoreCorrections:''};
const open36=()=>Array(18).fill(' ');
const typedRows=(rows,count)=>{const cells=open36();for(let r=0;r<count;r++)for(let c=0;c<6;c++)cells[r*6+c]=rows[r][c];return cells;};
const flat=rows=>rows.join('').split('');
const rowsOf=s=>[0,1,2].map(r=>s.solution.slice(r*6,r*6+6).join(''));
const dup=(level,extra={})=>({pangram:'off',duplication:level,intensity:'balanced',budgetMs:4000,...extra});
const start36=(call,extra)=>call({op:'start',solver:2,revision:1,width:6,height:3,cells:open36(),seed:1,...extra});

test('without settle a shown fill that misses the requirement is searched again and replaced',()=>{
  const call=engine(dictionary(fillA,fillC),synthQuality);
  const started=start36(call,{cells:typedRows(fillA,1),hints:flat(fillA),policy:dup('require')});
  assert.equal(started.searching,true,'a search starts');
  const s=run(call,1);
  assert.deepEqual(rowsOf(s),fillC,'the search leaves the hinted fill for one without the repeat');
  assert.equal(s.policy.duplication.strictConflicts,0);
});

test('settle keeps a chosen fill exactly, reports it with its policy report and does not search',()=>{
  const call=engine(dictionary(fillA,fillC),synthQuality);
  const s=start36(call,{cells:typedRows(fillA,1),hints:flat(fillA),settle:true,policy:dup('require')});
  assert.equal(s.state,'complete');
  assert.equal(s.searching,false,'nothing is searched');
  assert.equal(s.phase,'settled');
  assert.deepEqual(rowsOf(s),fillA,'the chosen fill is kept letter for letter');
  assert.equal(s.validation.valid,true,'it passed the separate check for this request');
  assert.equal(s.policy.qualifies,false,'its policy report is the real one: the repeat is still reported');
  assert.equal(s.policy.duplication.strictConflicts,1);
  assert.equal(s.policyState==='searching',false);
  assert.equal(s.alternativesCount,1,'the settled fill is the one alternative on record');
  // Stepping a settled request changes nothing.
  const again=call({op:'step',revision:1,budgetMs:20});
  assert.equal(again.searching,false);
  assert.deepEqual(rowsOf(again),fillA);
  assert.equal(again.resultSerial,s.resultSerial);
  // The engine answers questions about the settled grid as for any finished search.
  const alternatives=call({op:'alternatives',revision:1}).alternatives;
  assert.equal(alternatives.length,1);
  assert.equal(alternatives[0].current,true);
});

test('settle with locked letters only keeps a fill whose unlocked letters are all hints',()=>{
  // Stage 2 and explicit searches send only locks as cells. Nothing is locked here, so every letter
  // of the chosen fill is a hint; settle still keeps it exactly.
  const call=engine(dictionary(fillA,fillC),synthQuality);
  const s=start36(call,{hints:flat(fillC),settle:true,policy:dup('require')});
  assert.equal(s.state,'complete');
  assert.equal(s.searching,false);
  assert.deepEqual(rowsOf(s),fillC);
  assert.equal(s.policy.qualifies,true);
});

test('settle is ignored when the hints are not a complete checked fill for the request',()=>{
  // An incomplete hint: searched as usual.
  let call=engine(dictionary(fillA,fillC),synthQuality);
  const partial=flat(fillC);partial[17]=' ';
  let s=start36(call,{hints:partial,settle:true,policy:dup('require')});
  assert.equal(s.searching,true,'an incomplete hint is searched');
  s=run(call,1);
  assert.equal(s.validation.valid,true);
  // A hint with a word outside the word list: searched as usual, and the result is a checked fill.
  call=engine(dictionary(fillA,fillC),synthQuality);
  const wrong=flat(fillC);wrong[17]='X';
  s=start36(call,{hints:wrong,settle:true,policy:dup('require')});
  assert.equal(s.searching,true,'a hint that fails the check is searched');
  s=run(call,1);
  assert.deepEqual(rowsOf(s),fillC);
  // A hint that contradicts a locked letter: the lock wins and the hint is searched.
  call=engine(dictionary(fillA,fillC,fillD),synthQuality);
  const locked=open36();locked[17]='T';
  s=start36(call,{cells:locked,hints:flat(fillC),settle:true,policy:dup('require')});
  assert.equal(s.searching,true,'a hint that changes a locked letter is not kept');
  s=run(call,1);
  assert.equal(s.solution[17],'T','the locked letter holds');
  assert.deepEqual(rowsOf(s),fillD);
  // reroll asks for a new fill: settle does not apply.
  call=engine(dictionary(fillA,fillC),synthQuality);
  s=start36(call,{hints:flat(fillA),settle:true,reroll:true,policy:dup('require')});
  assert.equal(s.searching,true,'New fill is never settled');
  // A banned word in the hint: the fill no longer passes, so it is searched.
  call=engine(dictionary(fillA,fillC,fillD),synthQuality);
  s=call({op:'start',solver:2,revision:1,width:6,height:3,cells:open36(),hints:flat(fillC),settle:true,seed:1,banned:['NUMBER'],policy:dup('require')});
  assert.equal(s.searching,true,'a declined word in the shown fill is searched again');
  s=run(call,1);
  assert.deepEqual(rowsOf(s),fillD,'the declined word is not put back');
});

test('the lock model on the wire: entered letters hold in stage 1 and are replaceable in stage 2',()=>{
  // Stage 1: the entered row ARTSET is part of cells. With TEASET entered too, every fill repeats SET.
  let call=engine(dictionary(fillA,fillC),synthQuality);
  let s=start36(call,{cells:typedRows(fillA,2),hints:flat(fillA),policy:dup('require')});
  s=run(call,1);
  assert.deepEqual(rowsOf(s),fillA,'stage 1 keeps every entered letter');
  assert.equal(s.policy.qualifies,false,'so the requirement cannot be met');
  // Stage 2: only the locked row TEASET is in cells; the entered row ARTSET is a hint and is replaced.
  call=engine(dictionary(fillA,fillC),synthQuality);
  s=start36(call,{cells:typedRows(fillA,1),hints:flat(fillA),policy:dup('require')});
  s=run(call,1);
  assert.deepEqual(rowsOf(s),fillC,'stage 2 replaces the unlocked entered answer');
  assert.equal(s.policy.qualifies,true);
  assert.deepEqual(s.solution.slice(0,6),flat(fillA).slice(0,6),'the locked answer is untouched');
});

test('two locks that conflict are reported, never silently released',()=>{
  // The same word locked twice can never be a valid fill.
  const call=engine(dictionary(fillA,fillC),synthQuality);
  const cells=open36();for(let c=0;c<6;c++){cells[c]='TEASET'[c];cells[12+c]='TEASET'[c];}
  const s=start36(call,{cells,policy:dup('require')});
  assert.equal(s.state,'impossible');
  assert.equal(s.searching,false);
  assert.equal(s.solution,null);
  // A 1.1 request names two locked copies of one answer as locked_repeat (1.0 requests keep duplicate_fixed).
  const d=s.diagnostics.find(x=>x.type==='locked_repeat');
  assert.ok(d,'the conflict is named');
  assert.deepEqual(d.cells.slice().sort((a,b)=>a-b),[0,1,2,3,4,5,12,13,14,15,16,17],'with the squares of both locked answers');
  // Two locked answers of one repeated-word family: the fill is shown and the policy says why it cannot qualify.
  const family=engine(dictionary(fillA,fillC),synthQuality);
  const t=start36(family,{cells:typedRows(fillA,2),hints:flat(fillA),settle:true,policy:dup('require')});
  assert.equal(t.state,'complete');
  assert.equal(t.policy.qualifies,false);
  assert.equal(t.policy.duplication.lockedConflicts>=1||t.policy.duplication.lockedRepeats.length>=1,true,'the repeat between locked answers is reported as locked');
  assert.ok(t.policyDiagnostics.some(x=>x.type==='locked_repeat'),'with the locked_repeat diagnostic');
});

test('candidates can match letters supplied by the app instead of the running search',()=>{
  const call=engine(dictionary(fillA,fillC,fillD),synthQuality);
  // The running search holds only the first row (a lock).
  let s=start36(call,{cells:typedRows(fillC,1),hints:flat(fillC),settle:true,policy:dup('off')});
  assert.equal(s.state,'complete');
  // With the search's own letters the last row is all open: every other six-letter word matches.
  const open=call({op:'candidates',revision:1,cell:12,direction:0,limit:100});
  assert.equal(open.pattern,'      ');
  assert.ok(open.candidates.some(c=>c.word==='NUMBER'&&c.verified===true),'the shown word is marked as verified');
  assert.ok(open.total>2);
  // The app asks with the entered letters on screen: N U M B in the last row.
  const entered=typedRows(fillC,1);for(let c=0;c<4;c++)entered[12+c]='NUMB'[c];
  const narrowed=call({op:'candidates',revision:1,cell:12,direction:0,limit:100,cells:entered});
  assert.equal(narrowed.pattern,'NUMB  ');
  assert.deepEqual(narrowed.candidates.map(c=>c.word).sort(),['NUMBAT','NUMBER']);
  assert.equal(narrowed.revision,1,'the running search is not disturbed');
  assert.deepEqual(rowsOf(call({op:'snapshot'})),fillC);
  // A fully entered answer elsewhere is not offered again.
  const used=typedRows(fillC,1);for(let c=0;c<6;c++)used[6+c]='NUMBER'[c];
  const rest=call({op:'candidates',revision:1,cell:12,direction:0,limit:100,cells:used});
  assert.equal(rest.candidates.some(c=>c.word==='NUMBER'),false,'a word already entered elsewhere is left out');
  // The letters must use the current layout, and a stale revision is refused as before.
  const blocked=entered.slice();blocked[5]='.';
  assert.equal(call({op:'candidates',revision:1,cell:12,direction:0,cells:blocked}).ok,false);
  assert.equal(call({op:'candidates',revision:7,cell:12,direction:0,cells:entered}).stale,true);
});
