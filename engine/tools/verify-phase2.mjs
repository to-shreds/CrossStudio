// Independent physical-cell extraction and source-policy checking.
// This deliberately does not call the engine's validator or slot builder.
import fs from 'node:fs';
import vm from 'node:vm';
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
const root=new URL('../../',import.meta.url).pathname;
const read=file=>fs.readFileSync(root+file,'utf8');
const json=file=>JSON.parse(read(file));
const gate=vm.createContext({tokens:read('data/familiar-tokens.txt'),exceptions:read('data/familiar-exceptions.txt')});
vm.runInContext(read('scripts/data/familiarity.js')+'\nglobalThis.accepts=createFamiliarityGate(tokens,exceptions);',gate);
const banned=new Set(read('data/default-exclusions.txt').split(/\r?\n/).filter(w=>/^[A-Z]+$/.test(w)));
const eligible=new Set(read('data/wordlist.txt').split(/\r?\n/).map(line=>line.split(';')).filter(([w,s])=>/^[A-Z]{3,21}$/.test(w)&&Number(s)>=50&&!banned.has(w)&&gate.accepts(w)).map(([w])=>w));
function entries(cells,n){
 const result=[];let number=0;
 for(let y=0;y<n;y++)for(let x=0;x<n;x++){
  const i=y*n+x;if(cells[i]==='.')continue;
  const across=x===0||cells[i-1]==='.',down=y===0||cells[i-n]==='.';if(across||down)number++;
  for(const direction of [0,1])if(direction===0?across:down){
   const positions=[];for(let yy=y,xx=x;yy<n&&xx<n&&cells[yy*n+xx]!=='.';yy+=direction,xx+=1-direction)positions.push(yy*n+xx);
   assert.ok(positions.length>=3,'Short answer');result.push({number,direction,cells:positions,word:positions.map(j=>cells[j]).join('')});
  }
 }
 return result;
}
function verify(label,n,manual,solution,allowed=eligible){
 assert.equal(solution.length,n*n,label);assert.equal(manual.length,n*n,label);
 for(let i=0;i<n*n;i++){
  if(manual[i]==='.')assert.equal(solution[i],'.',label+' block '+i);
  else{
   assert.match(solution[i],/^[A-Z]{1,12}$/,label+' token '+i);
   assert.equal(solution[i].length,manual[i]===' '?1:manual[i].length,label+' token width '+i);
   if(manual[i]!==' ')assert.equal(solution[i],manual[i],label+' fixed token '+i);
  }
 }
 const answers=entries(solution,n);assert.equal(new Set(answers.map(e=>e.word)).size,answers.length,label+' duplicate answer');
 for(const e of answers)assert.ok(allowed.has(e.word),label+' ineligible answer '+e.word);
 return {label,size:n,entryCount:answers.length,allEligible:true,distinct:true,preservedManual:true,tokenWidthsValid:true};
}
if (process.argv[2] === '--device-witness') {
 // --advanced also admits the enumerated score corrections, under the same familiarity gate and bans.
 if (process.argv[4] === '--advanced') for (const line of read('data/score-corrections.txt').split(/\r?\n/)) {
  const [w, s] = line.split(';');
  if (/^[A-Z]{3,21}$/.test(w) && Number(s) >= 50 && !banned.has(w) && gate.accepts(w)) eligible.add(w);
 }
 const sample = JSON.parse(fs.readFileSync(process.argv[3], 'utf8'));
 const checked = verify('installed Android ordinary fill', sample.size, sample.cells, sample.solution);
 console.log(JSON.stringify({...checked, eligibleEntries:eligible.size}));
 process.exit(0);
}
const checks=[],catalog=json('fixtures/layout-catalog.json').templates;
// 1.0 catalog starters come from Advanced fills, so they may also use the enumerated score corrections.
const advancedEligible=new Set(eligible);
for(const line of read('data/score-corrections.txt').split(/\r?\n/)){const [w,s]=line.split(';');if(/^[A-Z]{3,21}$/.test(w)&&Number(s)>=50&&!banned.has(w)&&gate.accepts(w))advancedEligible.add(w);}
for(const t of catalog)if(t.fillVerified){
 const manual=t.rows.flatMap(row=>row.split('').map(c=>c==='#'?'.':' '));
 const solution=t.referenceSolutionRows.flatMap(row=>row.split('').map(c=>c==='#'?'.':c));
 checks.push(verify('catalog:'+t.id,t.size,manual,solution,String(t.witnessSource||'').startsWith('engine/tools/catalog-fill.mjs')?advancedEligible:eligible));
}
for(const n of [15,21]){
 const f=json('fixtures/phase2/rebus-'+n+'.json');
 checks.push(verify('fixture:'+f.id,n,f.cells,f.solution));
}
const reportDir = process.env.CROSSWORD_BENCHMARK_DIR || root + 'engine/benchmarks';
const report = JSON.parse(fs.readFileSync(reportDir + '/phase2.json', 'utf8'));
for(const [file,hash] of Object.entries(report.hashes))assert.equal(createHash('sha256').update(read(file)).digest('hex'),hash,'Benchmark hash no longer matches '+file);
const ordinaryPath = reportDir + '/ordinary.json';
const ordinary = fs.existsSync(ordinaryPath) ? JSON.parse(fs.readFileSync(ordinaryPath, 'utf8')) : null;
if (ordinary) {
 assert.deepEqual(ordinary.hashes, report.hashes);
 for (const sample of ordinary.cases) {
  if (!sample.solution) continue;
  const name = sample.size === 15 ? 'daily15' : 'sunday21';
  const fixed = json('fixtures/benchmarks/' + name + '-reviewed.json').cells;
  if (sample.mode === 'editFromOrdinary') {
   const edit = json('engine/benchmarks/live-edits-familiar-' + sample.size + '.json').edits[0];
   edit.cells.forEach((cell, i) => { fixed[cell] = edit.word[i]; });
  }
  checks.push(verify('ordinary:' + sample.size + ':' + sample.mode, sample.size, fixed, sample.solution));
 }
}
for(const c of report.cases){
 if(c.kind==='rebus'&&c.solution){
  const f=json('fixtures/phase2/rebus-'+c.size+'.json');
  checks.push(verify('benchmark:rebus:'+c.size+':'+c.mode,c.size,c.mode==='nearComplete'?f.nearCompleteCells:f.cells,c.solution));
 }else if(c.kind==='theme')for(const [i,p] of c.results.entries()){
  checks.push(verify('benchmark:theme:'+c.size+':'+i,c.size,p.manualCells,p.solution));
  assert.deepEqual(p.placements.map(t=>t.answer).sort(),c.requested.slice().sort());
  const used=new Set();
  for(const placement of p.placements){
   const entry=entries(p.solution,c.size).find(e=>e.direction===placement.direction&&e.number===placement.number);
   assert.ok(entry);assert.deepEqual(entry.cells,placement.cells);assert.equal(entry.word,placement.answer);
   const key=placement.direction+':'+placement.number;assert.ok(!used.has(key));used.add(key);
   if(placement.revealer)assert.equal(Math.floor(placement.cells[0]/c.size),(c.size-1)/2);
  }
 }
}
const output={kind:'independent-source-and-token-verification',timestamp:new Date().toISOString(),hashes:report.hashes,
 eligibleEntries:eligible.size,checkedSolutions:checks.length,checks,unresolvedBenchmarks:[...report.cases,...(ordinary?.cases??[])].filter(c=>c.kind!=='theme'&&!c.solution).map(c=>({kind:c.kind,size:c.size,mode:c.mode,state:c.state,elapsedMs:c.elapsedMs}))};
fs.writeFileSync(reportDir + '/phase2-independent.json',JSON.stringify(output,null,2)+'\n');
console.log(JSON.stringify({checkedSolutions:checks.length,eligibleEntries:eligible.size,unresolvedBenchmarks:output.unresolvedBenchmarks}));
