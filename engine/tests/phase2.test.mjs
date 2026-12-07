import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
import {benchmarkProfile} from '../tools/benchmark-profile.mjs';
const root=new URL('../../',import.meta.url).pathname;
const source=fs.readFileSync(root+'engine/dist/crossword-engine.js','utf8');
function engine(words){const ctx=vm.createContext({});vm.runInContext(source,ctx);const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));assert.equal(call({op:'loadDictionary',text:words}).ok,true);return call;}
function until(call,revision,maxMs=3000,op='step') {let s=call({op:op==='themeStep'?'themeSnapshot':'snapshot'}),began=Date.now();while(s.searching&&Date.now()-began<maxMs)s=call({op,revision,budgetMs:10});return s;}
const rebusWords='CANDY;50\nARE;50\nPEP;50\nCAP;50\nANDRE;50\nYEP;50\n';
test('one rebus token participates in both crossing answers without fake grid expansion',()=>{
 const call=engine(rebusWords),cells=Array(9).fill(' ');cells[1]='AND';
 call({op:'start',revision:1,width:3,height:3,cells});const s=until(call,1);
 assert.equal(s.state,'complete');assert.equal(s.validation.valid,true);assert.equal(s.validation.manualExceptions,0);
 assert.deepEqual(s.solution,['C','AND','Y','A','R','E','P','E','P']);
 assert.equal(s.solution.length,9);
 const c=call({op:'candidates',revision:1,cell:0,direction:0});assert.equal(c.candidates[0].word,'CANDY');assert.deepEqual(c.candidates[0].cellTokens,['C','AND','Y']);assert.equal(c.candidates[0].verified,true);
 const changed=s.solution.slice();changed[1]='AN';assert.equal(call({op:'validate',solution:changed}).valid,false);
 const overflow=s.solution.slice();overflow[0]='CC';assert.equal(call({op:'validate',solution:overflow}).valid,false);
});
test('a rebus structure change invalidates a cached witness and hard vocabulary rules remain active',()=>{
 const call=engine(rebusWords),known=['C','AND','Y','A','R','E','P','E','P'];
 let s=call({op:'start',revision:1,width:3,height:3,cells:Array(9).fill(' '),warmSolution:known});assert.equal(s.solution,null);
 const cells=Array(9).fill(' ');cells[1]='AND';
 s=call({op:'start',revision:2,width:3,height:3,cells,banned:['CANDY'],warmSolution:known});assert.equal(s.state,'impossible');assert.equal(s.solution,null);
 s=call({op:'start',revision:3,width:3,height:3,cells:[' ', 'ABCDEFGHIJKLM',' ', ' ',' ',' ',' ',' ',' ']});assert.equal(s.ok,false);
});
test('adding a rebus to the previous ordinary witness repairs only through a new valid token fill',()=>{
 const call=engine(rebusWords+'CNY;50\nNRE;50\n'),ordinary=['C','N','Y','A','R','E','P','E','P'];
 const old=call({op:'start',revision:1,width:3,height:3,cells:Array(9).fill(' '),warmSolution:ordinary});assert.equal(old.validation.valid,true);
 const cells=Array(9).fill(' ');cells[1]='AND';
 call({op:'start',revision:2,width:3,height:3,cells});const changed=until(call,2);
 assert.equal(changed.validation.valid,true);assert.deepEqual(changed.solution,['C','AND','Y','A','R','E','P','E','P']);
 const removed=call({op:'start',revision:3,width:3,height:3,cells:Array(9).fill(' '),warmSolution:changed.solution});
 if(removed.solution)assert.ok(removed.solution.every(c=>c.length===1));
 const single=until(call,3);assert.equal(single.validation.valid,true);assert.ok(single.solution.every(c=>c.length===1));
});
const profile=benchmarkProfile(root);
let prod;
function production(){if(prod)return prod;prod=engine('CAT;50');assert.equal(prod(profile.load).eligibleEntries,64831);return prod;}
function starter(size){const t=JSON.parse(fs.readFileSync(root+'fixtures/templates.json','utf8')).templates.find(t=>t.size===size);return {...t,cells:t.rows.flatMap(row=>row.split('').map(c=>c==='#'?'.':' ')),warmSolution:t.referenceSolutionRows.flatMap(row=>row.split('').map(c=>c==='#'?'.':c))};}
function answers(layout){const result=[];let number=0;for(let i=0;i<layout.cells.length;i++){if(layout.cells[i]==='.')continue;const x=i%layout.size,y=Math.floor(i/layout.size),a=x===0||layout.cells[i-1]==='.',d=y===0||layout.cells[i-layout.size]==='.';if(a||d)number++;for(const direction of [0,1])if(direction===0?a:d){const cells=[];for(let yy=y,xx=x;yy<layout.size&&xx<layout.size&&layout.cells[yy*layout.size+xx]!=='.';yy+=direction,xx+=1-direction)cells.push(yy*layout.size+xx);result.push({number,direction,cells,word:cells.map(c=>layout.warmSolution[c]).join('')});}}return result;}
test('theme plans in both sizes contain all requested answers and the requested central revealer',()=>{
 const call=production();
 for(const size of [15,21]){
  const layout=starter(size),entries=answers(layout);const reveal=entries.find(e=>e.direction===0&&Math.floor(e.cells[0]/size)===(size-1)/2&&e.cells.length>=5);const first=entries.find(e=>e.direction===0&&e!==reveal&&e.cells.length>=5);
  const revision=size+100;let s=call({op:'themeStart',revision,themeWords:[{answer:first.word},{answer:reveal.word,revealer:true}],layouts:[layout],revealerPosition:'center',maxResults:1,maxAttempts:1,...profile.start});assert.equal(s.ok,true);
  s=until(call,revision,3000,'themeStep');assert.equal(s.state,'complete');assert.equal(s.results.length,1);
  const p=s.results[0];assert.equal(p.validation.valid,true);assert.equal(p.validation.manualExceptions,0);assert.equal(p.solution.length,size*size);
  for(const e of p.placements)assert.equal(e.cells.map(i=>p.solution[i]).join(''),e.answer);
  assert.equal(Math.floor(p.placements.find(e=>e.revealer).cells[0]/size),(size-1)/2);
  assert.equal(call({op:'themeStep',revision:revision-1}).stale,true);
 }
});
test('bottom-right revealer and rotational theme pairing are structural constraints',()=>{
 const call=production(),layout=starter(15),entries=answers(layout);
 const bottom=entries.filter(e=>e.direction===0&&Math.floor(e.cells[0]/15)>=Math.floor(15*.65)&&e.cells.at(-1)%15>=Math.floor(15*.65)).at(-1);
 let s=call({op:'themeStart',revision:200,themeWords:[{answer:bottom.word,revealer:true}],layouts:[layout],revealerPosition:'bottomRight',maxResults:1,...profile.start});s=until(call,200,3000,'themeStep');assert.equal(s.state,'complete');assert.equal(s.results[0].placements[0].number,bottom.number);
 const pair=entries.filter(e=>e.direction===0&&e.cells.length>=5).map(e=>[e,entries.find(b=>b.direction===0&&b.cells.join(',')===e.cells.map(i=>224-i).reverse().join(','))]).find(([a,b])=>b&&a!==b);
 s=call({op:'themeStart',revision:201,themeWords:pair.map(e=>e.word),layouts:[layout],requireThemeSymmetry:true,maxResults:1,...profile.start});s=until(call,201,3000,'themeStep');assert.equal(s.state,'complete');const p=s.results[0].placements;assert.deepEqual(p[0].cells.map(i=>224-i).reverse(),p[1].cells);
});
test('theme search preserves existing manual entries and cancellation never claims impossibility',()=>{
 const call=production(),layout=starter(15);layout.cells[0]=layout.warmSolution[0];
 let s=call({op:'themeStart',revision:300,themeWords:['ZZZQQQZZZQQQZZZ'],layouts:[layout],maxResults:1,...profile.start});
 s=until(call,300,3000,'themeStep');assert.equal(s.state,'no_placement_found');assert.equal(s.results.length,0);assert.ok(!s.diagnostics.some(x=>x.type==='exhaustive_contradiction'));
 call({op:'themeStart',revision:301,themeWords:['STRING'],layouts:[layout],...profile.start});assert.equal(call({op:'themeCancel',revision:300}).stale,true);assert.equal(call({op:'themeCancel',revision:301}).state,'cancelled');
 const ordinary=call({op:'start',revision:302,width:15,height:15,cells:layout.cells,warmSolution:layout.warmSolution,...profile.start});assert.equal(ordinary.solution[0],layout.cells[0]);assert.equal(call({op:'themeSnapshot'}).ok,false);
});
test('both full-size grids fill through genuine multi-letter crossing cells',()=>{
 const call=production();
 for(const size of [15,21]){
  const f=JSON.parse(fs.readFileSync(root+'fixtures/phase2/rebus-'+size+'.json','utf8'));
  const revision=400+size;call({op:'start',revision,width:size,height:size,cells:f.nearCompleteCells,...profile.start});
  const s=until(call,revision,5000);assert.equal(s.state,'complete');assert.equal(s.validation.valid,true);assert.equal(s.validation.manualExceptions,0);assert.equal(s.validation.entryCount,size===15?78:144);assert.equal(s.solution[f.rebusCell],f.rebusToken);
  for(let i=0;i<f.nearCompleteCells.length;i++)if(f.nearCompleteCells[i]!==' ')assert.equal(s.solution[i],f.nearCompleteCells[i]);
 }
});
test('theme planning accepts explicit rebus tokens and preserves the complete token in the result',()=>{
 const call=production(),f=JSON.parse(fs.readFileSync(root+'fixtures/phase2/rebus-15.json','utf8'));
 const layout={id:'rebus-theme-test',name:'Rebus theme test',size:15,cells:f.nearCompleteCells,warmSolution:f.solution};
 const across=answers({...layout,warmSolution:f.solution}).find(e=>e.direction===0&&e.cells.includes(f.rebusCell));
 const tokens=across.cells.map(i=>f.solution[i]);
 let s=call({op:'themeStart',revision:500,themeWords:[{answer:tokens.join(''),tokens}],layouts:[layout],maxResults:1,...profile.start});s=until(call,500,3000,'themeStep');
 assert.equal(s.state,'complete');assert.equal(s.results[0].solution[f.rebusCell],f.rebusToken);assert.deepEqual(s.results[0].placements[0].cellTokens,tokens);
 const bad=call({op:'themeStart',revision:501,themeWords:[{answer:'MISMATCH',tokens}],layouts:[layout],...profile.start});assert.equal(bad.ok,false);
});
test('catalog geometry and metrics are independently recomputed for every preset',()=>{
 const catalog=JSON.parse(fs.readFileSync(root+'fixtures/layout-catalog.json','utf8')).templates;
 assert.ok(catalog.filter(t=>t.size===15).length>=12);assert.ok(catalog.filter(t=>t.size===21).length>=12);
 for(const t of catalog){
  const cells=t.rows.flatMap(row=>row.split('').map(c=>c==='#'?'.':' '));assert.equal(cells.length,t.size*t.size);assert.equal(cells.filter(c=>c==='.').length,t.metrics.blocks);
  const es=answers({...t,cells,warmSolution:cells});assert.equal(es.length,t.metrics.wordCount);assert.ok(es.every(e=>e.cells.length>=3));
  assert.ok(cells.every((c,i)=>(c==='.')===(cells[cells.length-1-i]==='.')));
  const open=cells.map((c,i)=>c==='.'?-1:i).filter(i=>i>=0),seen=new Set([open[0]]),todo=[open[0]];
  while(todo.length){const i=todo.pop(),x=i%t.size,y=Math.floor(i/t.size);for(const j of [x>0?i-1:-1,x+1<t.size?i+1:-1,y>0?i-t.size:-1,y+1<t.size?i+t.size:-1])if(j>=0&&cells[j]!=='.'&&!seen.has(j)){seen.add(j);todo.push(j);}}
  assert.equal(seen.size,open.length);if(t.fillVerified)assert.ok(t.referenceSolutionRows);
 }
});
