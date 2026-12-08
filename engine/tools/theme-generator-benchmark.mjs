// Theme layout generator benchmark (CrossStudio 1.0, Phase E). Runs fixed theme sets through the
// production engine bundle with fixed seeds and records how many new layouts were built, why
// attempts were set aside, how many layouts the real filler completed, and how many fills met the
// personal requirements. Host Node/V8 only; not a phone measurement. Usage:
//   node engine/tools/theme-generator-benchmark.mjs [--vocabulary familiar|clean] [--only id,id] [--out file.json]
import fs from 'node:fs';
import vm from 'node:vm';
const root=new URL('../../',import.meta.url);
const arg=(name,fallback)=>{const i=process.argv.indexOf('--'+name);return i>0?process.argv[i+1]:fallback;};
const source=fs.readFileSync(new URL('engine/dist/crossword-engine.js',root),'utf8');
const data=n=>fs.readFileSync(new URL('data/'+n,root),'utf8');
const catalog=JSON.parse(fs.readFileSync(new URL('fixtures/layout-catalog.json',root),'utf8')).templates;
const banned=data('default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
const vocabulary=arg('vocabulary','familiar');
if(!['familiar','clean'].includes(vocabulary))throw Error('Use --vocabulary familiar or clean.');
const only=arg('only',null);
const policy={pangram:'require',duplication:'require',intensity:'quick',budgetMs:15000,rareLetters:'JKQVXZ',rareTarget:2};
const fixtures=[
  {id:'daily-pairs-middle',width:15,revealerPosition:'either',themeWords:[{answer:'HOTDOGSTAND'},{answer:'COLDCALLING'},{answer:'WARMWELCOME'}]},
  {id:'daily-revealer-bottom-right',width:15,revealerPosition:'bottomRight',themeWords:[{answer:'BREADBASKET'},{answer:'BUTTERKNIFE'},{answer:'SANDWICHSHOP',revealer:true}]},
  {id:'daily-four-with-revealer',width:15,revealerPosition:'either',themeWords:[{answer:'SPRINGROLL'},{answer:'SUMMERCAMP'},{answer:'FALLGUY'},{answer:'WINTERCOAT',revealer:true}]},
  {id:'daily-rebus-down',width:15,revealerPosition:'bottomRight',generateDirection:'down',themeWords:[
    {answer:'SHOOTINGSTAR',tokens:['S','H','O','O','T','I','N','G','STAR']},{answer:'MOVIESTAR',tokens:['M','O','V','I','E','STAR']},
    {answer:'ROCKSTARS',tokens:['R','O','C','K','STAR','S']},{answer:'STARSTRUCK',revealer:true}]},
  {id:'sunday-pairs',width:21,revealerPosition:'either',themeWords:[{answer:'SURPRISEPARTIES'},{answer:'BIRTHDAYCANDLES'},{answer:'PARTYANIMAL'},{answer:'CELEBRATE',revealer:true}]},
  {id:'infeasible-unpaired-lengths',width:15,revealerPosition:'either',themeWords:[{answer:'PEANUTBUTTER'},{answer:'JELLYBEANS'},{answer:'SANDWICH'},{answer:'GRILLEDCHEESES'}]},
];
// Independent checks (no engine code): geometry of every new layout, and every fill's answers
// against the raw wordlist and score corrections (score 50 or more, not excluded) with the theme
// answers in place.
const listed=new Set(data('wordlist.txt').split(/\r?\n/).map(l=>l.split(';')).filter(([w,sc])=>/^[A-Z]{3,}$/.test(w)&&Number(sc)>=50).map(([w])=>w));
// Advanced fill may also use the enumerated score corrections.
for(const [w,sc] of data('score-corrections.txt').split(/\r?\n/).map(l=>l.split(';')))if(/^[A-Z]{3,}$/.test(w||'')&&Number(sc)>=50)listed.add(w);
for(const w of banned)listed.delete(w.toUpperCase());
const variants=rows=>{const n=rows.length,g=(r,c)=>rows[r][c],out=[];
  for(const f of [(r,c)=>g(r,c),(r,c)=>g(c,n-1-r),(r,c)=>g(n-1-r,n-1-c),(r,c)=>g(n-1-c,r),(r,c)=>g(r,n-1-c),(r,c)=>g(n-1-r,c),(r,c)=>g(c,r),(r,c)=>g(n-1-c,n-1-r)])
    out.push(Array.from({length:n},(_,r)=>Array.from({length:n},(_,c)=>f(r,c)).join('')).join('/'));return out;};
const entries=(cells,n)=>{const out=[];for(const down of [0,1])for(let a=0;a<n;a++){let run=[];for(let b=0;b<=n;b++){const i=down?b*n+a:a*n+b;
  if(b<n&&cells[i]!=='.')run.push(i);else{if(run.length)out.push(run);run=[];}}}return out;};
function checkLayout(rows,n,range,knownKeys){
  const problems=[];if(rows.length!==n||rows.some(r=>r.length!==n))return ['wrong size'];
  const cells=rows.join('').split('').map(c=>c==='#'?'.':' ');
  for(let i=0;i<n*n;i++)if((cells[i]==='.')!==(cells[n*n-1-i]==='.'))problems.push('not rotationally symmetric');
  const open=cells.map((c,i)=>c==='.'?-1:i).filter(i=>i>=0),seen=new Set([open[0]]),stack=[open[0]];
  while(stack.length){const i=stack.pop(),y=Math.floor(i/n),x=i%n;for(const j of [x>0?i-1:-1,x<n-1?i+1:-1,y>0?i-n:-1,y<n-1?i+n:-1])if(j>=0&&cells[j]!=='.'&&!seen.has(j)){seen.add(j);stack.push(j);}}
  if(seen.size!==open.length)problems.push('disconnected');
  const runs=entries(cells,n);if(runs.some(r=>r.length<3))problems.push('answer shorter than three');
  if(runs.length<range[0]||runs.length>range[1])problems.push('word count '+runs.length);
  if(variants(rows).some(v=>knownKeys.has(v)))problems.push('matches a catalog layout');
  return [...new Set(problems)];
}
function checkFill(r,n){
  const problems=[],sol=r.solution,words=entries(sol,n).map(run=>run.map(i=>sol[i]).join(''));
  for(const w of words)if(!listed.has(w))problems.push('not listed: '+w);
  if(new Set(words).size!==words.length)problems.push('repeated answer');
  for(const p of r.placements)if(p.cells.map(i=>sol[i]).join('')!==p.answer.replace(/[^A-Z]/g,''))problems.push('theme answer moved: '+p.answer);
  return problems;
}
const results=[];
for(const f of fixtures){
  if(only&&!only.split(',').includes(f.id))continue;
  const ctx=vm.createContext({});vm.runInContext(source,ctx);
  const call=a=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(a)));
  const loaded=call({op:'loadDictionary',text:data('wordlist.txt'),qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),
    scoreCorrections:data('score-corrections.txt'),familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt')});
  if(!loaded.ok)throw Error(loaded.error);
  const n=f.width,known=catalog.filter(t=>t.size===n).map(t=>({id:t.id,rows:t.rows}));
  const began=Date.now(),cpu0=process.cpuUsage();let longestStep=0,peakRss=process.memoryUsage().rss,firstVerifiedMs=null;
  // The app's request for "About 3 minutes" (see ThemePlannerView).
  let s=call({op:'themeStart',revision:1,generate:true,width:n,themeWords:f.themeWords,revealerPosition:f.revealerPosition,generateDirection:f.generateDirection||'across',
    wordRange:n===15?[68,78]:[130,140],generateLayouts:6,generateTries:n===15?160:120,perAttemptMs:n===15?15000:30000,maxAttempts:24,maxResults:3,maxTotalMs:180000,
    knownLayouts:known,minScore:50,familiarOnly:vocabulary==='familiar',advanced:true,banned,policy,seed:1});
  if(!s.ok)throw Error(f.id+': '+s.error);
  while(s.searching){
    const t=Date.now();s=call({op:'themeStep',revision:1,budgetMs:18});longestStep=Math.max(longestStep,Date.now()-t);
    if(firstVerifiedMs===null&&s.results&&s.results.length)firstVerifiedMs=Date.now()-began;
    peakRss=Math.max(peakRss,process.memoryUsage().rss);
  }
  const cpu=process.cpuUsage(cpu0);
  const made=s.generatedLayouts||[];
  const knownKeys=new Set(known.map(t=>t.rows.join('/'))),range=n===15?[68,78]:[130,140];
  const independent={layouts:made.length,fills:s.results.length,problems:[
    ...made.flatMap(l=>checkLayout(l.rows,n,range,knownKeys).map(p=>l.id+': '+p)),
    ...s.results.flatMap(r=>checkFill(r,n).map(p=>r.layoutId+' fill: '+p))]};
  const row={id:f.id,size:n,themes:f.themeWords.map(w=>w.answer+(w.revealer?' (revealer)':'')),revealerPosition:f.revealerPosition,direction:f.generateDirection||'across',
    state:s.state,elapsedMs:Date.now()-began,cpuMs:Math.round((cpu.user+cpu.system)/1000),peakRssMb:Math.round(peakRss/1048576),longestStepMs:longestStep,
    tries:s.generation&&s.generation.tries,layoutsBuilt:made.length,rejected:s.generation&&s.generation.rejected,
    independent,fillAttempts:s.attempts,verifiedFills:s.results.length,qualifiedFills:s.results.filter(r=>r.policy&&r.policy.qualifies).length,firstVerifiedMs,
    outcomes:made.map(l=>({id:l.id,words:l.metrics.wordCount,blocks:l.metrics.blocks,outcome:l.outcome})),
    fills:s.results.map(r=>({layoutId:r.layoutId,qualifies:!!(r.policy&&r.policy.qualifies),missing:r.policy?r.policy.pangram.missing.join(''):null,
      clearRepeats:r.policy?r.policy.duplication.strictConflicts:null,rows:r.rows,solution:Array.from({length:n},(_,y)=>r.solution.slice(y*n,y*n+n).map(c=>c==='.'?'#':c.length>1?'['+c+']':c).join(''))}))};
  results.push(row);
  console.error(f.id,row.state,'built',row.layoutsBuilt,'of',row.tries,'tries; fills',row.verifiedFills,'qualified',row.qualifiedFills,'independent problems',independent.problems.length,'in',Math.round(row.elapsedMs/1000),'s; longest step',row.longestStepMs,'ms');
}
const summary={tool:'engine/tools/theme-generator-benchmark.mjs',node:process.version,host:'cloud session host (not a phone)',
  engineSha256:(await import('node:crypto')).createHash('sha256').update(source).digest('hex'),
  profile:{vocabulary,minScore:50,advanced:true,policy,seed:1,request:'app request for About 3 minutes: 6 layouts, 15 s (15 × 15) or 30 s (21 × 21) per fill attempt'},
  totals:{fixtures:results.length,withVerifiedFill:results.filter(r=>r.verifiedFills>0).length,withQualifiedFill:results.filter(r=>r.qualifiedFills>0).length,
    layoutsBuilt:results.reduce((a,r)=>a+r.layoutsBuilt,0),verifiedFills:results.reduce((a,r)=>a+r.verifiedFills,0)},results};
const out=arg('out',null);
if(out)fs.writeFileSync(out,JSON.stringify(summary,null,1)+'\n');else console.log(JSON.stringify(summary.totals));
