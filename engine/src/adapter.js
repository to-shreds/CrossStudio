// Crossword Studio JSON boundary. The registry above contains pinned Crosshare code.
const WordDB = registry.WordDB;
const Autofiller = registry.Autofiller.Autofiller;
const band = s => s < 30 ? 0 : s < 40 ? 1 : s < 50 ? 2 : 3;
let allWords = new Map();
let familiarWords = new Set();
let familiarityLoaded = false;
let familiarityModelCounts = null;
let eligible = new Map();
let profileKey = null;
let runner = null;
let current = null;
let revision = 0;
let resultSerial = 0;
let themePlanner = null;

function slotsFor(width,height,cells) {
  const slots=[];
  let number=0;
  for(let i=0;i<cells.length;i++) {
    if(cells[i]==='.') continue;
    const x=i%width,y=Math.floor(i/width);
    const across=x===0||cells[i-1]==='.';
    const down=y===0||cells[i-width]==='.';
    if(across||down) number++;
    for(const direction of [0,1]) {
      if(!(direction===0?across:down))continue;
      const indices=[];
      let xx=x,yy=y;
      while(xx<width&&yy<height&&cells[yy*width+xx]!=='.') {
        indices.push(yy*width+xx);
        xx+=direction===0?1:0;yy+=direction===1?1:0;
      }
      const widths=indices.map(k=>cells[k]===' '?1:cells[k].length);
      const offsets=[];let expandedLength=0;for(const n of widths){offsets.push(expandedLength);expandedLength+=n;}
      slots.push({index:slots.length,number,direction,cells:indices,widths,offsets,expandedLength,
        pattern:indices.map(k=>cells[k]).join('')});
    }
  }
  return slots;
}

function connected(width,height,cells) {
  const first=cells.findIndex(c=>c!=='.');
  if(first<0)return false;
  const seen=new Set([first]),queue=[first];
  for(let p=0;p<queue.length;p++) {
    const i=queue[p],x=i%width,y=Math.floor(i/width);
    const next=[];
    if(x>0)next.push(i-1);if(x+1<width)next.push(i+1);
    if(y>0)next.push(i-width);if(y+1<height)next.push(i+width);
    for(const j of next)if(cells[j]!=='.'&&!seen.has(j)){seen.add(j);queue.push(j);}
  }
  return seen.size===cells.filter(c=>c!=='.').length;
}

function normalizeCells(cells,width,height) {
  if(!Array.isArray(cells)||cells.length!==width*height)throw Error('Grid dimensions do not match cells.');
  return cells.map(c=>{
    if(c==='#'||c==='.')return '.';
    if(c===''||c===' '||c==='?'||c===null)return ' ';
    const letter=String(c).toUpperCase();
    if(!/^[A-Z]{1,12}$/.test(letter))throw Error('A square accepts one letter or a fixed rebus of 2–12 A–Z letters.');
    return letter;
  });
}

function ensureProfile(minScore,banned,familiarOnly=false) {
  if(familiarOnly&&(!familiarityLoaded||familiarWords.size===0))throw Error('The familiar vocabulary list has not been loaded.');
  const ban=Array.from(new Set((banned||[]).map(w=>String(w).toUpperCase().replace(/[^A-Z]/g,'')))).sort();
  const key=JSON.stringify([minScore,ban,familiarOnly]);
  if(key===profileKey)return;
  const bannedSet=new Set(ban);
  eligible=new Map();
  for(const [word,score] of allWords)if(score>=minScore&&!bannedSet.has(word)&&(!familiarOnly||familiarWords.has(word)))eligible.set(word,score);
  const pairs=Array.from(eligible,([w,s])=>[w,band(s)]);
  WordDB.setDb(WordDB.rawBuild(pairs));
  profileKey=key;
}

function loadDictionary(args) {
  runner=null;current=null;themePlanner=null;profileKey=null;
  allWords=new Map();
  familiarityLoaded=typeof args.familiarText==='string'||typeof args.familiarTokens==='string';
  familiarityModelCounts=null;
  familiarWords=new Set(typeof args.familiarText==='string'?args.familiarText.split(/\r?\n/).map(w=>w.trim().toUpperCase()).filter(w=>/^[A-Z]{3,21}$/.test(w)):[]);
  let rejected=0;
  const lines=String(args.text||'').split(/\r?\n/);
  for(const line of lines) {
    if(!line.trim())continue;
    const parts=line.trim().split(';');
    const word=(parts[0]||'').toUpperCase();
    const score=Number(parts[1]);
    if(!/^[A-Z]{3,21}$/.test(word)||parts.length!==2||!Number.isFinite(score)||score<0||score>100){rejected++;continue;}
    if(!allWords.has(word)||allWords.get(word)<score)allWords.set(word,score);
  }
  if(!allWords.size)throw Error('The dictionary contains no valid scored entries.');
  if(typeof args.familiarText!=='string'&&typeof args.familiarTokens==='string'){
    const accepts=createFamiliarityGate(args.familiarTokens,args.familiarExceptions||'');
    for(const word of allWords.keys())if(accepts(word))familiarWords.add(word);
    familiarityModelCounts=accepts.modelCounts;
  }
  ensureProfile(args.minScore===undefined?50:Number(args.minScore),args.banned||[],args.familiarOnly===true);
  return {ok:true,state:'ready',entries:allWords.size,eligibleEntries:eligible.size,familiarEntries:familiarWords.size,familiarOnly:args.familiarOnly===true,familiarityModelCounts,rejectedLines:rejected,maxLength:21};
}

function validateWitness(solution,request,slots) {
  const failures=[];
  if(!Array.isArray(solution)||solution.length!==request.cells.length)return {valid:false,failures:['wrong-size']};
  for(let i=0;i<solution.length;i++) {
    if(request.cells[i]==='.') {
      if(solution[i]!=='.')failures.push('block-changed:'+i);
    } else {
      const expectedWidth=request.cells[i]===' '?1:request.cells[i].length;
      if(typeof solution[i]!=='string'||!new RegExp('^[A-Z]{'+expectedWidth+'}$').test(solution[i]))failures.push('incomplete-or-token-width:'+i);
      if(request.cells[i]!==' '&&solution[i]!==request.cells[i])failures.push('manual-changed:'+i);
    }
  }
  const used=new Set();
  let minWordScore=100,totalScore=0,scored=0,manualExceptions=0;
  for(const slot of slots) {
    const word=slot.cells.map(i=>solution[i]).join('');
    if(used.has(word))failures.push('duplicate:'+word);
    used.add(word);
    const manual=slot.cells.every(i=>request.cells[i]!==' ');
    if(!eligible.has(word)) {
      if(manual)manualExceptions++;else failures.push('ineligible:'+word);
    } else {
      const s=eligible.get(word);minWordScore=Math.min(minWordScore,s);totalScore+=s;scored++;
    }
  }
  return {valid:failures.length===0,failures,minWordScore:scored?minWordScore:null,
    averageWordScore:scored?Math.round(totalScore/scored*10)/10:null,manualExceptions,entryCount:slots.length};
}

function seededRandom(seed) {
  let n=Number(seed)|0;
  return ()=>{n=(n+0x6D2B79F5)|0;let t=Math.imul(n^(n>>>15),1|n);t^=t+Math.imul(t^(t>>>7),61|t);return((t^(t>>>14))>>>0)/4294967296;};
}

function repairTemplates(warm,request) {
  if(!Array.isArray(warm)||warm.length!==request.cells.length)return [];
  for(let i=0;i<warm.length;i++) {
    if((request.cells[i]==='.')!==(warm[i]==='.'))return [];
    if(warm[i]!=='.'&&!/^[A-Z]{1,12}$/.test(warm[i]))return [];
  }
  let released=new Set();
  for(let i=0;i<warm.length;i++)if(request.cells[i]!=='.'&&((request.cells[i]!==' '&&request.cells[i]!==warm[i])||warm[i].length!==(request.cells[i]===' '?1:request.cells[i].length)))released.add(i);
  const seenWords=new Map();
  for(const slot of request.slots) {
    const word=slot.cells.map(i=>warm[i]).join('');
    const manuallyFixed=slot.cells.every(i=>request.cells[i]!==' ');
    if((!manuallyFixed&&!eligible.has(word))||seenWords.has(word)) {
      for(const i of slot.cells)released.add(i);
      for(const i of seenWords.get(word)||[])released.add(i);
    }
    seenWords.set(word,slot.cells);
  }
  if(!released.size)return [];
  const templates=[];const seenTemplates=new Set();
  for(let radius=1;radius<=3;radius++) {
    const expanded=new Set(released);
    for(const slot of request.slots)if(slot.cells.some(i=>released.has(i)))for(const i of slot.cells)expanded.add(i);
    released=expanded;
    const cells=request.cells.map((c,i)=>c===' '&&!released.has(i)?warm[i]:c);
    const key=cells.join('');
    if(key===request.cells.join(''))break;
    if(!seenTemplates.has(key)) {templates.push({cells,name:'repair-'+radius});seenTemplates.add(key);}
  }
  return templates;
}

function makeRunner(template,optimize) {
  current.phase=template.name;current.phaseStarted=Date.now();current.phaseSearchMs=0;
  const onResult=solution=>{
    const checked=validateWitness(solution,current,current.slots);
    if(!checked.valid) {
      current.diagnostics.push({type:'invalid_result',message:'An engine result failed validation and was discarded.',details:checked.failures});
      return;
    }
    const changed=!current.solution||solution.join('')!==current.solution.join('');
    if(changed){current.solution=solution.slice();current.validation=checked;current.improvements++;current.resultSerial=++resultSerial;}
    current.state='filled';
  };
  const random=seededRandom(current.seed+current.phaseIndex+current.restarts);
  if(!current.hasRebus&&(current.strategy==='crosshare'||optimize)){
    runner=new Autofiller(template.cells,current.width,current.height,new Set(),new Set(),(_input,solution)=>onResult(solution),()=>{});
    runner.kind='crosshare';runner.random=random;
    if(optimize&&current.solution){
      runner.solnCost=current.slots.reduce((total,s)=>{const w=s.cells.map(i=>current.solution[i]).join('');return total+(eligible.has(w)?WordDB.scoreToCost(band(eligible.get(w))):5)+0.01;},0);
    }
  }else runner=new WitnessFinder(template.cells,current.slots,current.restarts%2?null:current.warm,random,onResult);
}

function beginOptimization(){
  if(current.hasRebus||current.planning){runner=null;current.state='complete';current.phase=current.hasRebus?'verified_rebus':'verified_theme';return;}
  if(runner)current.previousVisits+=runner.candidateVisits||0;
  makeRunner({cells:current.cells,name:'optimizing'},true);current.state='filled';
}

function nextPhase(forceGlobal) {
  if(runner)current.previousVisits+=runner.candidateVisits||0;
  if(forceGlobal)current.phaseIndex=current.phases.length-1;
  else current.phaseIndex++;
  makeRunner(current.phases[current.phaseIndex]);
}

function restartGlobal() {
  current.previousVisits+=runner.candidateVisits||0;
  current.restarts++;
  makeRunner(current.phases[current.phaseIndex]);
}

function start(args,fromTheme=false) {
  if(!fromTheme)themePlanner=null;
  if(!allWords.size)throw Error('Load the dictionary first.');
  const width=Number(args.width),height=Number(args.height);
  if(!Number.isInteger(width)||!Number.isInteger(height)||width<3||height<3||width>21||height>21)throw Error('Grid dimensions must be between 3 and 21.');
  const minScore=args.minScore===undefined?50:Number(args.minScore);
  const familiarOnly=args.familiarOnly===true;
  if(!Number.isFinite(minScore)||minScore<0||minScore>100)throw Error('Invalid minimum score.');
  const cells=normalizeCells(args.cells,width,height);
  const previous=current;
  runner=null;revision=Number(args.revision);
  if(!Number.isSafeInteger(revision)||revision<0)throw Error('A nonnegative integer revision is required.');
  ensureProfile(minScore,args.banned||[],familiarOnly);
  const slots=slotsFor(width,height,cells);
  current={revision,width,height,cells,slots,minScore,familiarOnly,state:'searching',solution:null,
    diagnostics:[],started:Date.now(),improvements:0,steps:0,validation:null,resultSerial:++resultSerial,
    planning:fromTheme,hasRebus:cells.some(c=>c.length>1),previousVisits:0,phase:'global',phaseIndex:0,restarts:0,seed:args.seed===undefined?1:Number(args.seed),strategy:args.strategy||DEFAULT_STRATEGY};
  const short=slots.filter(s=>s.cells.length<3);
  if(short.length||!connected(width,height,cells)) {
    current.state='invalid_grid';
    if(short.length)current.diagnostics.push({type:'short_entries',message:'Every Across and Down answer needs at least three squares.',cells:Array.from(new Set(short.flatMap(s=>s.cells)))});
    if(!connected(width,height,cells))current.diagnostics.push({type:'disconnected',message:'The open squares must form one connected grid.'});
    return snapshot();
  }
  const fixed=new Map();
  for(const s of slots) {
    if(!s.pattern.includes(' ')) {
      if(fixed.has(s.pattern))current.diagnostics.push({type:'duplicate_fixed',message:'The same fixed answer appears more than once: '+s.pattern,cells:s.cells.concat(fixed.get(s.pattern))});
      else fixed.set(s.pattern,s.cells);
    }else if(WordDB.numMatches(s.expandedLength,WordDB.matchingBitmap(s.pattern))===0) {
      current.diagnostics.push({type:'no_candidates',message:s.number+(s.direction===0?' Across':' Down')+' has no matching words in the selected dictionary.',number:s.number,direction:s.direction,pattern:s.pattern,cells:s.cells});
    }
  }
  if(current.diagnostics.length){current.state='impossible';return snapshot();}
  let warm=args.warmSolution;
  if(!warm&&previous&&previous.width===width&&previous.height===height)warm=previous.solution;
  if(warm&&!args.reroll) {
    const validated=validateWitness(warm,current,slots);
    if(validated.valid){current.solution=warm.slice();current.validation=validated;current.state='filled';}
  }
  current.warm=args.reroll?null:warm;
  current.phases=!args.reroll&&!current.solution?repairTemplates(warm,current):[];
  current.phases.push({cells,name:'global'});
  if(current.solution&&(current.strategy!=='crosshare'||current.hasRebus))beginOptimization();
  else makeRunner(current.phases[0]);
  return snapshot();
}

function snapshot(extra) {
  if(!current)return {ok:true,state:'idle',revision,...extra};
  return {ok:true,revision:current.revision,state:current.state,
    searching:!!runner&&!runner.completed&&current.state!=='cancelled',
    solution:current.solution?current.solution.slice():null,
    resultSerial:current.resultSerial,elapsedMs:Date.now()-current.started,
    steps:current.steps,improvements:current.improvements,phase:current.phase,strategy:current.strategy,restarts:current.restarts,
    candidateVisits:current.previousVisits+(runner?runner.candidateVisits||0:0),
    eligibleEntries:eligible.size,minScore:current.minScore,familiarOnly:current.familiarOnly,
    diagnostics:current.diagnostics,validation:current.validation,...extra};
}

function step(args) {
  if(!current)return snapshot();
  if(args.revision!==undefined&&Number(args.revision)!==current.revision)return snapshot({stale:true});
  if(!runner||runner.completed||current.state==='cancelled')return snapshot();
  const budget=Math.max(1,Math.min(50,Number(args.budgetMs)||20));
  const started=Date.now();runner.step(budget);current.steps++;current.phaseSearchMs+=Date.now()-started;
  if(runner.kind==='witness'&&current.solution)beginOptimization();
  else if(current.phase.startsWith('repair-')&&(runner.completed||current.solution||Date.now()-current.phaseStarted>=250))nextPhase(!!current.solution);
  else if(runner.completed){
    if(current.solution)current.state='complete';
    else if(runner.kind==='witness'&&current.phase==='global'&&!current.diagnostics.some(d=>d.type==='invalid_result')){
      current.state='impossible';
      current.diagnostics.push({type:'exhaustive_contradiction',message:'No full completion exists with the current fixed letters and vocabulary settings. Every remaining word assignment has been ruled out.'});
    }else current.state='no_completion_found';
  }else if(runner.kind==='witness'&&current.phase==='global'&&current.phaseSearchMs>=1000*Math.pow(2,Math.floor(current.restarts/4)))restartGlobal();
  return snapshot();
}

function candidates(args) {
  if(!current)return {ok:false,error:'No current grid.'};
  if(args.revision!==undefined&&Number(args.revision)!==current.revision)return snapshot({stale:true});
  const cell=Number(args.cell),direction=Number(args.direction)||0;
  const slot=current.slots.find(s=>s.direction===direction&&s.cells.includes(cell));
  if(!slot)return {ok:true,revision:current.revision,candidates:[],total:0};
  const used=new Set(current.slots.filter(s=>s!==slot&&!s.pattern.includes(' ')).map(s=>s.pattern));
  const matched=WordDB.matchingWords(slot.expandedLength,WordDB.matchingBitmap(slot.pattern)).filter(([w])=>!used.has(w));
  const witness=current.solution?slot.cells.map(i=>current.solution[i]).join(''):null;
  const limit=Math.max(1,Math.min(200,Number(args.limit)||40));
  const words=matched.map(([word])=>({word,score:eligible.get(word),verified:word===witness,cellTokens:slot.cells.map((_,p)=>word.slice(slot.offsets[p],slot.offsets[p]+slot.widths[p]))}));
  words.sort((a,b)=>Number(b.verified)-Number(a.verified)||b.score-a.score||a.word.localeCompare(b.word));
  return {ok:true,revision:current.revision,number:slot.number,direction:slot.direction,
    pattern:slot.pattern,cells:slot.cells,total:words.length,candidates:words.slice(0,limit)};
}

function dispatch(args) {
  switch(args.op) {
    case 'loadDictionary':return loadDictionary(args);
    case 'themeStart':
      runner=null;themePlanner=null;revision=Number(args.revision);
      themePlanner=new ThemePlanner(args);return themePlanner.snapshot();
    case 'themeStep':if(!themePlanner)throw Error('No theme search is active.');return themePlanner.step(args);
    case 'themeSnapshot':if(!themePlanner)throw Error('No theme search is active.');return themePlanner.snapshot();
    case 'themeCancel':
      if(!themePlanner)throw Error('No theme search is active.');
      if(args.revision!==undefined&&Number(args.revision)!==themePlanner.revision)return themePlanner.snapshot({stale:true});
      return themePlanner.cancel();
    case 'gridMetrics':{const width=Number(args.width),height=Number(args.height);const cells=normalizeCells(args.cells,width,height);return {ok:true,...themeMetrics(width,height,cells)};}
    case 'start':return start(args);
    case 'step':return step(args);
    case 'snapshot':return snapshot();
    case 'candidates':return candidates(args);
    case 'cancel':
      if(themePlanner&&(args.revision===undefined||Number(args.revision)===themePlanner.revision))return themePlanner.cancel();
      if(current&&(args.revision===undefined||Number(args.revision)===current.revision)){runner=null;current.state='cancelled';}
      return snapshot();
    case 'validate':
      if(!current)throw Error('No current grid.');
      return {ok:true,revision:current.revision,...validateWitness(args.solution,current,current.slots)};
    case 'dictionaryInfo':return {ok:true,entries:allWords.size,eligibleEntries:eligible.size,familiarEntries:familiarWords.size};
    default:throw Error('Unknown engine operation.');
  }
}

globalThis.CrosswordEngine = {
  command(json) {
    try{return JSON.stringify(dispatch(JSON.parse(json)));}
    catch(error){return JSON.stringify({ok:false,state:'error',revision,error:String(error&&error.message||error)});}
  }
};
