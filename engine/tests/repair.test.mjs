import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
import {benchmarkProfile} from '../tools/benchmark-profile.mjs';
const root=new URL('../../',import.meta.url).pathname;
const source=fs.readFileSync(root+'engine/dist/crossword-engine.js','utf8');
const read=file=>fs.readFileSync(root+file,'utf8');

// A counted virtual clock (8 calls per millisecond, as in fill-baseline) makes budgets reproducible.
function engine(load,virtual=false) {
  const ctx=vm.createContext({});
  if(virtual)vm.runInContext(`(()=>{const Real=Date;let calls=0;const now=()=>Math.floor(calls++/8);
    globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};})();`,ctx);
  vm.runInContext(source,ctx);
  const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));
  const loaded=call(typeof load==='string'?{op:'loadDictionary',text:load}:load);
  assert.equal(loaded.ok,true,loaded.error);
  return call;
}
function run(call,args,maxSteps=200000) {
  let s=call({op:'repairStart',...args});assert.equal(s.ok,true,s.error);
  for(let n=0;s.searching&&n<maxSteps;n++)s=call({op:'repairStep',revision:args.revision,budgetMs:18});
  return s;
}
const squareA=['ABC','DEF','GHI','ADG','BEH','CFI'],squareB=['JKL','MNO','PQR','JMP','KNQ','LOR'];
const words=squareA.concat(squareB).map(w=>w+';50').join('\n');
const grid=typed=>{const cells=Array(9).fill(' ');for(const [i,c] of Object.entries(typed))cells[i]=c;return cells;};
const tiny={width:3,height:3};

// Rebuild every answer from the proposed fill with this file's own code and the raw assets.
function independentCheck(width,cells,protectedCells,proposal,eligible) {
  const s=proposal.solution,changed=new Set(proposal.changedCells);
  for(const i of protectedCells)assert.equal(s[i],cells[i],'protected square '+i+' changed');
  for(let i=0;i<cells.length;i++){
    if(cells[i]==='.')assert.equal(s[i],'.');
    else{assert.match(s[i],/^[A-Z]$/);if(cells[i]!==' '&&!changed.has(i))assert.equal(s[i],cells[i]);}
  }
  for(const i of changed)assert.notEqual(s[i],cells[i]);
  const used=new Set(),height=cells.length/width;
  for(let i=0;i<cells.length;i++)for(const [dx,dy] of [[1,0],[0,1]]){
    const x=i%width,y=Math.floor(i/width);if(cells[i]==='.')continue;
    if(dx?x>0&&cells[i-1]!=='.':y>0&&cells[i-width]!=='.')continue;
    const run=[];for(let xx=x,yy=y;xx<width&&yy<height&&cells[yy*width+xx]!=='.';xx+=dx,yy+=dy)run.push(yy*width+xx);
    const word=run.map(j=>s[j]).join('');
    assert.ok(!used.has(word),'duplicate '+word);used.add(word);
    const typed=run.every(j=>cells[j]!==' '&&s[j]===cells[j]);
    if(!typed)assert.ok(eligible(word),'ineligible '+word);
  }
}
const tinyEligible=w=>squareA.includes(w)||squareB.includes(w);

test('a protected crossing square is never changed, and the least disruptive change ranks first',()=>{
  const cells=grid({0:'A',1:'K',2:'L'});
  // Unprotected, changing the single letter A gives the J square.
  const free=run(engine(words),{revision:1,...tiny,cells,protectedCells:[]});
  assert.equal(free.state,'complete');
  assert.deepEqual(free.proposals[0].changedCells,[0]);assert.equal(free.proposals[0].disruption.letters,1);
  for(const p of free.proposals)independentCheck(3,cells,[],p,tinyEligible);
  // Protecting square 0, where 1-Across and 1-Down cross, forces the two-letter change instead.
  const locked=run(engine(words),{revision:2,...tiny,cells,protectedCells:[0]});
  assert.equal(locked.state,'complete');assert.deepEqual(locked.scope.protectedCells,[0]);
  for(const p of locked.proposals){
    assert.equal(p.solution[0],'A');assert.ok(!p.changedCells.includes(0));assert.deepEqual(p.protectedCells,[0]);
    assert.equal(p.verified,true);assert.equal(p.verification.valid,true);
    independentCheck(3,cells,[0],p,tinyEligible);
  }
  assert.equal(locked.proposals[0].disruption.letters,2);
  assert.ok(['ABC','ADG'].includes(locked.proposals[0].changes.find(c=>c.before==='AKL').after));
  assert.ok(locked.proposals.every((p,i,a)=>!i||a[i-1].disruption.letters<=p.disruption.letters));
});

test('single-answer changes are all tried before any combination',()=>{
  // No one answer can be freed to make this fillable; freeing two can.
  const cells=grid({0:'A',2:'L',4:'N',8:'I'});
  const s=run(engine(words),{revision:3,...tiny,cells});
  assert.equal(s.state,'complete');
  assert.equal(s.tried.singles,s.tried.totalSingles);assert.ok(s.tried.pairs>=1);
  assert.ok(s.provenImpossible>=s.tried.totalSingles+1,'the unchanged grid and every single change were ruled out first');
  const p=s.proposals[0];independentCheck(3,cells,[],p,tinyEligible);
  // The closest fills (ABC keeping 0 and 8, or JKL keeping 2 and 4) each change two squares that
  // share no answer, so the best repair changes exactly two letters and none changes fewer.
  assert.equal(p.disruption.letters,2);assert.ok(p.released.length>=2);
  assert.ok(s.proposals.every(q=>q.disruption.letters>=2));
  // A single change is enough here, so no combination is tried.
  const one=run(engine(words),{revision:4,...tiny,cells:grid({0:'A',8:'R'})});
  assert.equal(one.tried.pairs,0);assert.equal(one.proposals[0].disruption.letters,1);
});

test('nothing changes when every typed letter is protected, and maxChanges limits the scope',()=>{
  const cells=grid({0:'A',8:'R'});
  const s=run(engine(words),{revision:5,...tiny,cells,protectedCells:[0,8]});
  assert.equal(s.state,'nothing_to_change');assert.equal(s.proposals.length,0);
  assert.match(s.diagnostics[0].message,/protected/);
  const singles=run(engine(words),{revision:6,...tiny,cells:grid({0:'A',2:'L',4:'N',8:'I'}),maxChanges:1});
  assert.equal(singles.state,'no_repair_found');assert.equal(singles.tried.pairs,0);assert.equal(singles.unresolved,0);
  assert.equal(singles.diagnostics.at(-1).type,'repair_ruled_out');
});

test('stale requests are refused, cancellation stops work and a new edit replaces the search',()=>{
  const call=engine(words);
  let s=call({op:'repairStart',revision:7,...tiny,cells:grid({0:'A',2:'L',4:'N',8:'I'})});
  assert.equal(s.searching,true);
  s=call({op:'repairStep',revision:6,budgetMs:5});assert.equal(s.stale,true);
  s=call({op:'repairCancel',revision:6});assert.equal(s.stale,true);assert.notEqual(s.state,'cancelled');
  s=call({op:'repairCancel',revision:7});assert.equal(s.state,'cancelled');assert.equal(s.searching,false);
  const after=call({op:'repairStep',revision:7,budgetMs:5});assert.equal(after.state,'cancelled');assert.equal(after.tried.attempts,s.tried.attempts);
  // An ordinary edit starts a new search and retires the repair session entirely.
  assert.equal(call({op:'start',revision:8,...tiny,cells:Array(9).fill(' ')}).ok,true);
  assert.equal(call({op:'repairStep',revision:7}).ok,false);
});

test('a filled grid that only needed more search is reported as fillable without changes',()=>{
  const s=run(engine(words),{revision:9,...tiny,cells:grid({0:'A'})});
  assert.equal(s.state,'fillable_as_is');assert.equal(s.proposals.length,0);assert.equal(s.fillableAsIs.solution[0],'A');
});

// Real vocabulary on both production sizes. One complete typed answer is protected; its crossing
// answer is typed with one wrong letter, so only unprotected letters may change.
const profile=benchmarkProfile(root);
const gate=vm.createContext({tokens:read('data/familiar-tokens.txt'),exceptions:read('data/familiar-exceptions.txt')});
vm.runInContext(read('scripts/data/familiarity.js')+'\nglobalThis.accepts=createFamiliarityGate(tokens,exceptions);',gate);
const scores=new Map();for(const line of read('data/wordlist.txt').split(/\r?\n/)){const [w,s]=line.split(';');if(/^[A-Z]{3,21}$/.test(w))scores.set(w,Math.max(Number(s),scores.get(w)||0));}
const banned=new Set(profile.banned);
const realEligible=w=>(scores.get(w)||0)>=50&&!banned.has(w)&&gate.accepts(w);
function entries(width,cells){
  const out=[],height=cells.length/width;
  for(let i=0;i<cells.length;i++)for(const [dx,dy,dir] of [[1,0,0],[0,1,1]]){
    const x=i%width,y=Math.floor(i/width);if(cells[i]==='.')continue;
    if(dx?x>0&&cells[i-1]!=='.':y>0&&cells[i-width]!=='.')continue;
    const run=[];for(let xx=x,yy=y;xx<width&&yy<height&&cells[yy*width+xx]!=='.';xx+=dx,yy+=dy)run.push(yy*width+xx);
    out.push({dir,cells:run});
  }
  return out;
}
// Type one long answer (protected) and a crossing answer with one wrong letter and its last square
// blank, choosing the wrong letter so the typed grid has provably no fill.
function oneWrongLetter(name,call){
  const f=JSON.parse(read('fixtures/benchmarks/'+name+'-reviewed.json'));
  const all=entries(f.width,f.cells);
  const across=all.filter(e=>e.dir===0).sort((a,b)=>b.cells.length-a.cells.length)[0];
  for(const down of all.filter(e=>e.dir===1&&e.cells.length>=5&&e.cells.some(i=>across.cells.includes(i)))){
    const shared=down.cells.find(i=>across.cells.includes(i));
    if(shared===down.cells.at(-1))continue;
    for(let p=1;p<down.cells.length-1;p++){
      const wrong=down.cells[p];if(wrong===shared)continue;
      for(const letter of 'QXZJ'){
        if(letter===f.solution[wrong])continue;
        const cells=f.cells.slice();
        for(const i of across.cells.concat(down.cells.slice(0,-1)))cells[i]=f.solution[i];
        cells[wrong]=letter;
        if(call({op:'start',revision:1,width:f.width,height:f.height,cells,...profile.start}).state==='impossible')return {f,cells,across,shared,wrong};
      }
    }
  }
  throw Error('No scenario');
}
for(const name of ['daily15','sunday21']){
  test(name+': repair keeps the protected answer and its crossing square, and finds a verified one-letter change',()=>{
    const call=engine(profile.load,true),{f,cells,across,shared,wrong}=oneWrongLetter(name,call);
    const s=run(call,{revision:2,width:f.width,height:f.height,cells,protectedCells:across.cells,...profile.start,budgetMs:60000,perAttemptMs:4000});
    assert.equal(s.state,'complete',JSON.stringify(s.diagnostics));
    assert.ok(s.bottlenecks.length>0&&s.bottlenecks[0].candidates===0);
    for(const p of s.proposals){
      independentCheck(f.width,cells,across.cells,p,realEligible);
      assert.equal(p.solution[shared],cells[shared]);assert.equal(p.verification.valid,true);
    }
    assert.equal(s.proposals[0].disruption.letters,1);assert.deepEqual(s.proposals[0].changedCells,[wrong]);
  });
}

// Three separate QX pairs: freeing one answer or any two leaves at least one pair with no word.
function threeConflicts(name){
  const f=JSON.parse(read('fixtures/benchmarks/'+name+'-reviewed.json'));
  const cells=f.cells.slice(),rows=new Set(),cols=new Set();let placed=0;
  for(const e of entries(f.width,cells).filter(e=>e.dir===0&&e.cells.length>=5)){
    const [a,b]=[e.cells[1],e.cells[2]],r=Math.floor(a/f.width);
    if(rows.has(r)||rows.has(r-1)||rows.has(r+1)||cols.has(a%f.width)||cols.has(b%f.width))continue;
    cells[a]='Q';cells[b]='X';rows.add(r);cols.add(a%f.width);cols.add(b%f.width);
    if(++placed===3)break;
  }
  assert.equal(placed,3);
  return {f,cells};
}
test('sunday21: a limited budget ends truthfully without inventing a repair',()=>{
  const call=engine(profile.load,true),{f,cells,across}=oneWrongLetter('sunday21',call);
  const s=run(call,{revision:3,width:21,height:21,cells,protectedCells:across.cells,...profile.start,budgetMs:100,perAttemptMs:100});
  assert.equal(s.state,'budget_reached');assert.equal(s.proposals.length,0);
  assert.ok(s.tried.attempts<s.tried.totalSingles+1);assert.ok(s.elapsedMs>=100);
  assert.match(s.diagnostics.at(-1).message,/does not prove/);
  void f;
});
test('daily15: with a full budget every single change and pair is ruled out by proof',()=>{
  const {cells}=threeConflicts('daily15');
  const full=run(engine(profile.load,true),{revision:4,width:15,height:15,cells,...profile.start,budgetMs:120000,perAttemptMs:4000});
  assert.equal(full.state,'no_repair_found');assert.equal(full.unresolved,0);
  assert.equal(full.tried.singles,full.tried.totalSingles);assert.equal(full.tried.pairs,full.tried.totalPairs);
  assert.equal(full.provenImpossible,full.tried.attempts);
  assert.equal(full.diagnostics.at(-1).type,'repair_ruled_out');
});
test('sunday21: cancellation mid-search on the large grid stops promptly',()=>{
  const call=engine(profile.load),{cells,across}=oneWrongLetter('sunday21',call);
  let s=call({op:'repairStart',revision:5,width:21,height:21,cells,protectedCells:across.cells,...profile.start,budgetMs:60000,skipAsIs:true});
  s=call({op:'repairStep',revision:5,budgetMs:10});assert.equal(s.searching,true);
  const began=Date.now();s=call({op:'repairCancel',revision:5});
  assert.ok(Date.now()-began<50);assert.equal(s.state,'cancelled');assert.equal(s.searching,false);
  assert.equal(call({op:'repairStep',revision:5,budgetMs:10}).tried.attempts,s.tried.attempts);
});
