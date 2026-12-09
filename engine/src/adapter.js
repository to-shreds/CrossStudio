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
// Counts every rebuild of the eligible word list. Anything derived from the list (the Fill2
// lexicon) is cached against this number, not against the settings alone: the same settings
// over another dictionary or other quality inputs are another list.
let profileSerial = 0;
let runner = null;
let current = null;
let revision = 0;
let resultSerial = 0;
let themePlanner = null;
let repairPlanner = null;
let improvePlanner = null;
// Optional Advanced fill and personal ratings. With Advanced off and no Preferred or
// Discouraged ratings, none of this state is consulted and Standard runs unchanged.
let curatedRules = null, curatedWords = null;
let qualityInputs = null, qualityModel = null, corrections = new Map(), familiarCorrections = new Set();
const qualityCache = new Map();
let ordering = null, bandOf = word => band(eligible.get(word));
const qualityBand = q => q >= 75 ? 3 : q >= 55 ? 2 : q >= 35 ? 1 : 0;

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

const normalizeWords = list => Array.from(new Set((list||[]).map(w=>String(w).toUpperCase().replace(/[^A-Z]/g,'')).filter(Boolean))).sort();

function qualityOf(word) {
  let q=qualityCache.get(word);
  if(q===undefined){q=qualityModel(word,allWords.has(word)?allWords.get(word):corrections.get(word)||0);qualityCache.set(word,q);}
  return q;
}

// Which vocabulary gate a request asks for: 'curated', true (Familiar) or false (the source list).
function profileGate(args) {
  return args&&args.profile==='curated'?'curated':!!(args&&args.familiarOnly===true);
}

// The Curated profile (CrossStudio 1.1): every Familiar word, the reviewed short words of
// data/curated-rules.txt, and longer answers with independent evidence that an ordinary solver
// knows them: a whole word of moderate frequency, an inflection of a common word, a documented
// phrase, or a phrase made only of common words. The reviewed removals are left out. Each rule
// reads the separately licensed frequency and phrase models at run time; no merged list is stored.
function curatedAccepts(word) {
  if(curatedRules.remove.has(word))return false;
  if(curatedRules.restore.has(word))return true;
  if(familiarWords.has(word)||familiarCorrections.has(word))return true;
  if(word.length<5)return false;
  const zipf=w=>qualityModel.tokenZipf(w)||0;
  // The frequency model lists a word only from Zipf 2.0 up, so "listed at all" is the floor.
  if(zipf(word)>=2)return true;
  const lemma=qualityModel.lemmaParts(word);
  if(lemma&&lemma.every(p=>zipf(p)>=(p.length<=2?3:2.8)))return true;
  for(const base of inflectionCandidates(word))if(base.length>=4&&zipf(base)>=2)return true;
  if(word.length<6)return false;
  const a=qualityModel.analyze(word);
  if(lemma)return a.zipf>=1.6;
  return a.kind==='segmented'&&!!a.parts&&a.parts.length<=4&&a.parts.every(p=>zipf(p)>=(p.length<=2?4.5:3.5));
}

function curatedSet() {
  if(curatedWords)return curatedWords;
  if(!curatedRules)throw Error('The Curated vocabulary rules have not been loaded.');
  if(!familiarityLoaded||familiarWords.size===0)throw Error('The familiar vocabulary list has not been loaded.');
  if(!qualityInputs)throw Error('The Curated vocabulary needs the word-quality inputs, which have not been loaded.');
  if(!qualityModel)qualityModel=createQualityModel(qualityInputs.tokens,qualityInputs.lemmas);
  curatedWords=new Set();
  for(const word of allWords.keys())if(curatedAccepts(word))curatedWords.add(word);
  for(const word of corrections.keys())if(curatedAccepts(word))curatedWords.add(word);
  return curatedWords;
}

function parseCuratedRules(text) {
  const rules={remove:new Set(),restore:new Set()};
  let section=null;
  for(const raw of String(text).split(/\r?\n/)){
    const line=raw.trim();
    if(!line||line.startsWith('#'))continue;
    if(line==='[remove]'||line==='[restore]'){section=line.slice(1,-1);continue;}
    if(!section||!/^[A-Z]{3,21}$/.test(line))throw Error('Invalid Curated vocabulary rules.');
    rules[section].add(line);
  }
  if(!rules.restore.size)throw Error('The Curated vocabulary rules are empty.');
  return rules;
}

function ensureProfile(minScore,banned,familiarOnly=false,advanced=false,ratings=null) {
  if(familiarOnly&&(!familiarityLoaded||familiarWords.size===0))throw Error('The familiar vocabulary list has not been loaded.');
  if(advanced&&!qualityInputs)throw Error('Advanced fill needs the word-quality inputs, which have not been loaded.');
  const ban=normalizeWords(banned);
  const bannedSet=new Set(ban);
  const preferred=normalizeWords(ratings&&ratings.preferred).filter(w=>!bannedSet.has(w));
  const discouraged=normalizeWords(ratings&&ratings.discouraged).filter(w=>!bannedSet.has(w)&&!preferred.includes(w));
  const personal=advanced||preferred.length>0||discouraged.length>0;
  const key=personal?JSON.stringify([minScore,ban,familiarOnly,advanced,preferred,discouraged]):JSON.stringify([minScore,ban,familiarOnly]);
  if(key===profileKey)return;
  const curated=familiarOnly==='curated'?curatedSet():null;
  const admits=curated?word=>curated.has(word):familiarOnly?word=>familiarWords.has(word):null;
  const admitsCorrection=curated?word=>curated.has(word):familiarOnly?word=>familiarCorrections.has(word):null;
  eligible=new Map();
  for(const [word,score] of allWords)if(score>=minScore&&!bannedSet.has(word)&&(!admits||admits(word)))eligible.set(word,score);
  if(advanced)for(const [word,score] of corrections)if(!eligible.has(word)&&score>=minScore&&!bannedSet.has(word)&&(!admitsCorrection||admitsCorrection(word)))eligible.set(word,score);
  if(!personal){
    ordering=null;bandOf=word=>band(eligible.get(word));
  }else{
    if(advanced&&!qualityModel)qualityModel=createQualityModel(qualityInputs.tokens,qualityInputs.lemmas);
    const up=new Set(preferred),down=new Set(discouraged);
    const tier=word=>up.has(word)?1:down.has(word)?-1:0;
    const base=advanced?word=>qualityBand(qualityOf(word)):word=>band(eligible.get(word));
    bandOf=word=>{const t=tier(word);return t>0?3:t<0?0:base(word);};
    ordering={advanced,quality:advanced?qualityOf:null,tier:up.size||down.size?tier:null,preferred:up,discouraged:down};
  }
  const pairs=Array.from(eligible.keys(),w=>[w,bandOf(w)]);
  WordDB.setDb(WordDB.rawBuild(pairs));
  profileKey=key;profileSerial++;
}

function loadDictionary(args) {
  runner=null;current=null;themePlanner=null;repairPlanner=null;profileKey=null;
  allWords=new Map();
  familiarityLoaded=typeof args.familiarText==='string'||typeof args.familiarTokens==='string';
  familiarityModelCounts=null;
  curatedRules=typeof args.curatedRules==='string'?parseCuratedRules(args.curatedRules):null;curatedWords=null;
  qualityInputs=null;qualityModel=null;qualityCache.clear();corrections=new Map();familiarCorrections=new Set();ordering=null;
  familyCache.clear();flagCache.clear();runCache.clear();improvePlanner=null;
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
  if(typeof args.qualityTokens==='string'||typeof args.phraseLemmas==='string'||typeof args.scoreCorrections==='string')loadQuality(args);
  ensureProfile(args.minScore===undefined?50:Number(args.minScore),args.banned||[],profileGate(args),args.advanced===true,args.ratings||null);
  const extra=qualityInputs?{qualityAvailable:true,corrections:corrections.size,qualityModelCounts:qualityModel?qualityModel.modelCounts:null}:{};
  return {ok:true,state:'ready',entries:allWords.size,eligibleEntries:eligible.size,familiarEntries:familiarWords.size,familiarOnly:args.familiarOnly===true,...(curatedRules?{curatedAvailable:true}:{}),...(args.profile==='curated'?{profile:'curated'}:{}),familiarityModelCounts,rejectedLines:rejected,maxLength:21,...extra};
}

// The word-quality inputs are loaded only when Advanced fill is first used, so Standard
// never parses or holds them. Corrections apply only to words the source list omits.
function loadQuality(args) {
  if(typeof args.qualityTokens!=='string'||typeof args.phraseLemmas!=='string'||typeof args.scoreCorrections!=='string')throw Error('Advanced fill needs the quality tokens, phrase lemmas and score corrections together.');
  const next=new Map();
  for(const raw of args.scoreCorrections.split(/\r?\n/)){
    const line=raw.trim();if(!line||line.startsWith('#'))continue;
    const [word,value]=line.split(';');const score=Number(value);
    if(!/^[A-Z]{3,21}$/.test(word)||!Number.isFinite(score)||score<0||score>100)throw Error('Invalid score correction.');
    if(!allWords.has(word))next.set(word,score);
  }
  // The Familiar profile admits a corrected entry only if it passes the same familiarity gate.
  // The gate is rebuilt here and released afterward, so Standard never holds it.
  const familiar=typeof args.familiarTokens==='string'?createFamiliarityGate(args.familiarTokens,args.familiarExceptions||''):word=>familiarWords.has(word);
  familiarCorrections=new Set(Array.from(next.keys()).filter(word=>familiar(word)));
  if(typeof args.curatedRules==='string')curatedRules=parseCuratedRules(args.curatedRules);
  curatedWords=null;
  corrections=next;qualityInputs={tokens:args.qualityTokens,lemmas:args.phraseLemmas};
  qualityModel=createQualityModel(qualityInputs.tokens,qualityInputs.lemmas);qualityCache.clear();familyCache.clear();flagCache.clear();
  // The eligible list can depend on these inputs (Advanced values, corrections, Curated), so the
  // next request rebuilds it.
  profileKey=null;
  return {ok:true,qualityAvailable:true,corrections:corrections.size,familiarCorrections:familiarCorrections.size,qualityModelCounts:qualityModel.modelCounts};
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
  let minWordScore=100,totalScore=0,scored=0,manualExceptions=0,requiredExceptions=0;
  // A required word outside the wordlist is allowed as that one answer; nothing else is.
  const requiredWords=Array.isArray(request.required)?request.required:[];
  const custom=new Set(requiredWords.filter(r=>r.custom).map(r=>r.word));
  for(const slot of slots) {
    const word=slot.cells.map(i=>solution[i]).join('');
    if(used.has(word))failures.push('duplicate:'+word);
    used.add(word);
    const manual=slot.cells.every(i=>request.cells[i]!==' ');
    if(!eligible.has(word)) {
      if(manual)manualExceptions++;else if(custom.has(word))requiredExceptions++;else failures.push('ineligible:'+word);
    } else {
      const s=eligible.get(word);minWordScore=Math.min(minWordScore,s);totalScore+=s;scored++;
    }
  }
  // Every required word must be a complete answer of the fill.
  for(const r of requiredWords)if(!used.has(r.word))failures.push('required-missing:'+r.word);
  const result={valid:failures.length===0,failures,minWordScore:scored?minWordScore:null,
    averageWordScore:scored?Math.round(totalScore/scored*10)/10:null,manualExceptions,entryCount:slots.length,
    ...(requiredWords.length?{requiredWords:requiredWords.length,requiredExceptions}:{})};
  if(ordering)Object.assign(result,personalSummary(solution,request,slots));
  return result;
}

// Ratings and quality describe automatic answers only; answers the constructor typed are never counted.
function personalSummary(solution,request,slots) {
  let preferred=0,discouraged=0,total=0,count=0,lowest=null;
  for(const slot of slots) {
    if(slot.cells.every(i=>request.cells[i]!==' '))continue;
    const word=slot.cells.map(i=>solution[i]).join('');
    if(ordering.preferred.has(word))preferred++;
    if(ordering.discouraged.has(word))discouraged++;
    if(ordering.quality&&eligible.has(word)){const q=ordering.quality(word);total+=q;count++;lowest=lowest===null?q:Math.min(lowest,q);}
  }
  const summary={preferredAnswers:preferred,discouragedAnswers:discouraged};
  if(ordering.quality)Object.assign(summary,{averageQuality:count?Math.round(total/count*10)/10:null,minQuality:lowest});
  return summary;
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
    if((!manuallyFixed&&(!eligible.has(word)||ordering&&ordering.discouraged.has(word)))||seenWords.has(word)) {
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
    // An improvement may never add Discouraged answers to the fill it replaces.
    if(ordering&&current.solution&&current.validation&&checked.discouragedAnswers>current.validation.discouragedAnswers)return;
    const changed=!current.solution||solution.join('')!==current.solution.join('');
    if(changed){current.solution=solution.slice();current.validation=checked;current.improvements++;current.resultSerial=++resultSerial;}
    current.state='filled';
  };
  const random=seededRandom(current.seed+current.phaseIndex+current.restarts);
  if(!current.hasRebus&&(current.strategy==='crosshare'||optimize)){
    runner=new Autofiller(template.cells,current.width,current.height,new Set(),new Set(),(_input,solution)=>onResult(solution),()=>{});
    runner.kind='crosshare';runner.random=random;
    if(optimize&&current.solution){
      runner.solnCost=current.slots.reduce((total,s)=>{const w=s.cells.map(i=>current.solution[i]).join('');return total+(eligible.has(w)?WordDB.scoreToCost(bandOf(w)):5)+0.01;},0);
    }
  }else{
    // Advanced alternates: even restarts order candidates by quality, odd restarts by crossing
    // flexibility alone (ratings still apply), so a grid Standard can fill is not lost to quality
    // ordering; the optimizer's quality bands then improve whichever fill is found first.
    let order=ordering&&ordering.quality&&current.restarts%2?(ordering.tier?{...ordering,quality:null}:null):ordering;
    // Discouraged answers are used only when needed: they are left out until a search without them
    // is exhausted, and after about four seconds without a fill they are allowed on alternate attempts.
    const exclude=!!(order&&order.discouraged.size&&!current.allowDiscouraged&&(current.restarts<4||current.restarts%2===0));
    if(exclude)order={...order,excludeDiscouraged:true};
    runner=new WitnessFinder(template.cells,current.slots,current.restarts%2?null:current.warm,random,onResult,order);
    runner.excludedDiscouraged=exclude;
  }
}

// With a fill policy, the first checked fill is followed by the policy search instead of the
// legacy optimizer. A settled request (an applied alternative or improvement) keeps its fill.
function beginPolicy(){
  if(runner)current.previousVisits+=runner.candidateVisits||0;
  const best={solution:current.solution.slice(),report:evaluatePolicy(current.solution,current),validation:current.validation};
  current.report=best.report;current.pool.offer(best.solution,best.report,best.validation);
  if(current.settle||current.planning){runner=null;current.state='complete';current.phase=current.planning?'verified_theme':'settled';return;}
  current.phase='policy';current.state='filled';current.firstWitnessMs=Date.now()-current.started;
  current.onBetter=b=>{current.solution=b.solution.slice();current.validation=b.validation;current.report=b.report;current.improvements++;current.resultSerial=++resultSerial;};
  runner=new PolicyRunner(current,best);
  syncPolicy();
  if(runner.completed)current.state='complete';
}

function syncPolicy(){
  if(runner&&runner.kind==='policy'){current.proof=runner.proof;current.policyDiagnostics=runner.diagnostics;current.policyReason=runner.reason;current.policyStats=runner.stats;}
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
  if(!fromTheme){themePlanner=null;repairPlanner=null;improvePlanner=null;}
  if(!allWords.size)throw Error('Load the dictionary first.');
  const width=Number(args.width),height=Number(args.height);
  if(!Number.isInteger(width)||!Number.isInteger(height)||width<3||height<3||width>21||height>21)throw Error('Grid dimensions must be between 3 and 21.');
  const minScore=args.minScore===undefined?50:Number(args.minScore);
  const familiarOnly=profileGate(args);
  if(!Number.isFinite(minScore)||minScore<0||minScore>100)throw Error('Invalid minimum score.');
  const cells=normalizeCells(args.cells,width,height);
  const previous=current;
  runner=null;revision=Number(args.revision);
  if(!Number.isSafeInteger(revision)||revision<0)throw Error('A nonnegative integer revision is required.');
  const advanced=args.advanced===true;
  const solver=Number(args.solver)===2?2:1;
  // The 1.1 runner always works under a policy; a request without one asks for no requirements.
  const policy=args.policy?normalizePolicy(args.policy):solver===2?normalizePolicy({pangram:'off',duplication:'off',intensity:'quick'}):null;
  if(policy&&policy.duplication!=='off'&&!qualityModel)throw Error('Repeated-word checks need the word-quality inputs, which have not been loaded.');
  ensureProfile(minScore,args.banned||[],familiarOnly,advanced,args.ratings||null);
  const slots=slotsFor(width,height,cells);
  current={revision,width,height,cells,slots,minScore,familiarOnly,advanced,state:'searching',solution:null,
    diagnostics:[],started:Date.now(),improvements:0,steps:0,validation:null,resultSerial:++resultSerial,
    planning:fromTheme,hasRebus:cells.some(c=>c.length>1),previousVisits:0,phase:'global',phaseIndex:0,restarts:0,seed:args.seed===undefined?1:Number(args.seed),strategy:args.strategy||DEFAULT_STRATEGY,
    ...(solver===2?{solver:2}:{})};
  if(policy)Object.assign(current,{policy,settle:args.settle===true,deadline:current.started+policy.budgetMs,pool:new FillPool(slots,6),
    report:null,proof:null,policyDiagnostics:[],policyReason:null});
  const short=slots.filter(s=>s.cells.length<3);
  if(short.length||!connected(width,height,cells)) {
    current.state='invalid_grid';
    if(short.length)current.diagnostics.push({type:'short_entries',message:'Every Across and Down answer needs at least three squares.',cells:Array.from(new Set(short.flatMap(s=>s.cells)))});
    if(!connected(width,height,cells))current.diagnostics.push({type:'disconnected',message:'The open squares must form one connected grid.'});
    return snapshot();
  }
  const fixed=new Map();
  // A required word from outside the wordlist is a word for this request (solver 2), so an answer
  // it fits is not out of words.
  const customRequired=solver===2&&Array.isArray(args.required)?args.required.map(requiredWord).filter(w=>w&&!eligible.has(w)):[];
  const customFits=s=>customRequired.some(w=>w.length===s.expandedLength&&Array.from(s.pattern).every((c,i)=>c===' '||c===w[i]));
  for(const s of slots) {
    if(!s.pattern.includes(' ')) {
      if(fixed.has(s.pattern))current.diagnostics.push({type:'duplicate_fixed',message:'The same fixed answer appears more than once: '+s.pattern,cells:s.cells.concat(fixed.get(s.pattern))});
      else fixed.set(s.pattern,s.cells);
    }else if(WordDB.numMatches(s.expandedLength,WordDB.matchingBitmap(s.pattern))===0&&!customFits(s)) {
      current.diagnostics.push({type:'no_candidates',message:s.number+(s.direction===0?' Across':' Down')+' has no matching words in the selected dictionary.',number:s.number,direction:s.direction,pattern:s.pattern,cells:s.cells});
    }
  }
  if(current.diagnostics.length){current.state='impossible';return snapshot();}
  if(current.solver===2)return startFill2(args);
  let warm=args.warmSolution;
  if(!warm&&previous&&previous.width===width&&previous.height===height)warm=previous.solution;
  if(warm&&!args.reroll) {
    const validated=validateWitness(warm,current,slots);
    // A previous fill that uses a Discouraged answer is only a repair hint, so the answer
    // is replaced when a fill without it can be found.
    if(validated.valid&&!validated.discouragedAnswers){current.solution=warm.slice();current.validation=validated;current.state='filled';}
  }
  current.warm=args.reroll?null:warm;
  current.phases=!args.reroll&&!current.solution?repairTemplates(warm,current):[];
  current.phases.push({cells,name:'global'});
  if(current.solution&&current.policy)beginPolicy();
  else if(current.solution&&(current.strategy!=='crosshare'||current.hasRebus))beginOptimization();
  else makeRunner(current.phases[0]);
  return snapshot();
}

// One item of a request's `required` list as an answer: letters only, upper case.
function requiredWord(item) {
  return String(item&&item.word!==undefined?item.word:item).toUpperCase().replace(/[^A-Z]/g,'');
}

// CrossStudio 1.1 fill: one runner builds the fill, repairs missing letters and polishes it.
// cells holds only what is locked; hints (optional, same shape) holds the letters now shown,
// which the search may keep or replace. required lists words that must appear as whole answers.
function startFill2(args) {
  const slots=current.slots;
  const required=[];
  for(const item of Array.isArray(args.required)?args.required:[]){
    const word=requiredWord(item);
    if(!word)continue;
    if(required.some(r=>r.word===word))continue;
    const direction=item&&item.direction!==undefined&&item.direction!==null?Number(item.direction):null;
    const numbers=item&&Array.isArray(item.slots)?item.slots.map(Number):null;
    const fits=slots.filter(s=>s.expandedLength===word.length&&(direction===null||s.direction===direction)&&(!numbers||numbers.includes(s.index)));
    if(!fits.length&&!slots.some(s=>s.pattern===word)){
      current.diagnostics.push({type:'required_no_slot',message:word+' has no answer of '+word.length+' letters to go in.',word});
      continue;
    }
    required.push({word,slots:fits.map(s=>s.index),custom:!eligible.has(word)});
  }
  if(current.diagnostics.length){current.state='impossible';current.proof={type:'required_no_slot'};return snapshot();}
  current.required=required;
  let hints=Array.isArray(args.hints)&&args.hints.length===current.cells.length?args.hints.map(t=>t===null||t===''?' ':String(t).toUpperCase()):null;
  if(!hints&&Array.isArray(args.warmSolution)&&args.warmSolution.length===current.cells.length)hints=args.warmSolution.map(String);
  current.warm=args.reroll?null:hints;
  // settle: a fill the constructor just chose (or one that is on screen and already meets the
  // requirements) is kept exactly. When the hints are a complete fill that passes the separate check
  // for this request, it is reported with its policy report and nothing is searched. Hints that are
  // not such a fill are searched as usual.
  if(args.settle===true&&hints&&!args.reroll){
    const solution=hints.map((t,i)=>current.cells[i]==='.'?'.':t);
    const validation=validateWitness(solution,current,slots);
    if(validation.valid){
      current.solution=solution;current.validation=validation;current.report=evaluatePolicy(solution,current);
      current.pool.offer(solution,current.report,validation);
      current.firstWitnessMs=0;current.improvements=1;current.state='complete';current.phase='settled';
      runner=null;
      return snapshot();
    }
  }
  current.phase='construct';
  current.onBetter=b=>{
    current.solution=b.solution.slice();current.validation=b.validation;current.report=b.report;current.improvements++;current.resultSerial=++resultSerial;
    if(current.firstWitnessMs===undefined)current.firstWitnessMs=Date.now()-current.started;
    current.state='filled';
  };
  runner=new FillRunner(current);
  syncFill2();
  return snapshot();
}

function syncFill2() {
  if(!runner||runner.kind!=='fill2')return;
  current.phase=runner.stage;current.policyDiagnostics=runner.diagnostics;current.policyReason=runner.reason;current.policyStats=runner.stats;
  // A proof about the requirements (no fill can meet them) is reported as soon as it is known.
  if(runner.best&&runner.policyProof)current.proof=runner.policyProof;
  if(!runner.completed)return;
  if(runner.best)current.state='complete';
  else if(runner.proof){
    current.proof=runner.proof;current.state='impossible';
    if(!current.diagnostics.some(d=>d.type==='exhaustive_contradiction')){
      // Name the answer where the contradiction surfaced, when the proof found one, so the app can show it.
      const detail=runner.proof.detail,at=detail&&Number.isInteger(detail.slot)?current.slots[detail.slot]:null;
      if(runner.proof.type==='required')current.diagnostics.push({type:'exhaustive_contradiction',required:true,
        message:'No fill of this grid holds every required word with the selected word list. Remove a required word, change the grid, or use a broader word list.',detail:{type:'required'}});
      else if(runner.proof.type==='area')current.diagnostics.push({type:'exhaustive_contradiction',area:true,cells:runner.proof.cells,
        message:'No words from the selected word list fit this area. Change the blocks or locked letters there, or use a broader word list.',detail:{type:'area'}});
      else current.diagnostics.push(at
        ?{type:'exhaustive_contradiction',message:'No word fits '+at.number+(at.direction===0?' Across':' Down')+' with the locked letters around it.',number:at.number,direction:at.direction,cells:at.cells,detail:runner.proof}
        :{type:'exhaustive_contradiction',message:'No full completion exists with the current locked letters, required words and vocabulary settings. Every remaining word assignment has been ruled out.',detail:runner.proof});
    }
  }else current.state='no_completion_found';
}

function snapshot(extra) {
  if(!current)return {ok:true,state:'idle',revision,...extra};
  return {ok:true,revision:current.revision,state:current.state,
    searching:!!runner&&!runner.completed&&current.state!=='cancelled',
    solution:current.solution?current.solution.slice():null,
    resultSerial:current.resultSerial,elapsedMs:Date.now()-current.started,
    steps:current.steps,improvements:current.improvements,phase:current.phase,strategy:current.strategy,restarts:current.restarts,
    candidateVisits:current.previousVisits+(runner?runner.candidateVisits||0:0),
    eligibleEntries:eligible.size,minScore:current.minScore,familiarOnly:current.familiarOnly===true,...(current.familiarOnly==='curated'?{profile:'curated'}:{}),
    ...(current.advanced?{advanced:true}:{}),
    diagnostics:current.diagnostics,validation:current.validation,...(current.policy?policySnapshot():{}),...extra};
}

function policySnapshot() {
  const searching=!!runner&&!runner.completed&&current.state!=='cancelled';
  let policyDiagnostics=current.policyDiagnostics;
  if(current.solution&&lockedRepeatBlocks(current.report)&&!policyDiagnostics.some(d=>d.type==='locked_repeat')){
    policyDiagnostics=policyDiagnostics.concat([{type:'locked_repeat',message:'Locked answers repeat a word, so no fill can meet the repeat rule. Unlock one of them or allow the repeat.',
      families:current.report.duplication.lockedRepeats.map(f=>({key:f.key,answers:f.answers.map(a=>({number:a.number,direction:a.direction,word:a.word}))}))}]);
  }
  return {policy:current.report,policyState:current.solution?policyState(current.report,searching,current.proof):searching?'searching':'not_found',
    policyDiagnostics,policyReason:current.policyReason,policyStats:current.policyStats||null,alternativesCount:current.pool.items.length,
    intensity:current.policy.intensity,budgetMs:current.policy.budgetMs};
}

function alternatives(args) {
  if(!current||!current.pool)return {ok:true,revision,alternatives:[]};
  if(args.revision!==undefined&&Number(args.revision)!==current.revision)return {ok:true,revision:current.revision,stale:true,alternatives:[]};
  const base=current.solution,key=s=>s.join('|');
  return {ok:true,revision:current.revision,alternatives:current.pool.items.map((item,k)=>({id:k+1,current:!!base&&key(item.solution)===key(base),
    solution:item.solution.slice(),summary:policySummary(item.report),policy:item.report,validation:item.validation,
    changes:base?changedAnswers(base,item.solution,current.slots):[]}))};
}

// Read-only review of one complete grid for the Quality screen (CrossStudio 1.0). Stateless: it
// does not touch the running search. Familiarity values come from the word-frequency model and are
// labeled as heuristics; nothing here claims a publisher's or a solver's judgment.
function qualityReview(args) {
  if(!allWords.size)throw Error('Load the dictionary first.');
  const width=Number(args.width),height=Number(args.height);
  if(!Number.isInteger(width)||!Number.isInteger(height)||width<3||height<3||width>21||height>21)throw Error('Grid dimensions must be between 3 and 21.');
  const cells=normalizeCells(args.cells,width,height);
  if(!Array.isArray(args.solution)||args.solution.length!==cells.length)throw Error('A complete fill is required.');
  const solution=args.solution.map(String);
  const slots=slotsFor(width,height,cells);
  const policy=normalizePolicy(args.policy||{});
  const haveModel=!!qualityModel;
  if(!haveModel)policy.duplication='off';
  const report=evaluatePolicy(solution,{cells,slots,policy});
  const answers=slots.map(s=>{
    const word=s.cells.map(i=>solution[i]).join(''),authored=s.cells.every(i=>cells[i]!==' ');
    const a=haveModel?qualityModel.analyze(word):null;
    return {number:s.number,direction:s.direction,cells:s.cells.slice(),word,authored,
      sourceScore:allWords.has(word)?allWords.get(word):null,quality:haveModel?qualityOf(word):null,
      zipf:a?a.zipf:null,kind:a?a.kind:null,flags:a?a.flags:[]};
  });
  // Squares where two answers that are rare in the frequency data cross. Rare words are often
  // names or specialist terms, but the data cannot tell which, so these are review prompts only.
  const rare=answers.map(a=>a.zipf!==null&&a.zipf<2.6);
  const owner=new Map(),crossings=[];
  answers.forEach((a,k)=>{if(!rare[k])return;for(const i of a.cells){if(owner.has(i))crossings.push({cell:i,answers:[owner.get(i),k]});else owner.set(i,k);}});
  return {ok:true,model:haveModel,policy:report,answers,crossings,
    threeLetter:answers.filter(a=>a.cells.length===3).length,
    abbreviations:answers.filter(a=>a.flags.includes('abbreviation')).length,
    partials:answers.filter(a=>a.flags.includes('partial')).length};
}

function step(args) {
  if(!current)return snapshot();
  if(args.revision!==undefined&&Number(args.revision)!==current.revision)return snapshot({stale:true});
  if(!runner||runner.completed||current.state==='cancelled')return snapshot();
  const budget=Math.max(1,Math.min(50,Number(args.budgetMs)||20));
  if(runner.kind==='fill2'){runner.step(budget);current.steps++;syncFill2();return snapshot();}
  const started=Date.now();runner.step(budget);current.steps++;current.phaseSearchMs+=Date.now()-started;
  syncPolicy();
  if(current.policy&&runner.kind!=='policy'&&current.solution)beginPolicy();
  else if(runner.kind==='witness'&&current.solution)beginOptimization();
  else if(current.phase.startsWith('repair-')&&(runner.completed||current.solution||Date.now()-current.phaseStarted>=250))nextPhase(!!current.solution);
  else if(runner.completed){
    if(current.solution)current.state='complete';
    else if(runner.kind==='witness'&&current.phase==='global'&&runner.excludedDiscouraged){current.allowDiscouraged=true;restartGlobal();}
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
  // cells (optional): the letters to match instead of the ones the running search was started with,
  // so the app can ask for words that fit the entered letters, or only the locked ones, whichever
  // search is running. The layout must be the current one.
  let slots=current.slots;
  if(Array.isArray(args.cells)){
    const cells=normalizeCells(args.cells,current.width,current.height);
    if(cells.some((c,i)=>(c==='.')!==(current.cells[i]==='.')))return {ok:false,error:'The letters to match must use the current layout.'};
    slots=slotsFor(current.width,current.height,cells);
  }
  const slot=slots.find(s=>s.direction===direction&&s.cells.includes(cell));
  if(!slot)return {ok:true,revision:current.revision,candidates:[],total:0};
  const used=new Set(slots.filter(s=>s!==slot&&!s.pattern.includes(' ')).map(s=>s.pattern));
  const matched=WordDB.matchingWords(slot.expandedLength,WordDB.matchingBitmap(slot.pattern)).filter(([w])=>!used.has(w));
  const witness=current.solution?slot.cells.map(i=>current.solution[i]).join(''):null;
  const limit=Math.max(1,Math.min(200,Number(args.limit)||40));
  const words=matched.map(([word])=>({word,score:eligible.get(word),verified:word===witness,cellTokens:slot.cells.map((_,p)=>word.slice(slot.offsets[p],slot.offsets[p]+slot.widths[p]))}));
  if(ordering){
    for(const w of words){
      if(ordering.preferred.has(w.word))w.rating='preferred';else if(ordering.discouraged.has(w.word))w.rating='discouraged';
      if(ordering.quality)w.quality=ordering.quality(w.word);
    }
    const tier=w=>w.rating==='preferred'?1:w.rating==='discouraged'?-1:0;
    words.sort((a,b)=>Number(b.verified)-Number(a.verified)||tier(b)-tier(a)||(ordering.quality?b.quality-a.quality:0)||b.score-a.score||a.word.localeCompare(b.word));
  }else words.sort((a,b)=>Number(b.verified)-Number(a.verified)||b.score-a.score||a.word.localeCompare(b.word));
  return {ok:true,revision:current.revision,number:slot.number,direction:slot.direction,
    pattern:slot.pattern,cells:slot.cells,total:words.length,candidates:words.slice(0,limit)};
}

function dispatch(args) {
  switch(args.op) {
    case 'loadDictionary':return loadDictionary(args);
    case 'themeStart':
      runner=null;themePlanner=null;repairPlanner=null;improvePlanner=null;revision=Number(args.revision);
      themePlanner=new ThemePlanner(args);return themePlanner.snapshot();
    case 'themeStep':if(!themePlanner)throw Error('No theme search is active.');return themePlanner.step(args);
    case 'themeSnapshot':if(!themePlanner)throw Error('No theme search is active.');return themePlanner.snapshot();
    case 'themeCancel':
      if(!themePlanner)throw Error('No theme search is active.');
      if(args.revision!==undefined&&Number(args.revision)!==themePlanner.revision)return themePlanner.snapshot({stale:true});
      return themePlanner.cancel();
    case 'repairStart':
      runner=null;themePlanner=null;repairPlanner=null;improvePlanner=null;revision=Number(args.revision);
      repairPlanner=new RepairPlanner(args);return repairPlanner.snapshot();
    case 'repairStep':if(!repairPlanner)throw Error('No repair search is active.');return repairPlanner.step(args);
    case 'repairSnapshot':if(!repairPlanner)throw Error('No repair search is active.');return repairPlanner.snapshot();
    case 'repairCancel':
      if(!repairPlanner)throw Error('No repair search is active.');
      if(args.revision!==undefined&&Number(args.revision)!==repairPlanner.revision)return repairPlanner.snapshot({stale:true});
      return repairPlanner.cancel();
    case 'gridMetrics':{const width=Number(args.width),height=Number(args.height);const cells=normalizeCells(args.cells,width,height);return {ok:true,...themeMetrics(width,height,cells)};}
    case 'start':return start(args);
    case 'step':return step(args);
    case 'snapshot':return snapshot();
    case 'candidates':return candidates(args);
    case 'alternatives':return alternatives(args);
    case 'eligibility':{
      // Which of these answers the given vocabulary settings admit (for required words and tests).
      ensureProfile(args.minScore===undefined?50:Number(args.minScore),args.banned||[],profileGate(args),args.advanced===true,args.ratings||null);
      const words=(args.words||[]).map(w=>String(w).toUpperCase().replace(/[^A-Z]/g,''));
      return {ok:true,eligibleEntries:eligible.size,words:words.map(word=>({word,eligible:eligible.has(word)}))};
    }
    case 'wordQuality':{
      // The quality model's value and flags for each answer (for the Quality screen and benchmarks).
      if(!qualityModel)throw Error('Word quality needs the word-quality inputs, which have not been loaded.');
      const words=(args.words||[]).map(w=>String(w).toUpperCase().replace(/[^A-Z]/g,''));
      return {ok:true,words:words.map(word=>({word,quality:qualityOf(word),flags:answerFlags(word)}))};
    }
    case 'wordFamilies':{
      // Repeated-word check for a list of answers (for fixtures and the Quality screen).
      if(!qualityModel)throw Error('Repeated-word checks need the word-quality inputs, which have not been loaded.');
      // An entry that is null, empty or still has a blank is an incomplete answer: it is skipped
      // and keeps its index, so a partly filled grid can be checked as it stands.
      const words=(args.words||[]).map(w=>w===null||w===undefined||/[^A-Za-z]/.test(String(w))||!String(w).length?null:String(w).toUpperCase());
      if(words.some(w=>w!==null&&(w.length<3||w.length>252)))throw Error('Each answer needs at least three letters.');
      return {ok:true,keys:words.map(w=>{if(w===null)return null;const f=familyKeys(w);return {word:w,strict:Array.from(f.strict).sort(),advisory:Array.from(f.advisory).sort()};}),
        families:repeatFamilies(words,new Set(normalizeWords(args.allowedRepeats))).map(f=>({key:f.key,keys:f.keys,kind:f.kind,reason:f.reason,
          answers:f.members.map(a=>words[a]),indexes:f.members,also:f.also.map(a=>words[a]),alsoIndexes:f.also}))};
    }
    case 'policyReport':{
      // A policy report for any complete fill of the current grid (for the Quality screen).
      if(!current)throw Error('No current grid.');
      const policy=normalizePolicy(args.policy||{});
      if(policy.duplication!=='off'&&!qualityModel)throw Error('Repeated-word checks need the word-quality inputs, which have not been loaded.');
      const solution=Array.isArray(args.solution)?args.solution.map(String):current.solution;
      if(!solution)throw Error('No complete fill to check.');
      return {ok:true,revision:current.revision,validation:validateWitness(solution,current,current.slots),policy:evaluatePolicy(solution,{cells:current.cells,slots:current.slots,policy})};
    }
    case 'qualityReview':return qualityReview(args);
    case 'improveStart':
      runner=null;themePlanner=null;repairPlanner=null;improvePlanner=null;revision=Number(args.revision);
      improvePlanner=new ImprovePlanner(args);return improvePlanner.snapshot();
    case 'improveStep':if(!improvePlanner)throw Error('No improvement search is active.');return improvePlanner.step(args);
    case 'improveSnapshot':if(!improvePlanner)throw Error('No improvement search is active.');return improvePlanner.snapshot();
    case 'improveCancel':
      if(!improvePlanner)throw Error('No improvement search is active.');
      if(args.revision!==undefined&&Number(args.revision)!==improvePlanner.revision)return improvePlanner.snapshot({stale:true});
      return improvePlanner.cancel();
    case 'cancel':
      if(themePlanner&&(args.revision===undefined||Number(args.revision)===themePlanner.revision))return themePlanner.cancel();
      if(repairPlanner&&(args.revision===undefined||Number(args.revision)===repairPlanner.revision))return repairPlanner.cancel();
      if(improvePlanner&&(args.revision===undefined||Number(args.revision)===improvePlanner.revision))return improvePlanner.cancel();
      if(current&&(args.revision===undefined||Number(args.revision)===current.revision)){runner=null;current.state='cancelled';}
      return snapshot();
    case 'loadQuality':return loadQuality(args);
    case 'validate':
      if(!current)throw Error('No current grid.');
      return {ok:true,revision:current.revision,...validateWitness(args.solution,current,current.slots)};
    case 'dictionaryInfo':return {ok:true,entries:allWords.size,eligibleEntries:eligible.size,familiarEntries:familiarWords.size,
      ...(qualityInputs?{qualityAvailable:true,corrections:corrections.size}:{})};
    default:throw Error('Unknown engine operation.');
  }
}

globalThis.CrosswordEngine = {
  command(json) {
    try{return JSON.stringify(dispatch(JSON.parse(json)));}
    catch(error){return JSON.stringify({ok:false,state:'error',revision,error:String(error&&error.message||error)});}
  }
};
