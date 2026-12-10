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
// The serial of the selected vocabulary profile. Every profile that is built gets a new one, so
// anything derived from a profile's word list (the Fill2 lexicon) is cached against this number,
// not against the settings alone: the same settings over another dictionary or other quality
// inputs are another list.
let profileSerial = 0;
// CrossStudio 1.1: vocabulary profiles are kept, a few at a time, so that each request runs under
// its own settings and a change of settings does not rebuild what an earlier request built.
// See "Vocabulary profiles" below. The limit is set from the measured cost of one kept profile
// on the shipped list (NOTES-contract.md): a whole one with its index and lexicon holds 18 MB
// (Familiar, 65,042 words) to 32 MB (Clean, 120,478 words), about 270 bytes a word, where the
// engine with one profile holds 79 MB; one that differs from a kept profile in a ban or a rating
// holds 1 to 5 MB. Three covers one more ban, one changed rating, a switch to another list and
// back, and two lists used in turn while bans change, and keeps the worst case (three whole
// lists) at two more whole profiles, about 64 MB.
const PROFILE_CACHE_LIMIT = 3;
const profileCache = new Map();
let activeProfile = null, sessionProfile = null, profilesMade = 0, universe = null;
const profileStats = {built:0,derived:0,hits:0,selected:0,evicted:0,lengthsBuilt:0,lengthsShared:0,lexiconsBuilt:0,lexiconsDerived:0};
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

// What building a vocabulary cost, counted since the engine started: word values computed, words
// examined for the Curated list and, of those, words that needed the form classifier; with the
// quality model's own counts (pieces looked up and search states of its segmentation). The
// profileStats operation reports it as `work`, and engine/tests/startup.test.mjs bounds what a cold
// start may spend, in these counts and not in milliseconds.
const startWork={qualityComputed:0,curatedExamined:0,curatedForms:0};
Object.defineProperty(profileStats,'work',{enumerable:true,get:()=>({...startWork,...(qualityModel&&qualityModel.work?qualityModel.work:{})})});

function qualityOf(word) {
  let q=qualityCache.get(word);
  if(q===undefined){
    const score=allWords.get(word);
    q=qualityModel(word,score!==undefined?score:corrections.get(word)||0);
    if(curatedRules && curatedRules.downrank.has(word))q=Math.max(0,q-15);
    qualityCache.set(word,q);startWork.qualityComputed++;
  }
  return q;
}

// Which vocabulary gate a request asks for: 'curated', true (Familiar) or false (the source list).
function profileGate(args) {
  return args&&args.profile==='curated'?'curated':!!(args&&args.familiarOnly===true);
}

// The Curated profile (CrossStudio 1.1): every Familiar word, the reviewed short words of
// data/curated-rules.txt, and longer answers with independent evidence that an ordinary solver
// knows them: a whole word of moderate frequency, a documented phrase, or a phrase made only of
// common words. The reviewed removals are left out. A form follows its word (formBase in
// policy.js, the repeat classifier's reading of plurals and verb forms): out when the word was
// removed (JUDDS with JUDD), in when the word is in (VEXES with VEX, EPEES with EPEE). Each rule
// reads the separately licensed frequency and phrase models at run time; no merged list is stored.
let editorialExceptions=new Set();
function curatedRemoved(word,depth=0) {
  if(curatedRules.remove.has(word))return true;
  const base=depth<4?formBase(word):null;
  return !!base&&curatedRemoved(base,depth+1);
}
// Whether the answer begins like a removed answer less its last letter. Every such beginning
// starts with one of a few letter groups of the shortest beginning's length, so one lookup
// settles most of the list.
function curatedStemmed(word) {
  const rules=curatedRules;
  if(!rules.stemLengths.length)return false;
  if(!rules.stemHeads)rules.stemHeads=new Set(Array.from(rules.stems,w=>w.slice(0,rules.stemLengths[0])));
  if(!rules.stemHeads.has(word.slice(0,rules.stemLengths[0])))return false;
  return rules.stemLengths.some(n=>word.length>n&&rules.stems.has(word.slice(0,n)));
}
function curatedAccepts(word,depth=0) {
  if(curatedRules.remove.has(word))return false;
  if(curatedRules.restore.has(word))return true;
  // Only an answer that begins like a removed answer can be a regular form of one, so only those
  // are asked for their word here; this keeps the classifier off most of the list.
  if(curatedStemmed(word)){
    const of=formBase(word);
    if(of&&curatedRemoved(of))return false;
  }
  if(curatedRules.reviewed){
    if(curatedRules.reviewed.has(word)||editorialExceptions.has(word))return true;
    const frequency=w=>qualityModel.tokenZipf(w)||0;
    // Unreviewed short names, initials and fragments need stronger evidence than a longer word.
    if(frequency(word)>=(word.length<=4?3.9:3.55))return true;
    if(word.length<5)return false;
    const parts=qualityModel.lemmaParts(word);
    if(parts && parts.every(p=>frequency(p)>=(p.length<=2?4:3.35)))return true;
    // An attested inflection of an ordinary base. A plausible suffix alone cannot admit a word.
    if(depth>=3 || frequency(word)<2.65)return false;
    const base=formBase(word);
    return !!base && curatedAccepts(base,depth+1);
  }
  if(curatedRules.approved.has(word)||familiarWords.has(word)||familiarCorrections.has(word))return true;
  // Three- and four-letter answers enter only through the reviewed list and Familiar.
  if(word.length<5)return false;
  const zipf=w=>qualityModel.tokenZipf(w)||0;
  // The frequency model lists a word only from Zipf 2.0 up, so "listed at all" is the floor.
  if(zipf(word)>=2)return true;
  const lemma=qualityModel.lemmaParts(word);
  if(lemma&&lemma.every(p=>zipf(p)>=(p.length<=2?3:2.8)))return true;
  // Two ways in remain, and either is enough: the answer's own evidence (six letters or more), or
  // being a form of an admitted word. Neither changes anything the other reads, so the order is
  // free, and the answer's own evidence is asked first because the form classifier costs more.
  if(word.length>=6){
    const a=qualityModel.analyze(word);
    if(lemma?a.zipf>=1.6:a.kind==='segmented'&&!!a.parts&&a.parts.length<=4&&a.parts.every(p=>zipf(p)>=(p.length<=2?4.5:3.5)))return true;
  }
  if(depth>=4)return false;
  startWork.curatedForms++;
  const base=formBase(word);
  return !!base&&curatedAccepts(base,depth+1);
}

// The Curated list, asked word by word. A word of the source list or the corrections is examined
// the first time it is asked for and the answer is kept, so building a profile examines only the
// words that pass its minimum score and bans, and a later profile finds the earlier answers.
// A whole build walks the source list in order and keeps its answers by place in that list
// (places: 0 not asked yet, 1 admitted, 2 not), which needs no lookup by name; has(word) serves
// everything else. The answers depend only on the loaded data; loadDictionary and loadQuality
// drop them (curatedWords=null) as they dropped the whole set that was built here before.
function curatedSet() {
  if(curatedWords)return curatedWords;
  if(!curatedRules)throw Error('The Curated vocabulary rules have not been loaded.');
  if(!familiarityLoaded||familiarWords.size===0)throw Error('The familiar vocabulary list has not been loaded.');
  if(!qualityInputs)throw Error('The Curated vocabulary needs the word-quality inputs, which have not been loaded.');
  if(!qualityModel)qualityModel=createQualityModel(qualityInputs.tokens,qualityInputs.lemmas);
  const known=new Map();
  curatedWords={places:new Uint8Array(allWords.size),has(word){
    let admitted=known.get(word);
    if(admitted===undefined){
      admitted=curatedAccepts(word)&&(allWords.has(word)||corrections.has(word));
      known.set(word,admitted);startWork.curatedExamined++;
    }
    return admitted;
  }};
  return curatedWords;
}

function parseCuratedRules(text) {
  const rules={remove:new Set(),restore:new Set(),exclude:new Set(),approved:new Set(),downrank:new Set(),reviewed:null};
  let section=null;
  for(const raw of String(text).split(/\r?\n/)){
    const line=raw.trim();
    if(!line||line.startsWith('#'))continue;
    if(line==='[reviewed]'){section='reviewed';rules.reviewed=new Set();continue;}
    if(['[exclude]','[remove]','[restore]','[approved]','[downrank]'].includes(line)){section=line.slice(1,-1);continue;}
    if(!section||!/^[A-Z]{3,21}$/.test(line))throw Error('Invalid Curated vocabulary rules.');
    rules[section].add(line);
  }
  if(!rules.restore.size)throw Error('The Curated vocabulary rules are empty.');
  // A regular form keeps all but the last letter of its word (LILI, LILIS; a final Y or E may
  // change), so curatedAccepts looks for forms of removed answers only behind these beginnings.
  rules.stems=new Set(Array.from(rules.remove,w=>w.slice(0,-1)));
  rules.stemLengths=Array.from(new Set(Array.from(rules.stems,w=>w.length))).sort((x,y)=>x-y);
  return rules;
}

// ---- Vocabulary profiles (CrossStudio 1.1) ----
// A profile is everything that follows from one set of vocabulary settings (minimum score, banned
// words, the Familiar or Curated gate, Advanced, ratings): the eligible words, their bands and
// order, the Crosshare index and, once a 1.1 fill has run on it, the Fill2 lexicon. A profile is
// never changed after it is built. The names eligible, ordering, bandOf, profileSerial and the
// WordDB index always belong to the selected profile, and every operation selects the profile of
// its own request first (dispatch), so a search keeps its words whatever is asked in between.

// Every word a profile could admit (the source list and the score corrections), by length,
// highest first: the order the Crosshare index keeps within a band. Built once per dictionary or
// quality load.
function wordUniverse() {
  if(universe)return universe;
  const byLength=new Map();
  const add=word=>{let list=byLength.get(word.length);if(!list)byLength.set(word.length,list=[]);list.push(word);};
  for(const word of allWords.keys())add(word);
  for(const word of corrections.keys())if(!allWords.has(word))add(word);
  for(const list of byLength.values())list.sort().reverse();
  universe=byLength;
  return universe;
}

// The Crosshare index for the words of one length: the list ordered by band, then by word
// descending, and one bit set per letter and position. This is the structure WordDB.rawBuild
// makes for that length (the contract tests compare the two); sorted holds the length's eligible
// words, highest first.
function indexLength(L,sorted,bandFor) {
  const bands=[[],[],[],[]];
  for(const word of sorted)bands[bandFor(word)].push(word);
  const words=[];
  for(let b=0;b<4;b++)for(const word of bands[b])words.push([word,b]);
  const maps=new Array(26*L);
  for(let k=0;k<maps.length;k++)maps[k]=[0];
  for(let i=0;i<words.length;i++){
    const word=words[i][0],chunk=(i/30)|0,bit=1<<(i%30);
    for(let p=0;p<L;p++){const m=maps[(word.charCodeAt(p)-65)*L+p];while(m.length<=chunk)m.push(0);m[chunk]|=bit;}
  }
  return {words,maps};
}

// Two profiles with the same list settings differ only in the words whose ban or rating differs.
const sameFamily = (a,b) => a.minScore===b.minScore&&a.gate===b.gate&&a.advanced===b.advanced;

// The word lengths at which two profiles of one family differ: the lengths of the words banned or
// rated in one and not in the other, as far as either profile admits them. Every other length has
// the same words with the same bands and values in both.
function changedLengths(a,b) {
  const lengths=new Set();
  const note=(x,y)=>{for(const word of x)if(!y.has(word)&&(a.eligible.has(word)||b.eligible.has(word)))lengths.add(word.length);};
  note(a.banned,b.banned);note(b.banned,a.banned);
  note(a.preferred,b.preferred);note(b.preferred,a.preferred);
  note(a.discouraged,b.discouraged);note(b.discouraged,a.discouraged);
  return lengths;
}

// The kept profile of the same family that differs from p in the fewest word lengths, among
// those the test accepts; null when there is none.
function nearestProfile(p,accept) {
  let near=null;
  for(const q of profileCache.values()){
    if(q===p||!sameFamily(p,q)||!accept(q))continue;
    const lengths=changedLengths(p,q);
    if(!near||lengths.size<near.lengths.size)near={profile:q,lengths};
  }
  return near;
}

// The eligible words of one length, highest first, from the list a whole build kept in the order
// it admitted them. That is the order of wordUniverse filtered by the profile: the words of one
// length are distinct, so their descending order is one sequence however it is reached. A source
// list in alphabetical order needs no sorting; the corrections come after it and are sorted in.
function highestFirst(list) {
  if(!list)return [];
  if(!list.ascending)list.words.sort();
  return list.words.reverse();
}

// A profile's index is made of one part per word length. Only the lengths at which the profile
// differs from a kept one are built; the rest are shared with it (nothing ever writes to a part).
function buildIndex(p) {
  const all=wordUniverse();
  const near=nearestProfile(p,q=>!!q.parts);
  // A whole build left its words by length (profileFor); they are used once, here.
  const lists=near?null:p.lists;
  p.lists=null;
  p.parts=near?new Map(near.profile.parts):new Map();
  for(const L of near?near.lengths:all.keys()){
    const sorted=lists?highestFirst(lists[L]):(all.get(L)||[]).filter(word=>p.eligible.has(word));
    if(sorted.length){p.parts.set(L,indexLength(L,sorted,p.bandOf));profileStats.lengthsBuilt++;}else p.parts.delete(L);
  }
  if(near)profileStats.lengthsShared+=Array.from(p.parts.keys()).filter(L=>!near.lengths.has(L)).length;
  const words={},bitmaps={};
  for(const L of Array.from(p.parts.keys()).sort((x,y)=>x-y)){
    const part=p.parts.get(L);
    words[L]=part.words;
    for(let c=0;c<26;c++)for(let i=0;i<L;i++)bitmaps[L+String.fromCharCode(65+c)+i]=part.maps[c*L+i];
  }
  p.index={words,bitmaps};
}

// fillrun.js keeps one Fill2 lexicon, for the profile whose serial is current. It stays with
// that profile here, so selecting the profile again does not build it again.
function keepLexicon() {
  if(!activeProfile||typeof fillLexicon==='undefined'||!fillLexicon||fillLexicon.serial!==activeProfile.serial||activeProfile.lexicon===fillLexicon)return;
  activeProfile.lexicon=fillLexicon;profileStats.lexiconsBuilt++;
}

// The lexicon of a profile that differs from a kept one in a few words: the tables of the lengths
// that differ are built by fillrun.js's own builder (so the word values are its values) and the
// tables of every other length are shared. Returns null when that cannot be done safely; the
// runner then builds the whole lexicon as before.
function deriveLexicon(p,from,lengths) {
  try{
    const lex=from&&from.lex;
    if(!lex||typeof lexiconForProfile!=='function'||!(lex.byLen instanceof Map)||Object.keys(lex).sort().join()!=='byLen,size')return null;
    const all=wordUniverse(),part=new Map();
    for(const L of lengths)for(const word of all.get(L)||[])if(p.eligible.has(word))part.set(word,p.eligible.get(word));
    const saved=[eligible,ordering,profileSerial,fillLexicon];
    let built;
    try{eligible=part;ordering=p.ordering;profileSerial=-1;fillLexicon=null;built=lexiconForProfile();}
    finally{[eligible,ordering,profileSerial,fillLexicon]=saved;}
    if(!built||!(built.byLen instanceof Map))return null;
    const out=Object.create(Object.getPrototypeOf(lex));
    out.byLen=new Map(lex.byLen);
    for(const L of lengths){const table=built.byLen.get(L);if(table)out.byLen.set(L,table);else out.byLen.delete(L);}
    out.size=0;for(const table of out.byLen.values())out.size+=table.n;
    return {serial:p.serial,lex:out};
  }catch(error){return null;}
}

// A 1.1 fill needs the Fill2 lexicon of its profile. When a kept profile that differs in a few
// words already has one, only the lengths of those words are built again.
function prepareLexicon() {
  const p=activeProfile;
  keepLexicon();
  if(!p||p.lexicon||typeof fillLexicon==='undefined')return;
  const near=nearestProfile(p,q=>!!q.lexicon);
  const made=near?deriveLexicon(p,near.profile.lexicon,near.lengths):null;
  if(made){p.lexicon=made;fillLexicon=made;profileStats.lexiconsDerived++;}
}

// The profile for these settings: the kept one, or a new one. A new profile starts from the kept
// profile of the same family with the fewest different bans, when there is one, so one more
// banned word or one changed rating does not examine the whole dictionary again.
function profileFor(minScore,banned,gate=false,advanced=false,ratings=null) {
  if(gate&&(!familiarityLoaded||familiarWords.size===0))throw Error('The familiar vocabulary list has not been loaded.');
  if(advanced&&!qualityInputs)throw Error('Advanced fill needs the word-quality inputs, which have not been loaded.');
  const ban=normalizeWords(curatedRules && curatedRules.exclude.size ? (banned||[]).concat(Array.from(curatedRules.exclude)) : banned);
  const bannedSet=new Set(ban);
  const preferred=normalizeWords(ratings&&ratings.preferred).filter(w=>!bannedSet.has(w));
  const up=new Set(preferred);
  const discouraged=normalizeWords(ratings&&ratings.discouraged).filter(w=>!bannedSet.has(w)&&!up.has(w));
  const down=new Set(discouraged);
  const personal=advanced||preferred.length>0||discouraged.length>0;
  const key=personal?JSON.stringify([minScore,ban,gate,advanced,preferred,discouraged]):JSON.stringify([minScore,ban,gate]);
  const kept=profileCache.get(key);
  if(kept){profileCache.delete(key);profileCache.set(key,kept);profileStats.hits++;return kept;}
  const curated=gate==='curated'?curatedSet():null;
  const admits=curated?word=>curated.has(word):gate?word=>familiarWords.has(word):null;
  const admitsCorrection=curated?word=>curated.has(word):gate?word=>familiarCorrections.has(word):null;
  const p={key,serial:++profilesMade,minScore,gate,advanced,usesQuality:advanced||gate==='curated',banned:bannedSet,preferred:up,discouraged:down,
    eligible:null,ordering:null,bandOf:null,lists:null,parts:null,index:null,lexicon:null};
  let near=null,nearBans=null;
  for(const q of profileCache.values()){
    if(!sameFamily(p,q))continue;
    const bans=[];
    for(const word of bannedSet)if(!q.banned.has(word))bans.push(word);
    for(const word of q.banned)if(!bannedSet.has(word))bans.push(word);
    if(!near||bans.length<nearBans.length){near=q;nearBans=bans;}
  }
  let map,lists=null;
  if(near){
    // The same list, except for the words whose ban differs: each is tested as the whole build tests it.
    map=near.eligible;
    if(nearBans.length){
      map=new Map(map);
      for(const word of nearBans){
        let score;
        if(allWords.has(word)){const s=allWords.get(word);if(s>=minScore&&(!admits||admits(word)))score=s;}
        if(score===undefined&&advanced&&corrections.has(word)){const s=corrections.get(word);if(s>=minScore&&(!admitsCorrection||admitsCorrection(word)))score=s;}
        if(score!==undefined&&!bannedSet.has(word))map.set(word,score);else map.delete(word);
      }
    }
    profileStats.derived++;
  }else{
    map=new Map();
    // The admitted words are also kept by length, in the order they are admitted, with a note of
    // whether that order is ascending: buildIndex makes the index from these lists without asking
    // the profile about every word of the dictionary again.
    lists=[];
    const admit=(word,score)=>{
      map.set(word,score);
      const list=lists[word.length]||(lists[word.length]={words:[],ascending:true});
      if(list.ascending&&list.words.length&&!(list.words[list.words.length-1]<word))list.ascending=false;
      list.words.push(word);
    };
    if(curated&&curated.places&&curated.places.length===allWords.size){
      // The same test as below, with the Curated answer read and kept by the word's place in the list.
      const places=curated.places;
      let place=0;
      for(const [word,score] of allWords){
        if(score>=minScore&&!bannedSet.has(word)){
          let answer=places[place];
          if(answer===0){answer=places[place]=curatedAccepts(word)?1:2;startWork.curatedExamined++;}
          if(answer===1)admit(word,score);
        }
        place++;
      }
    }else for(const [word,score] of allWords)if(score>=minScore&&!bannedSet.has(word)&&(!admits||admits(word)))admit(word,score);
    if(advanced)for(const [word,score] of corrections)if(!map.has(word)&&score>=minScore&&!bannedSet.has(word)&&(!admitsCorrection||admitsCorrection(word)))admit(word,score);
    profileStats.built++;
  }
  p.eligible=map;p.lists=lists;
  if(!personal){
    p.bandOf=word=>band(map.get(word));
  }else{
    if(advanced&&!qualityModel)qualityModel=createQualityModel(qualityInputs.tokens,qualityInputs.lemmas);
    const tier=word=>up.has(word)?1:down.has(word)?-1:0;
    const base=advanced?word=>qualityBand(qualityOf(word)):word=>band(map.get(word));
    p.bandOf=word=>{const t=tier(word);return t>0?3:t<0?0:base(word);};
    p.ordering={advanced,quality:advanced?qualityOf:null,tier:up.size||down.size?tier:null,preferred:up,discouraged:down};
  }
  profileCache.set(key,p);
  // Least recently used first. A profile that a request still works under is never dropped.
  for(const [k,old] of profileCache){
    if(profileCache.size<=PROFILE_CACHE_LIMIT)break;
    if(old===p||old===sessionProfile||old===activeProfile||current&&current.vocab===old)continue;
    profileCache.delete(k);profileStats.evicted++;
  }
  return p;
}

// Select a profile: from here on the engine's word list, bands and index are this profile's.
function useProfile(p) {
  if(!p||p===activeProfile)return;
  keepLexicon();
  if(!p.index)buildIndex(p);
  eligible=p.eligible;ordering=p.ordering;bandOf=p.bandOf;profileKey=p.key;profileSerial=p.serial;
  WordDB.setDb(p.index);
  activeProfile=p;
  if(typeof fillLexicon!=='undefined')fillLexicon=p.lexicon;
  profileStats.selected++;
}

// The profile of a request that starts work (loadDictionary, start, a planner's start). It is
// selected and becomes the session's profile: the one that operations which name no vocabulary
// setting of their own run under.
function ensureProfile(minScore,banned,familiarOnly=false,advanced=false,ratings=null) {
  useProfile(profileFor(minScore,banned,familiarOnly,advanced,ratings));
  sessionProfile=activeProfile;
}

// The profile of an operation that has no search of its own: the one its request names, or the
// session's when the request names no vocabulary setting. Settings left out of a request that
// names some take their defaults (score 50, no bans, the source list, Standard, no ratings).
function requestProfile(args) {
  const named=['minScore','banned','familiarOnly','profile','advanced','ratings'].some(k=>args[k]!==undefined);
  return named?profileFor(args.minScore===undefined?50:Number(args.minScore),args.banned||[],profileGate(args),args.advanced===true,args.ratings||null):sessionProfile;
}

// The profile each operation runs under. One that continues the current request (its steps, its
// snapshot, candidates and reports for its grid) uses that request's profile; the rest use the
// session's until their own code selects another (start and the planners through ensureProfile).
function opProfile(args) {
  switch(args.op){
    case 'step':case 'snapshot':case 'candidates':case 'alternatives':case 'validate':case 'policyReport':case 'cancel':
      return current&&current.vocab||sessionProfile;
    default:return sessionProfile;
  }
}

// For tests: build the profile again the plain way (every word examined, the Crosshare builder,
// one whole lexicon) and say whether the kept profile is the same.
function auditProfile(p) {
  const curated=p.gate==='curated'?curatedSet():null;
  const admits=curated?word=>curated.has(word):p.gate?word=>familiarWords.has(word):null;
  const admitsCorrection=curated?word=>curated.has(word):p.gate?word=>familiarCorrections.has(word):null;
  const plain=new Map();
  for(const [word,score] of allWords)if(score>=p.minScore&&!p.banned.has(word)&&(!admits||admits(word)))plain.set(word,score);
  if(p.advanced)for(const [word,score] of corrections)if(!plain.has(word)&&score>=p.minScore&&!p.banned.has(word)&&(!admitsCorrection||admitsCorrection(word)))plain.set(word,score);
  let sameWords=plain.size===p.eligible.size;
  if(sameWords)for(const [word,score] of plain)if(p.eligible.get(word)!==score){sameWords=false;break;}
  const tier=word=>p.preferred.has(word)?1:p.discouraged.has(word)?-1:0;
  const base=p.advanced?word=>qualityBand(qualityOf(word)):word=>band(plain.get(word));
  const plainIndex=WordDB.rawBuild(Array.from(plain.keys(),word=>{const t=tier(word);return [word,t>0?3:t<0?0:base(word)];}));
  if(!p.index)buildIndex(p);
  const sameIndex=JSON.stringify(plainIndex)===JSON.stringify(p.index);
  let sameLexicon=null;
  if(p===activeProfile)keepLexicon();
  if(p.lexicon&&typeof lexiconForProfile==='function'){
    const personal=p.advanced||p.preferred.size>0||p.discouraged.size>0;
    const saved=[eligible,ordering,profileSerial,fillLexicon];
    let whole;
    try{
      eligible=plain;profileSerial=-1;fillLexicon=null;
      ordering=personal?{advanced:p.advanced,quality:p.advanced?qualityOf:null,tier:p.preferred.size||p.discouraged.size?tier:null,preferred:p.preferred,discouraged:p.discouraged}:null;
      whole=lexiconForProfile();
    }finally{[eligible,ordering,profileSerial,fillLexicon]=saved;}
    const mine=p.lexicon.lex;
    sameLexicon=whole.size===mine.size&&whole.byLen.size===mine.byLen.size;
    if(sameLexicon)for(const [L,table] of whole.byLen){
      const other=mine.byLen.get(L);
      if(!other||other.n!==table.n||other.words.join()!==table.words.join()||Array.from(other.quality).join()!==Array.from(table.quality).join()){sameLexicon=false;break;}
    }
  }
  return {eligible:sameWords,index:sameIndex,lexicon:sameLexicon};
}

function loadDictionary(args) {
  runner=null;current=null;themePlanner=null;repairPlanner=null;profileKey=null;
  // Every kept profile was built from the dictionary that is being replaced.
  profileCache.clear();activeProfile=null;sessionProfile=null;universe=null;
  allWords=new Map();
  familiarityLoaded=typeof args.familiarText==='string'||typeof args.familiarTokens==='string';
  familiarityModelCounts=null;
  editorialExceptions=new Set(String(args.familiarExceptions||'').split(/\r?\n/).map(s=>s.trim()).filter(s=>/^[A-Z]{3,21}$/.test(s)));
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
    const accepts=createFamiliarityGate(args.familiarTokens,args.familiarExceptions||'',curatedRules && curatedRules.reviewed,curatedRules && curatedRules.approved);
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
  const familiar=typeof args.familiarTokens==='string'?createFamiliarityGate(args.familiarTokens,args.familiarExceptions||'',curatedRules && curatedRules.reviewed,curatedRules && curatedRules.approved):word=>familiarWords.has(word);
  familiarCorrections=new Set(Array.from(next.keys()).filter(word=>familiar(word)));
  if(typeof args.curatedRules==='string')curatedRules=parseCuratedRules(args.curatedRules);
  curatedWords=null;
  corrections=next;qualityInputs={tokens:args.qualityTokens,lemmas:args.phraseLemmas};
  qualityModel=createQualityModel(qualityInputs.tokens,qualityInputs.lemmas);qualityCache.clear();familyCache.clear();flagCache.clear();
  // A word list can depend on these inputs (Advanced values, corrections, Curated), so the next
  // request that asks for such a profile builds it again. A profile that reads none of them stays,
  // and a search in progress keeps the list it started with.
  for(const [key,profile] of profileCache)if(profile.usesQuality)profileCache.delete(key);
  universe=null;profileKey=null;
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
  // A 1.1 request (solver 2) may hold the same word in two or more locked answers: that is the
  // constructor's own repeat, judged by the repeat rule in the policy report and listed here.
  // The same word in an answer the search chose is a failure, as is every repeat in a 1.0 request.
  const lockedWords=request.solver===2?new Set():null,lockedDuplicates=new Set();
  for(const slot of slots) {
    const word=slot.cells.map(i=>solution[i]).join('');
    const manual=slot.cells.every(i=>(request.enteredCells||request.cells)[i]!==' ');
    if(used.has(word)){
      if(lockedWords&&manual&&lockedWords.has(word))lockedDuplicates.add(word);
      else failures.push('duplicate:'+word);
    }else if(lockedWords&&manual)lockedWords.add(word);
    used.add(word);
    if(!eligible.has(word)) {
      if(manual)manualExceptions++;else if(custom.has(word))requiredExceptions++;else failures.push('ineligible:'+word);
    } else {
      const s=eligible.get(word);minWordScore=Math.min(minWordScore,s);totalScore+=s;scored++;
    }
  }
  // Every required word must be a complete answer of the fill.
  // It counts only in an answer its limits allow; a locked copy elsewhere does not stand in for it.
  for(const r of requiredWords){
    if(!used.has(r.word))failures.push('required-missing:'+r.word);
    else if(Array.isArray(r.slots)&&!r.slots.some(a=>slots[a]&&slots[a].cells.map(i=>solution[i]).join('')===r.word))failures.push('required-misplaced:'+r.word);
  }
  const result={valid:failures.length===0,failures,minWordScore:scored?minWordScore:null,
    averageWordScore:scored?Math.round(totalScore/scored*10)/10:null,manualExceptions,entryCount:slots.length,
    ...(requiredWords.length?{requiredWords:requiredWords.length,requiredExceptions}:{}),
    ...(lockedDuplicates.size?{lockedDuplicates:Array.from(lockedDuplicates)}:{})};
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

// Stop the search of the current request, when a new request or a planner takes its place. A
// 1.1 request that was still searching is left as cancelled: if the new request is then refused,
// or a planner runs instead, the old one never reads as searching with no search behind it.
// (A 1.0 request is left as it was, as in 1.0.)
function stopSearch() {
  if(runner&&current&&current.solver===2&&!runner.completed&&current.state!=='cancelled')current.state='cancelled';
  runner=null;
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
  // Required words are read once, before anything changes: a malformed entry refuses the request.
  const requiredEntries=Number(args.solver)===2?requiredForStart(args.required,width,height):[];
  const previous=current;
  stopSearch();revision=Number(args.revision);
  if(!Number.isSafeInteger(revision)||revision<0)throw Error('A nonnegative integer revision is required.');
  const enteredCells=args.enteredCells ? normalizeCells(args.enteredCells,width,height) : null;
  if(enteredCells && enteredCells.some((token,i)=>token!==' ' && token!==cells[i]))throw Error('Entered cells conflict with retained letters.');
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
  // The profile this request runs under, whatever other requests select in between.
  current.vocab=activeProfile;
  if(enteredCells)current.enteredCells=enteredCells;
  if(args.inspectDraft===true){current.state='draft';return snapshot();}
  if(solver===2)prepareLexicon();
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
  const customRequired=requiredEntries.map(e=>e.word).filter(w=>!eligible.has(w));
  const customFits=s=>customRequired.some(w=>w.length===s.expandedLength&&Array.from(s.pattern).every((c,i)=>c===' '||c===w[i]));
  for(const s of slots) {
    if(!s.pattern.includes(' ')) {
      if(enteredCells && !s.cells.every(i=>enteredCells[i]!==' ') && !eligible.has(s.pattern) && !customRequired.includes(s.pattern)){
        current.state='impossible';
        current.diagnostics.push({type:'ineligible_retained',cells:s.cells,message:'A retained suggested answer is outside this vocabulary: '+s.pattern});
        return snapshot();
      }
      const same=fixed.get(s.pattern);
      if(!same)fixed.set(s.pattern,[s]);
      else{
        same.push(s);
        // A 1.0 request with the same locked answer twice has no fill. One diagnostic per repeated
        // answer, however often it appears, with every square listed once. A 1.1 request leaves a
        // locked repeat to the repeat rule (below).
        if(solver!==2){
          let d=current.diagnostics.find(x=>x.type==='duplicate_fixed'&&x.word===s.pattern);
          if(!d){d={type:'duplicate_fixed',message:'The same fixed answer appears more than once: '+s.pattern,word:s.pattern};current.diagnostics.push(d);}
          d.cells=Array.from(new Set(same.flatMap(a=>a.cells))).sort((x,y)=>x-y);
          d.answers=same.map(a=>({number:a.number,direction:a.direction,cells:a.cells.slice()}));
        }
      }
    }else if(WordDB.numMatches(s.expandedLength,WordDB.matchingBitmap(s.pattern))===0&&!customFits(s)) {
      current.diagnostics.push({type:'no_candidates',message:s.number+(s.direction===0?' Across':' Down')+' has no matching words in the selected dictionary.',number:s.number,direction:s.direction,pattern:s.pattern,cells:s.cells});
    }
  }
  // 1.1: the same word in two or more locked answers. With the repeat rule required and no
  // allowance that covers it, no fill can qualify, so the request ends here and names the
  // answers. With an allowance, or with the rule off or preferred, the search runs: validation
  // accepts the locked repeat and the policy report shows it.
  if(solver===2&&policy.duplication==='require'&&Array.from(fixed.values()).some(same=>same.length>1)){
    const locked=slots.filter(s=>!s.pattern.includes(' '));
    const twice=repeatFamilies(locked.map(s=>s.pattern),policy.allowed).filter(f=>f.kind==='strict'&&new Set(f.members.map(m=>locked[m].pattern)).size<f.members.length);
    if(twice.length){
      current.diagnostics.push(lockedRepeatDiagnostic(twice.map(f=>({key:f.key,answers:f.members.map(m=>({number:locked[m].number,direction:locked[m].direction,word:locked[m].pattern,cells:locked[m].cells}))}))));
      current.proof={type:'locked_repeat'};current.policyReason='locked_repeat';
    }
  }
  if(current.diagnostics.length){current.state='impossible';return snapshot();}
  if(current.solver===2)return startFill2(args,requiredEntries);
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

// CrossStudio 1.1 fill: one runner builds the fill, repairs missing letters and polishes it.
// cells holds only what is locked; hints (optional, same shape) holds the letters now shown,
// which the search may keep or replace. required lists words that must appear as whole answers.
function startFill2(args,entries) {
  const required=[];
  // Each required word (read by normalizeRequired) with the answers its limits allow. A word with
  // no home, or locked where its limits exclude it, has no valid fill: say so instead of searching.
  for(const entry of entries||[]){
    const found=requiredHomes(entry,current,{entries});
    const problem=requiredHomeDiagnostic(entry,found,current);
    if(problem){current.diagnostics.push(problem);continue;}
    required.push({word:entry.word,slots:found.homes,custom:!eligible.has(entry.word)});
  }
  if(current.diagnostics.length){current.state='impossible';current.proof={type:current.diagnostics[0].type};return snapshot();}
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
    const validation=validateWitness(solution,current,current.slots);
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
      // One shape whatever the proof: type and message, the top-level fields the app reads for the
      // case at hand (required and word, area and cells, or number, direction and cells), and a
      // flat detail {type, slot?, word?} that says what the search found. detail is never nested.
      const proof=runner.proof,why=proof.detail||{};
      const detail={type:proof.type,...(Number.isInteger(why.slot)?{slot:why.slot}:{}),...(typeof why.word==='string'?{word:why.word}:{})};
      // Name the answer where the contradiction surfaced, when the proof found one, so the app can show it.
      const at=Number.isInteger(why.slot)?current.slots[why.slot]:null;
      if(proof.type==='required')current.diagnostics.push({type:'exhaustive_contradiction',required:true,
        message:'No fill of this grid holds every required word with the selected word list. Remove a required word, change the grid, or use a broader word list.',detail});
      else if(proof.type==='required_unplaceable'&&detail.word)current.diagnostics.push({type:'exhaustive_contradiction',required:true,word:detail.word,
        message:detail.word+' fits none of the answers it could go in, given the locked letters and the words that can cross it. Change those letters, use a broader word list, or remove the required word.',detail});
      else if(proof.type==='area')current.diagnostics.push({type:'exhaustive_contradiction',area:true,cells:proof.cells,
        message:'No words from the selected word list fit this area. Change the blocks or locked letters there, or use a broader word list.',detail});
      else current.diagnostics.push(at
        ?{type:'exhaustive_contradiction',message:'No word from the selected word list fits '+at.number+(at.direction===0?' Across':' Down')+'. Change the blocks or locked letters around it, or use a broader word list.',number:at.number,direction:at.direction,cells:at.cells,detail}
        :{type:'exhaustive_contradiction',message:'No full completion exists with the current locked letters, required words and vocabulary settings. Every remaining word assignment has been ruled out.',detail});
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
    eligibleEntries:(current.vocab?current.vocab.eligible:eligible).size,minScore:current.minScore,familiarOnly:current.familiarOnly===true,...(current.familiarOnly==='curated'?{profile:'curated'}:{}),
    ...(current.advanced?{advanced:true}:{}),
    diagnostics:current.diagnostics,validation:current.validation,...(current.policy?policySnapshot():{}),...extra};
}

// The locked_repeat diagnostic, in one shape wherever it is reported (diagnostics when the request
// cannot start, policyDiagnostics when a fill is shown): every family of locked answers that
// repeat a word, each answer with its squares, and all of those squares once in cells.
function lockedRepeatDiagnostic(families) {
  const list=families.map(f=>({key:f.key,answers:f.answers.map(a=>({number:a.number,direction:a.direction,word:a.word,cells:a.cells.slice()}))}));
  const named=list.map(f=>f.answers.map(a=>a.number+(a.direction===0?' Across ':' Down ')+a.word).join(', ')).join('; ');
  return {type:'locked_repeat',message:'Locked answers repeat a word ('+named+'), so no fill can meet the repeat rule. Unlock one of them or allow the repeat.',
    cells:Array.from(new Set(list.flatMap(f=>f.answers.flatMap(a=>a.cells)))).sort((x,y)=>x-y),families:list};
}

function policySnapshot() {
  const searching=!!runner&&!runner.completed&&current.state!=='cancelled';
  let policyDiagnostics=current.policyDiagnostics;
  if(current.solution&&lockedRepeatBlocks(current.report)&&!policyDiagnostics.some(d=>d.type==='locked_repeat')){
    policyDiagnostics=policyDiagnostics.concat([lockedRepeatDiagnostic(current.report.duplication.lockedRepeats)]);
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
  useProfile(requestProfile(args));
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
  if(!current)throw Error('No current grid.');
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
  const matched=WordDB.matchingWords(slot.expandedLength,WordDB.matchingBitmap(slot.pattern));
  const witness=current.solution?slot.cells.map(i=>current.solution[i]).join(''):null;
  const limit=Math.max(1,Math.min(200,Number(args.limit)||40));
  // The order is the 1.0 order: the word of the current fill first, then Preferred before
  // unrated before Discouraged, then Advanced quality (when it is on), then source score, then
  // the word. Only the words that are returned are ranked in full and given their fields; an open
  // answer can match fifteen thousand words, and building all of them made this the one
  // per-edit operation over 30 ms.
  const quality=ordering&&ordering.quality,rated=ordering&&(ordering.preferred.size||ordering.discouraged.size);
  const before=(a,b)=>a.verified!==b.verified?a.verified:a.tier!==b.tier?a.tier>b.tier:a.quality!==b.quality?a.quality>b.quality:a.score!==b.score?a.score>b.score:a.word<b.word;
  const top=[];let total=0;
  for(const [word] of matched){
    if(used.has(word))continue;
    total++;
    const item={word,score:eligible.get(word),verified:word===witness,tier:rated?(ordering.preferred.has(word)?1:ordering.discouraged.has(word)?-1:0):0,quality:quality?quality(word):0};
    if(top.length===limit&&!before(item,top[limit-1]))continue;
    let low=0,high=top.length;
    while(low<high){const mid=(low+high)>>1;if(before(top[mid],item))low=mid+1;else high=mid;}
    top.splice(low,0,item);
    if(top.length>limit)top.pop();
  }
  const words=top.map(item=>{
    const w={word:item.word,score:item.score,verified:item.verified,cellTokens:slot.cells.map((_,p)=>item.word.slice(slot.offsets[p],slot.offsets[p]+slot.widths[p]))};
    if(item.tier>0)w.rating='preferred';else if(item.tier<0)w.rating='discouraged';
    if(quality)w.quality=item.quality;
    return w;
  });
  return {ok:true,revision:current.revision,number:slot.number,direction:slot.direction,
    pattern:slot.pattern,cells:slot.cells,total,candidates:words};
}

function dispatch(args) {
  // Every operation runs under the vocabulary profile of its own request (see opProfile).
  if(args.op!=='loadDictionary')useProfile(opProfile(args));
  // A required-word search ends when another search or grid begins.
  if(requiredPlanner&&REQUIRED_ENDED_BY.has(args.op))requiredPlanner=null;
  switch(args.op) {
    case 'requiredCheck':return requiredCheck(args);
    case 'requiredStart':
      stopSearch();themePlanner=null;repairPlanner=null;improvePlanner=null;requiredPlanner=null;revision=Number(args.revision);
      requiredPlanner=new RequiredPlanner(args);return requiredPlanner.snapshot();
    case 'requiredStep':if(!requiredPlanner)throw Error('No required-word search is active.');return requiredPlanner.step(args);
    case 'requiredSnapshot':if(!requiredPlanner)throw Error('No required-word search is active.');return requiredPlanner.snapshot();
    case 'requiredCancel':
      if(!requiredPlanner)throw Error('No required-word search is active.');
      if(args.revision!==undefined&&Number(args.revision)!==requiredPlanner.revision)return requiredPlanner.snapshot({stale:true});
      return requiredPlanner.cancel();
    case 'loadDictionary':return loadDictionary(args);
    case 'themeStart':
      stopSearch();themePlanner=null;repairPlanner=null;improvePlanner=null;revision=Number(args.revision);
      themePlanner=new ThemePlanner(args);return themePlanner.snapshot();
    case 'themeStep':if(!themePlanner)throw Error('No theme search is active.');return themePlanner.step(args);
    case 'themeSnapshot':if(!themePlanner)throw Error('No theme search is active.');return themePlanner.snapshot();
    case 'themeCancel':
      if(!themePlanner)throw Error('No theme search is active.');
      if(args.revision!==undefined&&Number(args.revision)!==themePlanner.revision)return themePlanner.snapshot({stale:true});
      return themePlanner.cancel();
    case 'repairStart':
      stopSearch();themePlanner=null;repairPlanner=null;improvePlanner=null;revision=Number(args.revision);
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
    case 'snapshot':return current&&args.revision!==undefined&&Number(args.revision)!==current.revision?snapshot({stale:true}):snapshot();
    case 'candidates':return candidates(args);
    case 'alternatives':return alternatives(args);
    case 'eligibility':{
      // Which of these answers the given vocabulary settings admit (for required words and tests).
      // The question is answered from the profile of these settings without selecting it, so it
      // changes nothing for the current request, the session or a search in progress.
      const asked=profileFor(args.minScore===undefined?50:Number(args.minScore),args.banned||[],profileGate(args),args.advanced===true,args.ratings||null);
      const words=(args.words||[]).map(w=>String(w).toUpperCase().replace(/[^A-Z]/g,''));
      return {ok:true,eligibleEntries:asked.eligible.size,words:words.map(word=>({word,eligible:asked.eligible.has(word)}))};
    }
    case 'wordQuality':{
      // The quality model's value and flags for each answer (for the Quality screen and benchmarks).
      if(!qualityModel)throw Error('Word quality needs the word-quality inputs, which have not been loaded.');
      // Flags are an Advanced judgment: they follow the profile the request names, else the session's.
      useProfile(requestProfile(args));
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
      stopSearch();themePlanner=null;repairPlanner=null;improvePlanner=null;revision=Number(args.revision);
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
      if(requiredPlanner&&(args.revision===undefined||Number(args.revision)===requiredPlanner.revision))return requiredPlanner.cancel();
      if(current&&(args.revision===undefined||Number(args.revision)===current.revision)){
        // A 1.1 request that has already ended keeps its outcome: a late cancel must not relabel a
        // finished fill or a proof as a cancellation. (A 1.0 request is marked cancelled as before.)
        const ended=current.solver===2&&['complete','impossible','no_completion_found','invalid_grid'].includes(current.state);
        if(!ended){runner=null;current.state='cancelled';}
        return snapshot();
      }
      // Nothing matched the revision that was named: nothing is cancelled, and the answer says so.
      return snapshot(current&&args.revision!==undefined?{stale:true}:undefined);
    case 'loadQuality':return loadQuality(args);
    case 'validate':
      if(!current)throw Error('No current grid.');
      return {ok:true,revision:current.revision,...validateWitness(args.solution,current,current.slots)};
    case 'dictionaryInfo':{
      const asked=requestProfile(args);
      return {ok:true,entries:allWords.size,eligibleEntries:(asked?asked.eligible:eligible).size,familiarEntries:familiarWords.size,
        ...(qualityInputs?{qualityAvailable:true,corrections:corrections.size}:{})};
    }
    case 'profileStats':{
      // For tests and measurements (1.1): what the profile cache did and what it holds. audit:true
      // also rebuilds one profile (the one the request names, else the session's) the plain way
      // and reports whether the kept one is identical.
      keepLexicon();
      const asked=args.audit===true?requestProfile(args):null;
      return {ok:true,limit:PROFILE_CACHE_LIMIT,...profileStats,
        profiles:Array.from(profileCache.values(),p=>({serial:p.serial,eligibleEntries:p.eligible.size,indexed:!!p.index,lexicon:!!p.lexicon,
          active:p===activeProfile,session:p===sessionProfile,current:!!current&&current.vocab===p})),
        ...(asked?{audit:auditProfile(asked)}:{})};
    }
    default:throw Error('Unknown engine operation.');
  }
}

globalThis.CrosswordEngine = {
  command(json) {
    try{return JSON.stringify(dispatch(JSON.parse(json)));}
    catch(error){return JSON.stringify({ok:false,state:'error',revision,error:String(error&&error.message||error)});}
  }
};
