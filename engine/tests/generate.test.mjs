// CrossStudio 1.0 Phase E: original layouts built around a theme. Every generated layout is checked
// here independently of the engine: symmetry, connectivity, checked squares, answer lengths, word
// count, theme squares and revealer position, novelty against the shipped catalog, and any complete
// fill against the word list.
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
const root=new URL('../../',import.meta.url).pathname;
const read=f=>fs.readFileSync(root+f,'utf8');
const source=read('engine/dist/crossword-engine.js');
const wordlist=read('data/wordlist.txt');
const scores=new Map();
for(const line of wordlist.split(/\r?\n/)){const [w,s]=line.split(';');if(w&&s)scores.set(w.toUpperCase().replace(/[^A-Z]/g,''),Number(s));}
const catalog=JSON.parse(read('fixtures/layout-catalog.json')).templates;
function engine(){
  const ctx=vm.createContext({});vm.runInContext(source,ctx);
  const call=a=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(a)));
  assert.equal(call({op:'loadDictionary',text:wordlist,qualityTokens:read('data/quality-tokens.txt'),phraseLemmas:read('data/phrase-lemmas.txt'),
    scoreCorrections:read('data/score-corrections.txt'),familiarTokens:read('data/familiar-tokens.txt'),familiarExceptions:read('data/familiar-exceptions.txt')}).ok,true);
  return call;
}
function run(call,revision,maxMs){
  let s=call({op:'themeSnapshot'});const began=Date.now();let longest=0;
  while(s.searching&&Date.now()-began<maxMs){const t=Date.now();s=call({op:'themeStep',revision,budgetMs:18});longest=Math.max(longest,Date.now()-t);}
  return {s,longest};
}
const cellsOf=rows=>rows.flatMap(r=>r.split('').map(c=>c==='#'?'.':' '));
function runsOf(cells,n){
  const out=[];
  for(const down of [false,true])for(let a=0;a<n;a++){let run=[];for(let b=0;b<=n;b++){const i=down?b*n+a:a*n+b;if(b<n&&cells[i]!=='.')run.push(i);else{if(run.length)out.push(run);run=[];}}}
  return out;
}
function connected(cells,n){
  const open=cells.map((c,i)=>c==='.'?-1:i).filter(i=>i>=0);const seen=new Set([open[0]]),todo=[open[0]];
  while(todo.length){const i=todo.pop(),x=i%n;for(const j of [x>0?i-1:-1,x<n-1?i+1:-1,i-n,i+n])if(j>=0&&j<n*n&&cells[j]!=='.'&&!seen.has(j)){seen.add(j);todo.push(j);}}
  return seen.size===open.length;
}
function canonical(rows){
  const n=rows.length;let g=rows.map(r=>r.split(''));const out=[];
  for(let k=0;k<4;k++){g=g[0].map((_,x)=>g.map(r=>r[x]).reverse());out.push(g.map(r=>r.join('')).join('/'),g.map(r=>r.slice().reverse().join('')).join('/'));}
  return n+':'+out.sort()[0];
}
const known=new Set(catalog.map(t=>canonical(t.rows)));
// Independent structural check of one generated layout against the request that produced it.
function checkLayout(layout,themes,range){
  const n=layout.width,rows=layout.rows,cells=cellsOf(rows);
  assert.equal(rows.length,n);rows.forEach(r=>assert.equal(r.length,n));
  for(let i=0;i<n*n;i++)assert.equal(cells[i],cells[n*n-1-i],layout.id+' is not rotationally symmetric');
  assert.ok(connected(cells,n),layout.id+' is split');
  const runs=runsOf(cells,n);
  assert.ok(runs.every(r=>r.length>=3),layout.id+' has an answer shorter than three letters (or an unchecked square)');
  assert.ok(runs.length>=range[0]&&runs.length<=range[1],layout.id+' has '+runs.length+' answers');
  assert.equal(layout.metrics.wordCount,runs.length);
  assert.ok(!known.has(canonical(rows)),layout.id+' repeats a catalog layout');
  assert.equal(layout.plan.length,themes.length,'every theme answer has a planned place');
  const keys=new Set(runs.map(r=>r.join(',')));
  for(const item of layout.plan){
    const theme=themes[item.index],len=theme.tokens?theme.tokens.length:theme.answer.length;
    assert.equal(item.cells.length,len,'planned squares match the physical theme length');
    assert.ok(keys.has(item.cells.join(',')),'a theme answer fills one whole answer slot exactly');
  }
  return {n,cells,runs};
}
const themes15=[{answer:'HOTDOGSTAND'},{answer:'COLDCALLING'},{answer:'WARMWELCOME'}];

test('generated 15 × 15 layouts are new, valid and hold the theme answers exactly; any fill is independently checked',()=>{
  const call=engine();
  let s=call({op:'themeStart',revision:1,generate:true,width:15,themeWords:themes15,minScore:50,banned:[],seed:5,maxResults:2,maxAttempts:4,perAttemptMs:4000,maxTotalMs:45000,generateLayouts:3});
  assert.equal(s.ok,true);
  const {s:done,longest}=run(call,1,60000);
  assert.ok(!done.searching,'the search ends within its allowance');
  assert.ok(longest<1500,'one step stays short while layouts are built ('+longest+' ms)');
  assert.ok(done.generatedLayouts.length>=1,'at least one new layout is built');
  assert.deepEqual(done.generation.wordRange,[68,78]);
  for(const layout of done.generatedLayouts){
    const {n}=checkLayout(layout,themes15,[68,78]);
    // Equal lengths pair symmetrically; the unpaired third goes in the middle row, centred.
    const rowsOf=item=>new Set(item.cells.map(i=>Math.floor(i/n)));
    const middle=layout.plan.filter(p=>rowsOf(p).has(7));
    assert.equal(middle.length,1,'one answer sits in the middle row');
    const pair=layout.plan.filter(p=>!rowsOf(p).has(7));
    assert.deepEqual(pair[0].cells.map(i=>n*n-1-i).reverse(),pair[1].cells,'the two other answers are a symmetric pair');
    assert.ok(layout.plan.every(p=>{const r=[...rowsOf(p)][0];return r>=2&&r<=n-3;}),'no theme answer sits in the two outer rows');
    assert.ok(typeof layout.outcome==='string'&&layout.outcome.length>0);
  }
  for(const r of done.results){
    assert.equal(r.generated,true);assert.equal(r.verified,true);assert.equal(r.validation.valid,true);
    const layout=done.generatedLayouts.find(l=>l.id===r.layoutId);assert.ok(layout,'a result belongs to a listed layout');
    const n=r.width,cells=cellsOf(layout.rows);
    for(let i=0;i<n*n;i++)assert.equal(r.solution[i]==='.',cells[i]==='.','the fill keeps the layout');
    for(const p of r.placements)assert.equal(p.cells.map(i=>r.solution[i]).join(''),p.answer,'theme answers are in the fill');
    const theme=new Set(themes15.map(t=>t.answer));
    for(const run of runsOf(cells,n)){const w=run.map(i=>r.solution[i]).join('');if(!theme.has(w))assert.ok((scores.get(w)||0)>=50,w+' is not an eligible word');}
    assert.equal(layout.outcome,'verified fill');
  }
});

test('down direction, bottom-right revealer, rebus squares and symmetric-pair rules for generated layouts',()=>{
  const call=engine();
  const themes=[{answer:'SHOOTINGSTAR',tokens:['S','H','O','O','T','I','N','G','STAR']},{answer:'MOVIESTAR',tokens:['M','O','V','I','E','STAR']},{answer:'ROCKSTARS',tokens:['R','O','C','K','STAR','S']},{answer:'STARSTRUCK',revealer:true}];
  let s=call({op:'themeStart',revision:2,generate:true,width:15,themeWords:themes,revealerPosition:'bottomRight',generateDirection:'down',minScore:50,banned:[],seed:11,maxResults:1,maxAttempts:2,perAttemptMs:1500,maxTotalMs:30000,generateLayouts:2});
  assert.equal(s.ok,true);
  const {s:done}=run(call,2,45000);
  assert.ok(done.generatedLayouts.length>=1,JSON.stringify(done.generation));
  for(const layout of done.generatedLayouts){
    const {n}=checkLayout(layout,themes,[68,78]);
    for(const item of layout.plan)assert.ok(item.cells.every((c,k)=>k===0||c-item.cells[k-1]===n),'down layouts place the theme answers Down');
    const rev=layout.plan.find(p=>themes[p.index].revealer).cells;
    assert.equal(Math.floor(rev.at(-1)/n),n-1,'the revealer ends at the bottom edge');
    assert.ok(rev[0]%n>=Math.floor(n*0.65),'the revealer is in the right-hand third');
    assert.equal(layout.plan.find(p=>themes[p.index].answer==='MOVIESTAR').cells.length,6,'a rebus answer uses one square per token');
  }
  // Symmetric pairs required: an answer without a same-length partner (and off-centre) cannot be placed.
  s=call({op:'themeStart',revision:3,generate:true,width:15,themeWords:[{answer:'PEANUTBUTTER'},{answer:'JELLYBEAN'},{answer:'TOASTS'}],requireThemeSymmetry:true,minScore:50,banned:[],seed:2,maxTotalMs:8000,generateLayouts:2,generateTries:20});
  const {s:pairs}=run(call,3,15000);
  assert.equal(pairs.state,'no_placement_found');assert.equal(pairs.results.length,0);
  assert.ok(pairs.generation.rejected['an answer has no same-length partner for a symmetric pair']>0);
});

test('infeasible and unresolved generation is reported honestly, and cancellation and budgets hold',()=>{
  const call=engine();
  // Four unequal lengths, none centred, need eight long rows in 15 × 15, which the spacing rules do not allow.
  let s=call({op:'themeStart',revision:4,generate:true,width:15,themeWords:['PEANUTBUTTER','JELLYBEANS','SANDWICH','GRILLEDCHEESES'],minScore:50,banned:[],seed:1,maxTotalMs:8000,generateLayouts:2,generateTries:12});
  let {s:none}=run(call,4,15000);
  assert.equal(none.state,'no_placement_found');assert.equal(none.results.length,0);assert.equal(none.generatedLayouts.length,0);
  assert.ok(none.generation.rejected['too many theme answers for separate rows']>0);
  assert.match(none.diagnostics[0].message,/does not prove that none exists/);
  // A theme answer longer than the grid is refused at once.
  assert.equal(call({op:'themeStart',revision:5,generate:true,width:15,themeWords:['ABCDEFGHIJKLMNOP'],minScore:50,banned:[]}).ok,false);
  // Cancellation stops the search and makes the old revision stale.
  s=call({op:'themeStart',revision:6,generate:true,width:21,themeWords:['HAPPYBIRTHDAYTOYOU','CANDLELIGHTDINNERS','CELEBRATE'],minScore:50,banned:[],seed:3,maxTotalMs:60000});
  assert.equal(s.ok,true);call({op:'themeStep',revision:6,budgetMs:18});
  assert.equal(call({op:'themeCancel',revision:6}).state,'cancelled');
  assert.equal(call({op:'themeStep',revision:6,budgetMs:18}).searching,false);
  // A short total allowance is enforced; unresolved layouts are never presented as fillable.
  const began=Date.now();
  s=call({op:'themeStart',revision:7,generate:true,width:21,themeWords:['HAPPYBIRTHDAYTOYOU','CANDLELIGHTDINNERS','CELEBRATE'],minScore:50,banned:[],seed:3,maxTotalMs:2500,perAttemptMs:1000});
  const {s:short}=run(call,7,10000);
  assert.ok(!short.searching);assert.ok(Date.now()-began<6000,'the allowance is respected');
  for(const l of short.generatedLayouts)if(l.outcome!=='verified fill')assert.ok(!short.results.some(r=>r.layoutId===l.id));
});

test('preset theme search accepts the whole catalog of one size plus its mirrored variations',()=>{
  const call=engine();
  const presets=catalog.filter(t=>t.size===15).map(t=>({id:t.id,name:t.name,width:15,rows:t.rows}));
  assert.ok(presets.length>160,'more presets than the 0.4 limit');
  const s=call({op:'themeStart',revision:8,layouts:presets,variations:true,themeWords:[{answer:'SANDWICHES'}],minScore:50,banned:[],seed:1,maxResults:1,maxAttempts:6,perAttemptMs:1500,maxTotalMs:8000});
  assert.equal(s.ok,true,s.error);
  const {s:done}=run(call,8,15000);
  assert.ok(!done.searching);
  for(const r of done.results){
    assert.equal(r.validation.valid,true);
    if(r.layoutId.endsWith('-mirrored')){
      const base=presets.find(p=>p.id===r.layoutId.replace(/-mirrored$/,''));const n=15;
      for(let i=0;i<n*n;i++)assert.equal(r.manualCells[i]==='.',base.rows[Math.floor(i/n)][n-1-i%n]==='#','a mirrored variation is the left-right mirror image');
    }
  }
  assert.equal(call({op:'themeStart',revision:9,layouts:presets.concat(presets,presets),themeWords:['SANDWICHES'],minScore:50,banned:[]}).ok,false,'more than 400 layouts are refused');
});
