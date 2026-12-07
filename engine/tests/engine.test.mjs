import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
const source=fs.readFileSync(new URL('../dist/crossword-engine.js',import.meta.url),'utf8');
function engine(words) {
  const ctx=vm.createContext({});vm.runInContext(source,ctx);
  const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));
  assert.equal(call({op:'loadDictionary',text:words}).ok,true);
  return call;
}
// A crossing word square with distinct Across and Down answers.
const words='CAT;50\nARE;50\nTEN;50\nCAT;50\nART;50\nTEE;50\nCAN;50\nCAR;40\nRAT;40\nERA;40\n';
function until(call,revision,maxMs=2000) {
  const start=Date.now();let s=call({op:'snapshot'});
  while(s.searching&&Date.now()-start<maxMs)s=call({op:'step',revision,budgetMs:10});
  return s;
}
test('the adapted solver actually constructs a complete crossing grid',()=>{
  const call=engine('SIR;50\nORE;50\nNAP;50\nSON;50\nIRA;50\nREP;50\n');
  const cells=Array(9).fill(' ');cells[0]='S';cells[2]='R';
  call({op:'start',revision:1,width:3,height:3,cells});
  const s=until(call,1);
  assert.equal(s.state,'complete');assert.equal(s.validation.valid,true);
  assert.equal(s.validation.manualExceptions,0);assert.equal(s.solution[0],'S');assert.equal(s.solution[2],'R');
  const answers=[];
  for(let r=0;r<3;r++)answers.push(s.solution.slice(r*3,r*3+3).join(''));
  for(let c=0;c<3;c++)answers.push([0,1,2].map(r=>s.solution[r*3+c]).join(''));
  assert.equal(new Set(answers).size,6);
  assert.ok(s.candidateVisits>0);
});
test('all automatic words are independently checked; manual letters remain fixed',()=>{
  const call=engine(words);
  const cells=['C','A','T','A','R','E','N','T','E'];
  // Explicit fixed theme words are accepted even if absent from dictionary.
  let s=call({op:'start',revision:1,width:3,height:3,cells});
  s=until(call,1);
  assert.equal(s.state,'complete');assert.deepEqual(s.solution,cells);
  assert.equal(s.validation.valid,true);
  const corrupt=cells.slice();corrupt[0]='B';
  assert.equal(call({op:'validate',solution:corrupt}).valid,false);
});
test('pattern contradictions are proved only against the configured dictionary',()=>{
  const call=engine(words);
  const s=call({op:'start',revision:3,width:3,height:3,cells:['Z','Z',' ',' ',' ',' ',' ',' ',' ']});
  assert.equal(s.state,'impossible');assert.equal(s.solution,null);
  assert.ok(s.diagnostics.some(d=>d.type==='no_candidates'));
});
test('only exhaustive global search proves a crossing contradiction',()=>{
  const call=engine('CAT;50\nDOG;50\nPIG;50\nFOX;50\nHEN;50\nEMU;50');
  const cells=Array(9).fill(' ');
  let s=call({op:'start',revision:1,width:3,height:3,cells});
  // Each slot has six local matches, but no crossing-consistent full grid exists.
  assert.equal(s.state,'searching');
  assert.equal(call({op:'candidates',revision:1,cell:0,direction:0}).total,6);
  s=until(call,1);
  assert.equal(s.state,'impossible');assert.equal(s.solution,null);
  assert.ok(s.diagnostics.some(d=>d.type==='exhaustive_contradiction'));
  call({op:'start',revision:2,width:3,height:3,cells,strategy:'crosshare'});
  s=until(call,2);
  assert.equal(s.state,'no_completion_found');
  assert.ok(!s.diagnostics.some(d=>d.type==='exhaustive_contradiction'));
  call({op:'start',revision:3,width:3,height:3,cells});
  s=call({op:'cancel',revision:3});assert.equal(s.state,'cancelled');
});
test('dictionary switches clear memoized word and bitmap results',()=>{
  const call=engine(words);
  call({op:'start',revision:1,width:3,height:3,cells:Array(9).fill(' '),minScore:40});
  let c=call({op:'candidates',revision:1,cell:0,direction:0});
  assert.ok(c.candidates.some(w=>w.word==='CAR'));
  call({op:'start',revision:2,width:3,height:3,cells:Array(9).fill(' '),minScore:50,banned:['CAT']});
  c=call({op:'candidates',revision:2,cell:0,direction:0});
  assert.ok(c.candidates.every(w=>w.score>=50&&w.word!=='CAT'&&w.word!=='CAR'));
});
test('stale step requests cannot advance a newer revision',()=>{
  const call=engine(words);
  call({op:'start',revision:10,width:3,height:3,cells:Array(9).fill(' ')});
  call({op:'start',revision:11,width:3,height:3,cells:Array(9).fill(' ')});
  const s=call({op:'step',revision:10,budgetMs:50});
  assert.equal(s.stale,true);assert.equal(s.revision,11);assert.equal(s.steps,0);
  call({op:'cancel',revision:10});assert.equal(call({op:'snapshot'}).state,'searching');
  call({op:'cancel',revision:11});assert.equal(call({op:'snapshot'}).state,'cancelled');
});
test('duplicate fixed answers and disconnected grids are rejected',()=>{
  const call=engine(words);
  let s=call({op:'start',revision:2,width:3,height:3,cells:'CATARETEN'.split('')});
  assert.equal(s.state,'impossible');assert.ok(s.diagnostics.some(d=>d.type==='duplicate_fixed'));
  s=call({op:'start',revision:3,width:3,height:3,cells:[' ','.',' ','.','.','.',' ','.',' ']});
  assert.equal(s.state,'invalid_grid');assert.equal(s.solution,null);
});
test('a previous witness is immediately reused only if it still satisfies the manual board',()=>{
  const call=engine(words);
  const cells='CATARENT E'.replace(' ','').split('');
  const known=['C','A','T','A','R','E','N','T','E'];
  call({op:'start',revision:1,width:3,height:3,cells:known});until(call,1);
  const invalid=known.slice();invalid[0]='Z';
  let s=call({op:'start',revision:2,width:3,height:3,cells:invalid});
  assert.equal(s.solution,null);
  // Supplied witness must also pass independent word and letter checks.
  s=call({op:'start',revision:3,width:3,height:3,cells:Array(9).fill(' '),warmSolution:known});
  assert.equal(s.solution,null); // NTE is not a permitted automatically filled word.
});
test('reroll starts a fresh search and hints cannot bypass a new ban',()=>{
  const call=engine('SIR;50\nORE;50\nNAP;50\nSON;50\nIRA;50\nREP;50\nPAT;50\nSOP;50\nRET;50\n');
  const witness='SIR ORE NAP'.replaceAll(' ','').split('');
  let s=call({op:'start',revision:1,width:3,height:3,cells:Array(9).fill(' '),warmSolution:witness});
  assert.ok(s.solution);assert.equal(s.validation.manualExceptions,0);
  s=call({op:'start',revision:2,width:3,height:3,cells:Array(9).fill(' '),warmSolution:witness,reroll:true});
  assert.equal(s.solution,null);assert.equal(s.phase,'global');
  s=call({op:'start',revision:3,width:3,height:3,cells:Array(9).fill(' '),warmSolution:witness,banned:['NAP']});
  assert.equal(s.solution,null);
  s=until(call,3);
  assert.ok(s.solution);assert.equal(s.validation.valid,true);assert.ok(![s.solution.slice(0,3).join(''),s.solution.slice(3,6).join(''),s.solution.slice(6).join('')].includes('NAP'));
});
test('exact witness search agrees with independent exhaustive enumeration on small crossing cases',()=>{
  const lexicon=['SIR','ORE','NAP','SON','IRA','REP','PAT','SOP','RET'];
  const call=engine(lexicon.map(w=>w+';50').join('\n'));
  function exists(cells,banned){
    const eligible=lexicon.filter(w=>!banned.includes(w));const eligibleSet=new Set(eligible);
    const rows=[0,1,2].map(r=>eligible.filter(w=>[0,1,2].every(c=>cells[r*3+c]===' '||cells[r*3+c]===w[c])));
    for(const a of rows[0])for(const b of rows[1])for(const c of rows[2]){
      const columns=[0,1,2].map(i=>a[i]+b[i]+c[i]);
      if(columns.every(w=>eligibleSet.has(w))&&new Set([a,b,c,...columns]).size===6)return true;
    }
    return false;
  }
  const base='SIR ORE NAP'.replaceAll(' ','').split('');
  let revision=0;
  for(let k=0;k<24;k++){
    const cells=Array(9).fill(' ');
    cells[k%9]=k%4===0?'Z':base[k%9];
    if(k%3===0)cells[(k+4)%9]=base[(k+4)%9];
    const banned=k%5===0?['NAP']:[];
    const expected=exists(cells,banned);
    call({op:'start',revision:++revision,width:3,height:3,cells,banned,reroll:true,seed:k+1});
    const s=until(call,revision,1000);
    assert.equal(!!s.solution,expected,'Case '+k+' disagreed with independent brute force');
    if(s.solution)assert.equal(s.validation.valid,true);
  }
});
test('familiar vocabulary is a hard allowlist independent of the original score',()=>{
  const ctx=vm.createContext({});vm.runInContext(source,ctx);
  const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));
  const lexicon=['SIR','ORE','NAP','SON','IRA','REP'];
  let r=call({op:'loadDictionary',text:lexicon.concat(['ESNE','STYLET']).map(w=>w+';50').join('\n'),familiarText:lexicon.join('\n'),familiarOnly:true});
  assert.equal(r.eligibleEntries,6);
  call({op:'start',revision:1,width:3,height:3,cells:Array(9).fill(' '),familiarOnly:true});
  r=until(call,1);assert.ok(r.solution);assert.equal(r.validation.valid,true);assert.equal(r.familiarOnly,true);
  const known=r.solution.slice();
  r=call({op:'loadDictionary',text:lexicon.concat(['ESNE']).map(w=>w+';50').join('\n'),familiarText:lexicon.filter(w=>w!=='NAP').join('\n')});
  call({op:'start',revision:2,width:3,height:3,cells:Array(9).fill(' '),familiarOnly:true,warmSolution:known});
  assert.equal(call({op:'validate',solution:known}).valid,false);
  // Fixed constructor choices remain permitted, even if excluded automatically.
  r=call({op:'start',revision:3,width:3,height:3,cells:known,familiarOnly:true});
  r=until(call,3);assert.ok(r.solution);assert.equal(r.validation.manualExceptions,1);
  const missing=engine('SIR;50\n');
  r=missing({op:'start',revision:1,width:3,height:3,cells:Array(9).fill(' '),familiarOnly:true});
  assert.equal(r.ok,false);assert.match(r.error,/not been loaded/);
});
test('separate token model gates words and phrases without changing editorial scores',()=>{
  const ctx=vm.createContext({});vm.runInContext(source,ctx);
  const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));
  const r=call({op:'loadDictionary',text:'SIR;50\nORE;50\nNAP;50\nSON;50\nIRA;50\nREP;50\nWORDPLAY;50\nSTYLET;50\nNASA;50',
    familiarTokens:'SIR;W\nORE;W\nNAP;W\nSON;W\nIRA;W\nREP;W\nWORD;C\nPLAY;C',familiarExceptions:'NASA',familiarOnly:true});
  assert.equal(r.ok,true);assert.equal(r.eligibleEntries,8);assert.equal(r.familiarityModelCounts.whole,8);
  call({op:'start',revision:1,width:3,height:3,cells:Array(9).fill(' '),familiarOnly:true});
  const s=until(call,1);assert.ok(s.solution);assert.equal(s.validation.valid,true);
  const candidates=call({op:'candidates',revision:1,cell:0,direction:0});
  assert.ok(candidates.candidates.every(c=>c.score===50));
});
