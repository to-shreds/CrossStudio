// Personal editorial policy for automatic fill (CrossStudio 1.0): pangram coverage, repeated-word
// families and the fill objective, plus the bounded neighborhood search that looks for fills that
// meet them. None of this runs unless a request carries a policy, so the legacy Standard path,
// its fixed-seed traces and Advanced fill without policies are unchanged.
//
// Every fill this code offers is a complete witness that validateWitness checked independently.
// Policy reports are recomputed from the finished fill, never taken from search bookkeeping.
const LETTERS='ABCDEFGHIJKLMNOPQRSTUVWXYZ';
// Words too common to make two answers a repeat when they share them.
const FUNCTION_WORDS=new Set('A AN THE AND OR NOR BUT OF TO IN ON AT BY FOR WITH FROM AS INTO ONTO UPON IS IT ITS BE AM ARE WAS WERE BEEN I ME MY WE US OUR YOU YOUR HE HIM HIS SHE HER THEY THEM THEIR THIS THAT SO NO NOT DO DOES DID HAS HAVE HAD'.split(' '));
// Shared particles (TAKE OUT / WORK OUT) are worth a look but are not a clear repeat.
const PARTICLES=new Set('OUT UP OFF DOWN OVER AWAY BACK'.split(' '));
// Structural words that phrases share constantly (ALL IN / ALL EARS, GET LOST / GET A RAISE):
// worth a look, never a clear repeat. Contractions are written without their apostrophe.
const LIGHT_WORDS=new Set('ALL ANY SOME ONE ONES NOW HOW WHO WHAT WHEN WHERE WHY YES HERE THERE THEN THAN TOO VERY JUST ALSO ONLY MORE MOST MUCH MANY WILL WOULD CAN COULD SHOULD MAY MIGHT MUST LETS DONT CANT WONT ISNT ARENT WASNT DIDNT ITS IM ILL IVE YOURE THATS WHATS THERES HERES WHOS HOWS GET GETS GOT GO GOES LET'.split(' '));
// Short words an answer may run together around its meaningful words (OR SO IT SEEMS).
const JOINING_WORDS=new Set('A I AN AS AT BY IN IS IT ME MY NO OF ON OR SO TO UP US WE'.split(' '));
// Words that look inflected but are not the plural or verb form of the shorter word.
const NOT_INFLECTED=new Set('EVENING CEILING STERLING SHILLING PUDDING SIBLING NEWS GOODS MEANS ODDS ARMS WITS SPECTACLES'.split(' '));
const DERIVATIONAL=['NESS','MENT','LESS','FUL','ABLE','IBLE','ATION','TION','ITY','ISM','IST','IZE','ISH','ER','ERS','LY'];
const POLICY_DEFAULT_MS={quick:20000,balanced:30000,best:60000,deep:180000};
// Neighborhood sizes and per-attempt allowances by search intensity. Quick stops at the first fill
// that meets the requirements; Balanced and Best keep improving until the allowance ends or the
// search stops finding improvements (so it never spins without purpose).
// Windows are square areas of the grid (5 x 5, 7 x 7, 9 x 9) reworked as a unit, the way a
// constructor reworks a corner; answers that leave the window keep their letters outside it.
const POLICY_LIMITS={
  quick:{taskMs:250,maxRadius:1,windows:[5,7,9],stall:40},
  balanced:{taskMs:400,maxRadius:1,windows:[5,7,9],stall:90},
  best:{taskMs:800,maxRadius:2,windows:[5,7,9,11],stall:220}
};
const familyCache=new Map(),flagCache=new Map(),runCache=new Map();

function normalizePolicy(p) {
  if(!p||typeof p!=='object')throw Error('A fill policy must be an object.');
  const level=v=>v==='prefer'||v==='require'?v:'off';
  const intensity=['quick','balanced','best','deep'].includes(p.intensity)?p.intensity:'balanced';
  const rare=Array.from(new Set(String(p.rareLetters===undefined?'JKQVXZ':p.rareLetters).toUpperCase().replace(/[^A-Z]/g,''))).join('');
  const target=Math.max(1,Math.min(3,Math.round(Number(p.rareTarget)||2)));
  const budget=Number(p.budgetMs);
  return {pangram:level(p.pangram),duplication:level(p.duplication),intensity,rareLetters:rare,rareTarget:target,
    doublePangram:p.doublePangram===true,budgetMs:Number.isFinite(budget)&&budget>0?Math.max(500,Math.min(600000,budget)):POLICY_DEFAULT_MS[intensity],
    allowed:new Set(normalizeWords(p.allowedRepeats)),overused:new Set(normalizeWords(p.overused))};
}

const knownWord=w=>allWords.has(w)||corrections.has(w);

// Plural and verb endings with a known shorter form. Returns null for a base word.
// The base forms an inflected word could come from, most likely first (JETS: JET; TRIED: TRY).
function inflectionCandidates(word) {
  const n=word.length;
  if(n<4)return [];
  const tries=[];
  if(word.endsWith('S')&&!/(SS|US|IS)$/.test(word))tries.push(word.slice(0,-1));
  if(/(S|X|Z|CH|SH)ES$/.test(word))tries.push(word.slice(0,-2));
  if(word.endsWith('IES')&&n>=5)tries.push(word.slice(0,-3)+'Y');
  if(word.endsWith('IED')&&n>=5)tries.push(word.slice(0,-3)+'Y');
  // A stem ending consonant-vowel-consonant doubles its last letter before -ED and -ING (RAT,
  // RATTED), so an undoubled form belongs to the word with a final E (RATE, RATED).
  const stems=s=>/[^AEIOU][AEIOU][^AEIOUWXY]$/.test(s)?[s+'E',s]:[s,s+'E'];
  if(word.endsWith('ED')&&n>=5){const s=word.slice(0,-2);tries.push(...stems(s));if(/(.)\1$/.test(s))tries.push(s.slice(0,-1));}
  if(word.endsWith('ING')&&n>=6){const s=word.slice(0,-3);tries.push(...stems(s));if(/(.)\1$/.test(s))tries.push(s.slice(0,-1));}
  return tries.filter(base=>base.length>=3);
}

function inflectionBase(word) {
  for(const base of inflectionCandidates(word))if(knownWord(base))return base;
  return null;
}

function zipfOf(word) {
  const a=qualityModel.analyze(word);
  return a.kind==='whole'?a.zipf:0;
}

// The words an answer is made of, for repeat checks. A WordNet phrase supplies its own word breaks
// and is trusted. A single known word has no parts. Anything else is split here: every part must
// be a joining word or function word, or a word of three or more letters that is common in its
// own right (Zipf 3 or more), with at least one such word; the split with the most common parts
// wins. The split is sure when every meaningful part is a common word (Zipf 4 or more), so a name
// broken into rarer pieces (HEN REID) is only worth a look, and a run of letters that only splits
// into rare fragments (OR SOI TSE EMS for OR SO IT SEEMS) gives no parts at all.
const partsCache=new Map();
function answerParts(word) {
  let hit=partsCache.get(word);
  if(hit!==undefined)return hit;
  if(partsCache.size>=60000)partsCache.clear();
  // The same order of evidence as the quality model: a WordNet phrase, then a single known word.
  const whole=qualityModel.tokenZipf(word);
  let a=null;
  if(qualityModel.isLemma(word))a=qualityModel.analyze(word);
  if(a&&a.kind==='phrase'&&a.parts.length>=2)hit={parts:a.parts.slice(),sure:true};
  else if(whole!==undefined||word.length<5)hit=null;
  else{
    const n=word.length,memo=new Map();
    const best=(pos,count,content)=>{
      if(pos===n)return count>=2&&content>=1?{cost:0,parts:[]}:null;
      if(count>=6)return null;
      const id=pos*32+count*4+content;
      if(memo.has(id))return memo.get(id);
      let found=null;
      for(let end=pos+1;end<=n;end++){
        const part=word.slice(pos,end);
        const joining=JOINING_WORDS.has(part)||FUNCTION_WORDS.has(part);
        const z=part.length>=3||joining?qualityModel.tokenZipf(part)||0:0;
        if(!joining&&z<3)continue;
        const rest=best(end,count+1,content||(!joining?1:0));
        if(!rest)continue;
        // A joining word costs about as much as a common word, so rare fragments never beat it
        // (ITS A START, not ITS AST ART).
        // Each extra part costs as much as a fairly common word, so AS AN ASIDE beats AS AN A SIDE.
        const cost=rest.cost+1e-4+(joining?Math.pow(10,-Math.max(z,4.5)):Math.pow(10,-z));
        if(!found||cost<found.cost)found={cost,parts:[part,...rest.parts]};
      }
      memo.set(id,found);
      return found;
    };
    const split=best(0,0,0);
    if(!split)hit=null;
    else{
      const content=split.parts.filter(p=>p.length>=3&&!FUNCTION_WORDS.has(p)&&!PARTICLES.has(p)&&!LIGHT_WORDS.has(p));
      hit={parts:split.parts,sure:content.length>=1&&content.every(p=>(qualityModel.tokenZipf(p)||0)>=4)};
    }
  }
  partsCache.set(word,hit);
  return hit;
}

// Family keys of one answer. Strict keys mark clear repeats (same word, its plural or verb form,
// or a meaningful word of a known or confidently split phrase); advisory keys mark possible
// repeats to review (uncertain splits, shared particles, derived words, lexicalized plurals).
function familyKeys(word) {
  let f=familyCache.get(word);
  if(f)return f;
  const strict=new Set(),advisory=new Set();
  const inflected=inflectionBase(word);
  let base=word;
  if(inflected&&NOT_INFLECTED.has(word)){strict.add(word);advisory.add(inflected);}
  else{base=inflected||word;strict.add(base);}
  if(qualityModel){
    const split=answerParts(base);
    if(split)for(const part of split.parts){
      if(part.length<3||FUNCTION_WORDS.has(part))continue;
      const key=inflectionBase(part)||part;
      if(PARTICLES.has(part)||LIGHT_WORDS.has(part)||!split.sure)advisory.add(key);else strict.add(key);
    }
  }
  for(const suffix of DERIVATIONAL){
    if(!base.endsWith(suffix)||base.length-suffix.length<4)continue;
    const stem=base.slice(0,-suffix.length);
    for(const s of [stem,stem+'E',stem.endsWith('I')?stem.slice(0,-1)+'Y':null])if(s&&knownWord(s)&&!strict.has(s)){advisory.add(s);break;}
  }
  for(const k of strict)advisory.delete(k);
  f={strict,advisory};
  if(familyCache.size>=250000)familyCache.clear();
  familyCache.set(word,f);
  return f;
}

// Longest common substring (answers are at most 21 letters, so this stays small; cached by pair).
function commonRun(a,b) {
  const id=a+'|'+b;let hit=runCache.get(id);
  if(hit)return hit;
  if(runCache.size>=40000)runCache.clear();
  hit=commonRunRaw(a,b);runCache.set(id,hit);return hit;
}
function commonRunRaw(a,b) {
  let best=0,at=0;const prev=new Array(b.length+1).fill(0);
  for(let i=1;i<=a.length;i++){
    let diag=0;
    for(let j=1;j<=b.length;j++){
      const keep=prev[j];
      prev[j]=a[i-1]===b[j-1]?diag+1:0;
      if(prev[j]>best){best=prev[j];at=i;}
      diag=keep;
    }
  }
  return {length:best,text:a.slice(at-best,at)};
}

function wordValue(word) {
  if(ordering&&ordering.quality)return qualityOf(word);
  return eligible.has(word)?eligible.get(word):50;
}

function answerFlags(word) {
  if(!qualityModel||!(ordering&&ordering.quality))return [];
  let f=flagCache.get(word);
  if(!f){f=qualityModel.analyze(word).flags;if(flagCache.size>=60000)flagCache.clear();flagCache.set(word,f);}
  return f;
}

// Contribution of one automatic answer to the fill objective. Typed answers are never scored.
function answerContribution(word,policy) {
  const value=wordValue(word);
  let c=Math.max(-5,Math.min(5,(value-50)/10));
  const advanced=!!(ordering&&ordering.quality);
  if(advanced?value<35:value<40)c-=1.5;
  c-=answerFlags(word).length;
  if(ordering&&ordering.preferred.has(word))c+=2;
  if(ordering&&ordering.discouraged.has(word))c-=4;
  if(policy.overused.has(word))c-=1;
  return c;
}

// The policy report for one complete fill. ctx needs cells (the request: typed letters, blanks and
// blocks), slots and policy. This is the separate policy check used for every displayed fill.
function evaluatePolicy(solution,ctx) {
  const p=ctx.policy,slots=ctx.slots;
  const words=slots.map(s=>s.cells.map(i=>solution[i]).join(''));
  // An answer is locked when the request fixes every one of its squares. Locks say nothing about
  // whether a repeat is intended: only an explicit allowance does.
  const authored=slots.map(s=>s.cells.every(i=>ctx.cells[i]!==' '));
  const counts=new Array(26).fill(0);
  // Each white square counts once, whichever answers cross it; a rebus square counts every letter it holds.
  for(let i=0;i<solution.length;i++){
    if(ctx.cells[i]==='.')continue;
    const token=String(solution[i]);
    for(let k=0;k<token.length;k++){const c=token.charCodeAt(k)-65;if(c>=0&&c<26)counts[c]++;}
  }
  const missing=[];for(let c=0;c<26;c++)if(!counts[c])missing.push(LETTERS[c]);
  const rare={};for(const L of p.rareLetters)rare[L]=counts[L.charCodeAt(0)-65];
  const rareDeficits={};for(const L of p.rareLetters){const d=Math.max(0,p.rareTarget-rare[L]);if(d)rareDeficits[L]=d;}
  const doubleMissing=[];for(let c=0;c<26;c++)if(counts[c]<2)doubleMissing.push(LETTERS[c]);
  const pangram={mode:p.pangram,counts,missing,rare,rareTarget:p.rareTarget,rareDeficits,satisfied:missing.length===0,
    ...(p.doublePangram?{doublePangram:true,doubleMissing}:{})};
  const answer=a=>({number:slots[a].number,direction:slots[a].direction,word:words[a],locked:authored[a],authored:authored[a],cells:slots[a].cells.slice()});
  const strict=[],advisory=[],allowedFamilies=[];
  if(p.duplication!=='off')for(const f of repeatFamilies(words,p.allowed)){
    const item={key:f.key,keys:f.keys,kind:f.kind,reason:f.reason,answers:f.members.map(answer),also:f.also.map(answer)};
    ({strict,advisory,allowed:allowedFamilies})[f.kind].push(item);
  }
  // Locked answers that clearly repeat one another cannot be cured by any fill: the report says so
  // (lockedConflicts, lockedRepeats) and the searches stop trying. The check reads the locked
  // answers alone, so a family that also has an unlocked member is still counted.
  let lockedRepeats=[];
  if(strict.length){
    const lockedIndex=[];authored.forEach((v,a)=>{if(v)lockedIndex.push(a);});
    if(lockedIndex.length>1)lockedRepeats=repeatFamilies(lockedIndex.map(a=>words[a]),p.allowed).filter(f=>f.kind==='strict')
      .map(f=>({key:f.key,answers:f.members.map(m=>answer(lockedIndex[m]))}));
  }
  const duplication={mode:p.duplication,strictConflicts:strict.length,advisories:advisory.length,lockedConflicts:lockedRepeats.length,lockedRepeats,
    strict,advisory,allowed:allowedFamilies,satisfied:strict.length===0};
  // Objective over automatic answers only.
  let objective=0,total=0,count=0,weak=[];
  const advanced=!!(ordering&&ordering.quality);
  const lowAnswers=new Set();
  words.forEach((w,a)=>{
    if(authored[a])return;
    objective+=answerContribution(w,p);
    const v=wordValue(w);total+=v;count++;
    if(advanced?v<35:v<40)weak.push(w);
    if(advanced&&v<40)lowAnswers.add(a);
  });
  // Two weak answers crossing each other make a square that is hard to get from either direction.
  let obscureCrossings=0;
  if(lowAnswers.size>1){
    const byCell=new Map();
    for(const a of lowAnswers)for(const i of slots[a].cells){if(byCell.has(i))obscureCrossings++;else byCell.set(i,a);}
  }
  objective-=obscureCrossings;
  objective-=2*advisory.length;
  if(p.pangram!=='off'){
    for(const L of p.rareLetters)objective+=Math.min(rare[L],p.rareTarget);
    if(p.doublePangram)objective+=0.8*(26-doubleMissing.length);
  }
  const qualifies=(p.pangram!=='require'||missing.length===0)&&(p.duplication!=='require'||strict.length===0);
  return {qualifies,pangram,duplication,objective:Math.round(objective*100)/100,
    averageValue:count?Math.round(total/count*10)/10:null,valueKind:advanced?'quality':'source score',
    weakAnswers:weak,obscureCrossings,automaticAnswers:count,
    rankMissing:p.pangram==='off'?0:missing.length,rankStrict:p.duplication==='off'?0:strict.length};
}

// Repeated-word families among a list of answers (CrossStudio 1.1). words may hold null for an
// answer that is not complete yet. A family is one shared key with every answer that carries it,
// each answer listed once:
//   strict    two or more answers carry the key clearly (the same word, its plural or verb form,
//             or a meaningful word of a phrase) and no allowance covers them;
//   allowed   the same, but the constructor allowed the key or enough of the answers that fewer
//             than two remain unresolved; shown as waived, never as passed;
//   advisory  worth a look only: an uncertain split, a shared particle or light word, a derived
//             word, or two long answers that are nearly the same.
// Nothing here looks at who entered an answer or whether it is locked. Families with the same
// members are merged, keeping every key, so one pair of answers is never counted twice.
function repeatFamilies(words,allowed) {
  allowed=allowed||new Set();
  const byKey=new Map();
  words.forEach((w,a)=>{
    if(!w)return;
    const f=familyKeys(w);
    const add=(k,clear)=>{let m=byKey.get(k);if(!m){m=new Map();byKey.set(k,m);}if(clear||!m.has(a))m.set(a,clear||m.get(a)===true);};
    for(const k of f.strict)add(k,true);
    for(const k of f.advisory)add(k,false);
  });
  const merged=new Map();
  for(const [key,m] of byKey){
    if(m.size<2)continue;
    const all=Array.from(m.keys()).sort((x,y)=>x-y),clear=all.filter(a=>m.get(a));
    let kind,members,also;
    if(clear.length>=2){
      const open=clear.filter(a=>!allowed.has(words[a]));
      kind=allowed.has(key)||open.length<2?'allowed':'strict';members=clear;also=all.filter(a=>!m.get(a));
    }else{kind='advisory';members=all;also=[];}
    const id=kind+'|'+members.join(',');
    const old=merged.get(id);
    if(old){old.keys.push(key);for(const a of also)if(!old.also.includes(a))old.also.push(a);}
    else merged.set(id,{kind,members,also,keys:[key]});
  }
  const families=[];
  for(const f of merged.values()){
    const memberWords=f.members.map(a=>words[a]);
    // The key shown is a whole answer when one is the shared word itself, else the longest key.
    f.keys.sort((x,y)=>y.length-x.length||(x<y?-1:1));
    const whole=f.keys.find(k=>memberWords.some(w=>w===k||inflectionBase(w)===k));
    const key=whole||f.keys[0];
    const same=memberWords.every(w=>w===memberWords[0]);
    const forms=!same&&memberWords.every(w=>w===key||inflectionBase(w)===key);
    const reason=f.kind==='advisory'?'possible':same?'same':forms?'forms':'shared';
    f.also.sort((x,y)=>x-y);
    families.push({key,keys:f.keys,kind:f.kind,reason,members:f.members,also:f.also});
  }
  // Long answers that are nearly the same and share no family yet.
  const together=new Set();
  for(const f of families)for(let i=0;i<f.members.length;i++)for(let j=i+1;j<f.members.length;j++)together.add(f.members[i]+':'+f.members[j]);
  const long=[];words.forEach((w,a)=>{if(w&&w.length>=8)long.push(a);});
  for(let i=0;i<long.length;i++)for(let j=i+1;j<long.length;j++){
    const a=long[i],b=long[j];
    if(together.has(a+':'+b))continue;
    const run=commonRun(words[a],words[b]);
    if(run.length>=6&&run.length>=0.6*Math.min(words[a].length,words[b].length))
      families.push({key:run.text,keys:[run.text],kind:allowed.has(run.text)||allowed.has(words[a])||allowed.has(words[b])?'allowed':'advisory',reason:'similar',members:[a,b],also:[]});
  }
  const rank={strict:0,allowed:1,advisory:2};
  return families.sort((x,y)=>rank[x.kind]-rank[y.kind]||x.members[0]-y.members[0]||(x.key<y.key?-1:1));
}

// True when report a ranks above report b: requirements met first, then fewer missing letters,
// then fewer clear repeats, then the objective.
function policyBetter(a,b) {
  if(!b)return true;
  if(a.qualifies!==b.qualifies)return a.qualifies;
  if(a.rankMissing!==b.rankMissing)return a.rankMissing<b.rankMissing;
  if(a.rankStrict!==b.rankStrict)return a.rankStrict<b.rankStrict;
  return a.objective>b.objective+1e-9;
}

// Whether a required repeat rule is defeated by the locked answers themselves.
function lockedRepeatBlocks(report) {
  return !!report&&report.duplication.mode==='require'&&report.duplication.lockedConflicts>0;
}

function policyState(report,searching,proof) {
  if(!report)return 'searching';
  if(report.qualifies)return 'qualified';
  if(proof||lockedRepeatBlocks(report))return 'impossible';
  return searching?'searching':'not_found';
}

// A short public summary of a report, for alternatives and proposals.
function policySummary(report) {
  return {qualifies:report.qualifies,missing:report.pangram.missing,rareDeficits:report.pangram.rareDeficits,
    strictConflicts:report.duplication.strictConflicts,advisories:report.duplication.advisories,
    objective:report.objective,averageValue:report.averageValue,weakAnswers:report.weakAnswers.length};
}

function changedAnswers(from,to,slots) {
  const out=[];
  for(const s of slots){
    const a=s.cells.map(i=>from[i]).join(''),b=s.cells.map(i=>to[i]).join('');
    if(a!==b)out.push({number:s.number,direction:s.direction,from:a,to:b,cells:s.cells.slice()});
  }
  return out;
}

// Distinct verified fills seen during a search, best first. Near-identical variants (fewer than
// two different answers from a kept fill) are merged, keeping the better one.
class FillPool {
  constructor(slots,limit=6){this.slots=slots;this.limit=limit;this.items=[];}
  differs(x,y){let n=0;for(const s of this.slots){for(const i of s.cells)if(x[i]!==y[i]){n++;break;}if(n>=2)return true;}return false;}
  offer(solution,report,validation) {
    for(let k=0;k<this.items.length;k++){
      const item=this.items[k];
      if(!this.differs(item.solution,solution)){
        if(policyBetter(report,item.report)){this.items[k]={solution:solution.slice(),report,validation};this.sort();}
        return;
      }
    }
    if(this.items.length>=this.limit&&!policyBetter(report,this.items[this.items.length-1].report))return;
    this.items.push({solution:solution.slice(),report,validation});this.sort();
    if(this.items.length>this.limit)this.items.length=this.limit;
  }
  sort(){this.items.sort((x,y)=>policyBetter(x.report,y.report)?-1:policyBetter(y.report,x.report)?1:0);}
}

// Bounded large-neighborhood search over a checked fill. Each attempt releases a few answers
// (an answer that could supply a missing letter, one side of a repeat, or a weak answer, plus
// crossing answers) and searches that region exactly with the shared witness search, keeping
// everything else fixed. A fill replaces the best one only when it ranks higher.
class PolicyRunner {
  constructor(ctx,best) {
    this.kind='policy';this.ctx=ctx;this.policy=ctx.policy;this.completed=false;
    this.candidateVisits=0;this.visitBase=0;this.limits=POLICY_LIMITS[this.policy.intensity]||POLICY_LIMITS.best;
    this.random=seededRandom(((Number(ctx.seed)|0)*7919+104729)|0);
    // Larger grids get one larger window size as well.
    this.limits={...this.limits,windows:ctx.width*ctx.height>300?this.limits.windows.concat([this.limits.windows[this.limits.windows.length-1]+2]):this.limits.windows};
    this.best=best;this.task=null;this.tasks=0;this.stall=0;this.improvements=0;this.reason=null;
    this.deadline=ctx.deadline;this.proof=null;this.impossibleLetters=new Set();this.global=null;this.globalSlices=0;
    this.region=ctx.region||null;this.pool=ctx.pool||null;this.diagnostics=[];this.discarded=0;
    // Per attempt kind: [attempts, improvements, ms, ruled out at once, ruled out after search, out of time].
    this.stats={letter:[0,0,0,0,0,0],rare:[0,0,0,0,0,0],restart:[0,0,0,0,0,0],restartCold:[0,0,0,0,0,0],repeat:[0,0,0,0,0,0],improve:[0,0,0,0,0,0],global:[0,0,0,0,0,0]};
    const slots=ctx.slots,byCell=new Map();
    slots.forEach(s=>s.cells.forEach(i=>{if(!byCell.has(i))byCell.set(i,[]);byCell.get(i).push(s.index);}));
    this.crossers=slots.map(s=>Array.from(new Set(s.cells.flatMap(i=>byCell.get(i)))).filter(b=>b!==s.index));
    this.releasable=i=>ctx.cells[i]===' '&&(!this.region||this.region.has(i));
    this.changeable=slots.map(s=>s.cells.some(this.releasable));
    this.hostTries=new Map();this.radiusTries=new Map();this.restarts=0;
    // The fixed part of every attempt: typed letters, plus suggested letters outside the region.
    this.base=ctx.cells.map((c,i)=>c===' '&&this.region&&!this.region.has(i)?best.solution[i]:c);
    // The exhaustive search can only finish on small or heavily typed grids, so it runs only there.
    this.openCells=this.base.filter(c=>c===' ').length;
    if(!this.changeable.some(Boolean)){this.finish('nothing_to_change');return;}
    this.feasibility=this.policy.pangram!=='off'?this.makeFeasibility():null;
  }
  // Arc consistency over the whole request (no search) shows which letters can appear at all.
  // A letter no consistent answer can hold proves that no complete fill contains it.
  makeFeasibility() {
    const finder=new WitnessFinder(this.base,this.ctx.slots,null,()=>0.5,()=>{},null);
    const open=this.ctx.slots.map((_,a)=>a).filter(a=>!finder.fixed[a]);
    const ds=finder.domains.slice();
    return {finder,ds,generator:finder.propagate(ds,open)};
  }
  finishFeasibility(ok) {
    const {finder,ds}=this.feasibility;this.feasibility=null;
    if(!ok)return;
    let possible=0;
    for(let a=0;a<ds.length;a++){
      if(finder.fixed[a]){for(const ch of finder.wordOf(ds,a))possible|=1<<(ch.charCodeAt(0)-65);continue;}
      for(let c=0;c<26;c++)if(!(possible&(1<<c))&&(ds[a]&finder.containsMask(a,c)))possible|=1<<c;
    }
    this.hosts=new Array(26);this.ac={finder,ds};
    for(let c=0;c<26;c++){
      if(!(possible&(1<<c))){this.impossibleLetters.add(LETTERS[c]);continue;}
      this.hosts[c]=[];
      for(let a=0;a<ds.length;a++)if(this.changeable[a]&&!finder.fixed[a]&&(ds[a]&finder.containsMask(a,c)))this.hosts[c].push(a);
    }
    if(this.impossibleLetters.size){
      const letters=Array.from(this.impossibleLetters).join(', ');
      this.proof={kind:'letters',letters:Array.from(this.impossibleLetters)};
      this.diagnostics.push({type:'pangram_impossible',letters:Array.from(this.impossibleLetters),
        message:'No answer that fits the fixed letters and the selected wordlist can hold '+letters+', so no complete fill of this grid can use every letter.'});
    }
  }
  finish(reason){this.completed=true;this.reason=reason;this.task=null;}
  neighborhood(seeds,radius) {
    let set=new Set(seeds);
    for(let r=0;r<radius;r++){const next=new Set(set);for(const a of set)for(const b of this.crossers[a])next.add(b);set=next;}
    const cells=new Set();
    for(const a of set)for(const i of this.ctx.slots[a].cells)if(this.releasable(i))cells.add(i);
    return cells;
  }
  pick(list) {return list[Math.floor(this.random()*list.length)];}
  window(center,size) {
    const w=this.ctx.width,h=this.ctx.height,r=Math.floor(size/2),cx=center%w,cy=Math.floor(center/w),cells=new Set();
    for(let y=Math.max(0,cy-r);y<=Math.min(h-1,cy+r);y++)for(let x=Math.max(0,cx-r);x<=Math.min(w-1,cx+r);x++){const i=y*w+x;if(this.releasable(i))cells.add(i);}
    return cells;
  }
  // A window around an answer, at least as wide as the answer where possible, plus the answer itself.
  hostArea(host,attempt) {
    const slot=this.ctx.slots[host],sizes=this.limits.windows;
    const size=Math.max(sizes[attempt%sizes.length],Math.min(sizes[sizes.length-1],slot.cells.length|1));
    const area=this.window(slot.cells[Math.floor(slot.cells.length/2)],size);
    for(const i of slot.cells)if(this.releasable(i))area.add(i);
    return area;
  }
  attempts(key) {
    const n=this.radiusTries.get(key)||0;this.radiusTries.set(key,n+1);return n;
  }
  makeTask(kind,seeds,radius,hooks={},area=null,warm=null) {
    const cells=area||this.neighborhood(seeds,radius);
    // Squares holding a letter that appears only once stay put (outside a fresh restart), so a
    // local change cannot quietly cost the pangram a letter it already has.
    // A repeat that window reworks keep failing to clear may release those squares too (every third
    // try); the ranking still refuses any result that loses a letter.
    const release=kind==='repeat'&&hooks.release;
    if(this.policy.pangram!=='off'&&kind!=='restart'&&kind!=='restartCold'&&!release){
      const counts=this.best.report.pangram.counts;
      for(const i of Array.from(cells)){const t=this.best.solution[i];for(let k=0;k<t.length;k++)if(counts[t.charCodeAt(k)-65]===1){cells.delete(i);break;}}
    }
    if(!cells.size)return null;
    const template=this.best.solution.map((c,i)=>cells.has(i)?' ':this.base[i]===' '?c:this.base[i]);
    const runner=this;
    const finder=new WitnessFinder(template,this.ctx.slots,warm,seededRandom(this.tasks*2654435761+Number(this.ctx.seed||1)),
      solution=>runner.adopt(solution),ordering,{
        domainMasks:hooks.domainMasks||null,skip:hooks.skip||null,choose:hooks.choose||null,unchoose:hooks.unchoose||null,
        accept:(ds,f)=>runner.consider(f.solutionOf(ds),cells)
      });
    return {kind,finder,cells,spent:0,offers:0,improvements:this.improvements,limit:this.limits.taskMs*Math.max(1,Math.min(4,Math.ceil(cells.size/40)))};
  }
  // Called for every complete fill an attempt finds. Ranking only; the fill is checked in adopt().
  consider(solution,cells) {
    let same=true;for(const i of cells)if(solution[i]!==this.best.solution[i]){same=false;break;}
    if(same)return false;
    const report=evaluatePolicy(solution,this.ctx);
    if(policyBetter(report,this.best.report))return true;
    // Close runners-up become alternatives; a few per attempt keeps the list varied and cheap.
    const b=this.best.report,task=this.task;
    if(this.pool&&task&&task.offers<3&&report.qualifies===b.qualifies&&report.rankMissing<=b.rankMissing&&report.rankStrict<=b.rankStrict&&report.objective>=b.objective-4){
      const validation=validateWitness(solution,this.ctx,this.ctx.slots);
      if(validation.valid&&!(ordering&&this.best.validation&&validation.discouragedAnswers>this.best.validation.discouragedAnswers)){task.offers++;this.pool.offer(solution,report,validation);}
    }
    return false;
  }
  adopt(solution) {
    const validation=validateWitness(solution,this.ctx,this.ctx.slots);
    if(!validation.valid){this.discarded++;this.diagnostics.push({type:'invalid_result',message:'A policy search result failed validation and was discarded.',details:validation.failures});return;}
    // An improvement may never add Discouraged answers to the fill it replaces.
    if(ordering&&this.best.validation&&validation.discouragedAnswers>this.best.validation.discouragedAnswers)return;
    const report=evaluatePolicy(solution,this.ctx);
    if(!policyBetter(report,this.best.report))return;
    this.best={solution:solution.slice(),report,validation};this.improvements++;this.stall=0;
    if(this.pool)this.pool.offer(solution,report,validation);
    if(this.ctx.onBetter)this.ctx.onBetter(this.best);
  }
  // A search over every open square that accepts only fills meeting the requirements. Its pruning is
  // sound, so if it runs to the end it proves that no fill meets them with these letters and words.
  makeGlobal() {
    const p=this.policy,ctx=this.ctx,runner=this;
    const fixedStrict=new Map();
    ctx.slots.forEach((s,a)=>{if(s.cells.every(i=>this.base[i]!==' ')){const w=s.cells.map(i=>this.base[i]).join('');for(const k of familyKeys(w).strict)fixedStrict.set(k,w);}});
    let nodes=0;
    const hooks={
      skip:p.duplication==='require'?(a,word)=>{
        for(const k of familyKeys(word).strict){
          const other=fixedStrict.get(k);
          if(other!==undefined&&!p.allowed.has(k)&&!p.allowed.has(word)&&!p.allowed.has(other))return true;
        }
        return false;
      }:null,
      prune:p.pangram==='require'?(ds,f)=>{
        if((++nodes&7)!==0)return true;
        let need=0x3ffffff;
        for(let a=0;a<ds.length&&need;a++){
          if(f.fixed[a]){for(const ch of f.wordOf(ds,a))need&=~(1<<(ch.charCodeAt(0)-65));continue;}
          let m=need;
          while(m){const low=m&-m;const c=31-Math.clz32(low);if(ds[a]&f.containsMask(a,c))need&=~low;m^=low;}
        }
        return need===0;
      }:null,
      accept:(ds,f)=>{const report=evaluatePolicy(f.solutionOf(ds),ctx);return report.qualifies&&policyBetter(report,runner.best.report);}
    };
    const task={kind:'global',finder:null,cells:null,spent:0,offers:3,improvements:this.improvements,limit:this.limits.taskMs,persistent:true,found:false};
    task.finder=new WitnessFinder(this.base,ctx.slots,null,seededRandom(Number(ctx.seed||1)+31),solution=>{task.found=true;runner.adopt(solution);},ordering,hooks);
    return task;
  }
  nextTask() {
    const r=this.best.report,p=this.policy;
    this.tasks++;
    const missing=p.pangram==='off'?[]:r.pangram.missing.filter(L=>!this.impossibleLetters.has(L));
    const unmet=!r.qualifies&&(p.pangram==='require'||p.duplication==='require');
    // Every fourth attempt continues the exhaustive search while a requirement is unmet. It is
    // skipped for a selected region, where running out would prove nothing about the whole grid.
    if(unmet&&!this.proof&&!this.region&&this.openCells<=64&&this.tasks%15===0){
      if(!this.global)this.global=this.makeGlobal();
      if(!this.global.finder.completed){this.global.spent=0;this.global.improvements=this.improvements;return this.global;}
    }
    if(missing.length&&this.hosts){
      // Window reworks are cheap (they usually settle in milliseconds); a fresh restricted fill
      // costs about as much as the first fill, so it runs only now and then.
      if(!this.region&&missing.length>=2&&this.tasks%20===5)return this.restartTask(missing);
      return this.letterTask(this.pick(missing),false);
    }
    // Repeats that local reworks cannot clear get a repeat-aware fresh fill now and then.
    if(r.duplication.strict.length&&!this.region&&this.tasks%20===5)return this.restartTask([]);
    if(r.duplication.strict.length&&this.random()<0.85){
      const conflict=this.pick(r.duplication.strict);
      const auto=conflict.answers.filter(x=>!x.authored).map(x=>this.ctx.slots.findIndex(s=>s.number===x.number&&s.direction===x.direction)).filter(a=>a>=0&&this.changeable[a]);
      if(auto.length){
        // The shorter answer is usually easier to replace.
        auto.sort((x,y)=>this.ctx.slots[x].cells.length-this.ctx.slots[y].cells.length);
        const host=auto.length>1&&this.random()<0.3?auto[1]:auto[0],key=conflict.key;
        const tries=this.attempts('d'+host),area=this.hostArea(host,tries);
        return this.makeTask('repeat',[host],0,{release:tries%3===2,skip:(a,word)=>a===host&&(familyKeys(word).strict.has(key)||familyKeys(word).advisory.has(key))},area);
      }
    }
    if(p.pangram!=='off'&&this.hosts&&this.random()<0.35){
      const want=Object.keys(r.pangram.rareDeficits).filter(L=>!this.impossibleLetters.has(L));
      if(p.doublePangram)for(const L of r.pangram.doubleMissing||[])if(!this.impossibleLetters.has(L))want.push(L);
      if(want.length)return this.letterTask(this.pick(want),true);
    }
    return this.improveTask();
  }
  // Words of a slot's length that contain letter c.
  letterMask(a,c) {
    const slot=this.ctx.slots[a],d=WitnessFinder.data(slot.expandedLength||slot.cells.length);
    let m=0n;for(let p=0;p<d.length;p++)m|=WitnessFinder.mask(d,p,c);
    return m;
  }
  // Rework a square window around a short answer that can hold the letter, with that answer
  // restricted to words containing it. Answers that leave the window keep their outside letters.
  letterTask(letter,extra) {
    const c=letter.charCodeAt(0)-65,hosts=this.hosts[c]||[];
    if(!hosts.length)return this.improveTask();
    const n=this.attempts('L'+letter),sizes=this.limits.windows,size=sizes[n%sizes.length],sol=this.best.solution;
    const fits=hosts.filter(a=>{const slot=this.ctx.slots[a];return slot.cells.length<=size&&!slot.cells.map(i=>sol[i]).join('').includes(letter);});
    const pool=fits.length?fits:hosts;
    let host=pool[0],bestScore=Infinity;
    for(const a of pool){const score=(this.hostTries.get(c*1000+a)||0)+2*this.random();if(score<bestScore){bestScore=score;host=a;}}
    this.hostTries.set(c*1000+host,(this.hostTries.get(c*1000+host)||0)+1);
    const slot=this.ctx.slots[host];
    const area=this.window(slot.cells[Math.floor(slot.cells.length/2)],size);
    for(const i of slot.cells)if(this.releasable(i))area.add(i);
    return this.makeTask(extra?'rare':'letter',[host],0,{domainMasks:new Map([[host,this.letterMask(host,c)]])},area);
  }
  // Repeat avoidance while a fresh fill is built: a candidate that shares a clear family word with
  // an answer already chosen (or typed) is skipped. Answers settled by propagation alone are
  // checked when the fill is complete, so this only narrows the search, never the check.
  repeatHooks() {
    const p=this.policy,ctx=this.ctx,active=new Map();
    if(p.duplication==='off')return {};
    const add=(word,keys)=>{for(const k of keys){if(!active.has(k))active.set(k,[]);active.get(k).push(word);}};
    ctx.slots.forEach(s=>{if(s.cells.every(i=>this.base[i]!==' ')){const w=s.cells.map(i=>this.base[i]).join('');add(w,familyKeys(w).strict);}});
    return {
      skip:(a,word)=>{
        if(p.allowed.has(word))return false;
        for(const k of familyKeys(word).strict){
          if(p.allowed.has(k))continue;
          const others=active.get(k);
          if(others&&others.length&&others.some(o=>!p.allowed.has(o)))return true;
        }
        return false;
      },
      choose:(a,word)=>{const keys=Array.from(familyKeys(word).strict);add(word,keys);return keys;},
      unchoose:keys=>{for(const k of keys)active.get(k).pop();}
    };
  }
  // A fresh fill of every open square that avoids clear repeats as it goes, with one short answer
  // per missing letter restricted to words containing it, spread over the grid.
  restartTask(letters) {
    const sol=this.best.solution,used=new Set(),masks=new Map();
    const order=letters.slice().sort((x,y)=>(this.hosts[x.charCodeAt(0)-65]||[]).length-(this.hosts[y.charCodeAt(0)-65]||[]).length);
    for(const letter of order){
      const c=letter.charCodeAt(0)-65;
      const options=(this.hosts[c]||[]).filter(a=>!used.has(a)&&this.ctx.slots[a].cells.length<=6&&!this.crossers[a].some(b=>used.has(b)));
      if(!options.length)continue;
      const a=this.pick(options);used.add(a);masks.set(a,this.letterMask(a,c));
    }
    if(!masks.size&&this.policy.duplication==='off')return this.improveTask();
    const area=new Set();for(let i=0;i<sol.length;i++)if(this.releasable(i))area.add(i);
    // Alternate restarts begin from the current fill's words, so the rest of the grid changes little.
    const warm=this.restarts++%2===0?sol:null;
    const task=this.makeTask(warm?'restart':'restartCold',Array.from(masks.keys()),0,{domainMasks:masks,...this.repeatHooks()},area,warm);
    // A fresh fill costs about as much as the first fill; the allowance grows with the grid.
    if(task)task.limit=(this.ctx.width*this.ctx.height>300?3000:1500)*(this.policy.intensity==='best'?2:1);
    return task;
  }
  improveTask() {
    const words=this.ctx.slots.map(s=>s.cells.map(i=>this.best.solution[i]).join(''));
    const candidates=[];
    this.ctx.slots.forEach((s,a)=>{if(this.changeable[a]&&s.cells.some(i=>this.ctx.cells[i]===' '))candidates.push([a,answerContribution(words[a],this.policy)]);});
    if(!candidates.length)return null;
    candidates.sort((x,y)=>x[1]-y[1]);
    // Mostly the weakest answers, sometimes any answer, so a stuck spot does not hold the search.
    const pool=this.random()<0.7?candidates.slice(0,Math.max(3,Math.ceil(candidates.length/5))):candidates;
    const host=this.pick(pool)[0];
    return this.makeTask('improve',[host],0,{},this.hostArea(host,this.attempts('i'+host)));
  }
  step(budgetMs=20) {
    if(this.completed)return;
    const start=Date.now();
    while(!this.completed&&Date.now()-start<budgetMs){
      if(this.feasibility){
        const next=this.feasibility.generator.next();
        if(next.done)this.finishFeasibility(next.value);
        if(Date.now()<this.deadline)continue;
      }
      if(Date.now()>=this.deadline){this.finish('budget');break;}
      if(this.policy.intensity==='quick'&&this.best.report.qualifies){this.finish('qualified');break;}
      // Once every fill has been ruled out, no further search can meet the requirements.
      if(this.proof&&!this.best.report.qualifies&&(this.proof.kind==='exhaustive'||this.policy.intensity==='quick')){this.finish('proven');break;}
      // Stop early only when improvements dry up after the requirements are met (or are proven
      // impossible); while they are unmet the search uses its whole allowance.
      if(this.stall>=this.limits.stall&&(this.best.report.qualifies||this.proof)){this.finish('converged');break;}
      if(!this.task){
        this.task=this.nextTask();
        if(!this.task){this.stall++;continue;}
      }
      const task=this.task,before=task.finder.candidateVisits,began=Date.now();
      task.finder.step(Math.max(1,Math.min(budgetMs-(Date.now()-start),task.limit-task.spent)));
      task.spent+=Date.now()-began;this.candidateVisits+=task.finder.candidateVisits-before;
      if(!task.finder.completed&&task.spent<task.limit)continue;
      this.task=null;
      const stat=this.stats[task.kind];
      if(stat){stat[0]++;stat[2]+=task.spent;if(this.improvements>task.improvements)stat[1]++;else if(!task.finder.completed)stat[5]++;else if(task.finder.nodes<=1)stat[3]++;else stat[4]++;}
      if(task.persistent){
        // The exhaustive search ended without a fill that meets the requirements: none exists.
        if(task.finder.completed&&!task.found&&!this.best.report.qualifies&&!this.proof){
          this.proof={kind:'exhaustive'};
          this.diagnostics.push({type:'requirements_impossible',message:'Every fill of the open squares was ruled out: none meets the active requirements with these fixed letters and this wordlist.'});
        }
      }else if(this.improvements===task.improvements)this.stall++;
    }
  }
}
