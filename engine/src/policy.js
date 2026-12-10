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

// ---- The repeat classifier (CrossStudio 1.1) -------------------------------------------------
// Two answers repeat when they are the same word, forms of one word, or share a meaningful word.
// Everything is decided from evidence the engine already holds (the word list, the frequency
// model and the WordNet phrase list) and expressed as keys of single answers, because the solver
// prunes on shared strict keys: "two answers share a strict key" and "repeatFamilies reports a
// strict family holding both" must stay the same statement.
//
// What the evidence cannot settle is in data/repeat-rules.txt, a reviewed list embedded in the
// bundle by engine/build.mjs. Every entry there carries its reason. Sections:
//   [not-forms]  FORM BASE...   never forms of the shorter word (MARS and MAR)
//   [distinct]   FORM BASE...   related but lexicalized, worth a look only (NEWS and NEW)
//   [forms]      FORM BASE      the base of a form the rules would get wrong
//   [irregular-plurals] BASE FORM...   irregular plurals (MAN MEN); FORM? is only a possible form
//   [irregular-verbs]   BASE FORM...   irregular pasts (EAT ATE EATEN); a base alone is a verb with
//                               no past of its own spelling (PUT); such a base has no regular ED form
//   [single]     WORD...        single words that would otherwise be read as two words
function parseRepeatRules(text) {
  const rules={notForms:new Map(),distinct:new Map(),forms:new Map(),irregular:new Map(),irregularVerbs:new Set(),single:new Set()};
  const sections=['not-forms','distinct','forms','irregular-plurals','irregular-verbs','single'];
  let section=null;
  for(const raw of String(text||'').split(/\r?\n/)){
    const line=raw.replace(/#.*$/,'').trim();
    if(!line)continue;
    if(line.startsWith('[')){
      section=line.slice(1,-1);
      if(!line.endsWith(']')||!sections.includes(section))throw Error('Invalid repeat rules section: '+line);
      continue;
    }
    const words=line.split(/\s+/);
    if(!section||!words.every(w=>/^[A-Z]{2,21}\??$/.test(w)))throw Error('Invalid repeat rules line: '+line);
    const irregular=section.startsWith('irregular');
    const doubt=words.some((w,i)=>w.endsWith('?')&&(!irregular||i===0));
    if(doubt||(section!=='single'&&section!=='irregular-verbs'&&words.length<2)||(section==='forms'&&words.length!==2))throw Error('Invalid repeat rules line: '+line);
    if(section==='single')for(const w of words)rules.single.add(w);
    else if(section==='forms')rules.forms.set(words[0],words[1]);
    else if(irregular){
      if(section==='irregular-verbs')rules.irregularVerbs.add(words[0]);
      for(const f of words.slice(1)){const sure=!f.endsWith('?');rules.irregular.set(sure?f:f.slice(0,-1),{base:words[0],sure});}
    }else{
      const map=section==='not-forms'?rules.notForms:rules.distinct;
      let bases=map.get(words[0]);
      if(!bases){bases=new Set();map.set(words[0],bases);}
      for(const b of words.slice(1))bases.add(b);
    }
  }
  return rules;
}
const repeatRules=parseRepeatRules(typeof REPEAT_RULES_TEXT==='string'?REPEAT_RULES_TEXT:'');

// The classifier caches belong to one word list, one set of corrections and one quality model.
// loadDictionary and loadQuality replace those objects, so a change of any of them clears every
// cache here before the next answer is classified, whichever loader ran and in whatever order.
const partsCache=new Map(),stepCache=new Map(),lemmaCache=new Map();
let repeatSource=[null,null,null];
function repeatCachesCurrent() {
  if(repeatSource[0]===allWords&&repeatSource[1]===corrections&&repeatSource[2]===qualityModel)return;
  repeatSource=[allWords,corrections,qualityModel];
  familyCache.clear();partsCache.clear();stepCache.clear();lemmaCache.clear();
}

const tokenZipfOf=w=>qualityModel?qualityModel.tokenZipf(w):undefined;
// A word the engine has evidence for: a listed answer, a correction or a frequency token.
const knownWord=w=>allWords.has(w)||corrections.has(w)||tokenZipfOf(w)!==undefined;
// How common a word is, as evidence: its Zipf value, 1.5 for a listed answer the frequency model
// omits (the model stops at Zipf 2.0), 0 for a word nothing knows.
const evidenceZipf=w=>{const z=tokenZipfOf(w);return z!==undefined?z:allWords.has(w)||corrections.has(w)?1.5:0;};

// Whether a base ends consonant, vowel, consonant, so that it doubles its last letter before ED
// and ING: 1 for one syllable (STOP, always doubles), 2 for a longer word (REFER and TRAVEL, may
// double), 0 otherwise. QU counts as a consonant (QUIT); a final W, X or Y never doubles.
function finalCvc(base) {
  const t=base.replace(/QU/g,'QQ');
  if(!/[^AEIOU][AEIOUY][^AEIOUWXY]$/.test(t))return 0;
  return /^[^AEIOU]*[AEIOUY][^AEIOUWXY]$/.test(t)?1:2;
}

// The regular plural or third person, past and present participle spellings of a base. A form
// belongs to a base only if it is one of these, so RATED is a form of RATE and never of RAT.
// A final C takes K (PANICKED) unless the word with K exists (DOCKED is DOCK, not DOC); only after
// a consonant may the C stand alone (ARCED, SYNCING). A hard CH takes a plain S (STOMACHS, EPOCHS,
// TECHS), and so do names and compounds in Y (TONYS, CAMRYS, STANDBYS).
function regularForms(base) {
  const n=base.length,last=base[n-1],prev=base[n-2]||'A',cvc=finalCvc(base);
  const consonantY=last==='Y'&&!'AEIOU'.includes(prev);
  const s=[],ed=[],ing=[];
  if(/(S|X|Z|CH|SH)$/.test(base)){s.push(base+'ES');if(cvc&&(last==='S'||last==='Z'))s.push(base+last+'ES');if(base.endsWith('CH'))s.push(base+'S');}
  else if(consonantY){s.push(base.slice(0,-1)+'IES');s.push(base+'S');}
  else{s.push(base+'S');if(last==='O')s.push(base+'ES');}
  if(last==='E')ed.push(base+'D');
  else if(consonantY)ed.push(base.slice(0,-1)+'IED');
  else if(last==='C'){if(!knownWord(base+'K'))ed.push(base+'KED');if(!'AEIOU'.includes(prev))ed.push(base+'ED');}
  else{if(cvc!==1)ed.push(base+'ED');if(cvc)ed.push(base+last+'ED');}
  if(base.endsWith('IE'))ing.push(base.slice(0,-2)+'YING');
  else if(last==='E'){if(!/[EO]E$/.test(base))ing.push(base.slice(0,-1)+'ING');ing.push(base+'ING');}
  else if(last==='C'){if(!knownWord(base+'K'))ing.push(base+'KING');if(!'AEIOU'.includes(prev))ing.push(base+'ING');}
  else{if(cvc!==1)ing.push(base+'ING');if(cvc)ing.push(base+last+'ING');}
  return {s,ed,ing};
}

// How strongly the evidence says that word is the given kind of form of base: 0 not a form,
// 1 a form, 2 a form with the stronger evidence (a reading with 2 beats a reading with 1).
//   s    a plural or third person. The base must not be one itself (ERASES is not ERAS + ES). A
//        base ending in A, I, O or U seldom takes a plain S, and most such look-alikes are other
//        words (VEGAS, CHAOS, PLUS), so the form must not be more common than the base.
//   ed   2 when the base's ING form exists. 1 when only its S form exists, or the base has six
//        letters or more (OVERPRICED; a long word plus an ending is seldom an accident), and the
//        word has no S form of its own (so not a noun like HUNDRED). Never when the word has verb
//        forms of its own (SEED has SEEDED and SEEDING, so it is not SEE + D); a four-letter word
//        needs the ING form (ABED is not ABE + D).
//   ing  2 when the base's ED form exists or the base is an irregular verb (PUT, WIN). 1 as for
//        ed, when the word has no S form of its own (INNING has INNINGS, and MORNING and PUDDING
//        have theirs: nouns, not forms of INN, MORN and PUD).
// Evidence of strength 1 cannot tell a verb from a noun. Most nouns in ER and OR are not verbs,
// and a long base has no S form to vouch for it, so in those two cases an unlisted answer that is
// a documented phrase or reads more cheaply as a run of words is left to that reading (CODE RED,
// not CODER + ED; SMOKE RING, not SMOKER + ING; KEEN EYED, not the name KEENEY + ED).
function formEvidence(word,base,kind) {
  const own=reduceStep(base);
  if(kind==='s'){
    if(own.base&&own.kind==='s')return 0;
    return 'AIOU'.includes(base[base.length-1])&&evidenceZipf(word)>evidenceZipf(base)+0.15?0:1;
  }
  if(own.base)return 0;
  // A three-letter base much rarer than the form is an accident of spelling (CALLING is not CAL).
  if(base.length===3&&evidenceZipf(base)<evidenceZipf(word)-1)return 0;
  const forms=regularForms(base),mine=regularForms(word);
  const any=list=>list.some(x=>x!==word&&knownWord(x));
  const irregular=repeatRules.irregularVerbs.has(base);
  // Forms that belong to the word with a final E are not the word's own: STAMPEDED and STAMPEDING
  // are forms of STAMPEDE, so STAMPED is still STAMP + ED.
  const withE=knownWord(word+'E')?regularForms(word+'E'):null;
  const ownForm=list=>list.some(x=>x!==word&&knownWord(x)&&!(withE&&(withE.ed.includes(x)||withE.ing.includes(x))));
  if(kind==='ed'&&(ownForm(mine.ed)||ownForm(mine.ing)))return 0;
  if(kind==='ed'?any(forms.ing):irregular||any(forms.ed))return 2;
  // An S form of the word itself marks a noun. The frequency model drops apostrophes, so a token
  // far rarer than the word is only its possessive (DECEASEDS) and does not count.
  const viaS=any(forms.s),noun=mine.s.some(x=>allWords.has(x)||corrections.has(x)||(tokenZipfOf(x)||0)>=evidenceZipf(word)-1);
  if(word.length<(kind==='ed'?5:6)||(!viaS&&base.length<6)||noun)return 0;
  if((!viaS||/[EO]R$/.test(base))&&tokenZipfOf(word)===undefined&&qualityModel){
    if(qualityModel.isLemma(word)&&qualityModel.analyze(word).kind==='phrase')return 0;
    const split=segmentAnswer(word);
    if(split&&split.cost<9-evidenceZipf(base)+SPLIT_STEP+FORM_STEP){
      // Unless the base is that same run with its last word unformed (MIS DATED and MISDATE, AURA
      // FARMING and AURA FARM): then the run and the form are one reading, and the form stands.
      const run=segmentAnswer(base),k=split.parts.length-1;
      if(!(run&&run.parts.length===k+1&&run.parts.every((p,i)=>i<k?p===split.parts[i]:lemmaInfo(p).lemma===lemmaInfo(split.parts[k]).lemma)))return 0;
    }
  }
  return 1;
}

// One step from a form to its base: {base, kind, advisory}. base is null when the word is not a
// clear form of anything; advisory lists bases it is only possibly a form of.
const NO_STEP={base:null,kind:null,advisory:[]};
function reduceStep(word) {
  let hit=stepCache.get(word);
  if(hit)return hit;
  hit=reduceStepRaw(word);
  if(stepCache.size>=250000)stepCache.clear();
  stepCache.set(word,hit);
  return hit;
}
function reduceStepRaw(word) {
  if(FUNCTION_WORDS.has(word))return NO_STEP;
  const forced=repeatRules.forms.get(word);
  if(forced)return {base:forced,kind:'x',advisory:[]};
  const advisory=[];
  const irregular=repeatRules.irregular.get(word);
  if(irregular&&knownWord(irregular.base)){
    if(irregular.sure)return {base:irregular.base,kind:'x',advisory};
    advisory.push(irregular.base);
  }
  const n=word.length,strict=[];
  const not=repeatRules.notForms.get(word),distinct=repeatRules.distinct.get(word);
  const consider=(base,kind)=>{
    // A base in E needs another vowel (SLING is not SLE + ING, though SLED exists). A base with no
    // vowel at all is an abbreviation or a sound, and takes endings like any word (VCRS, RSVPED, TSKS).
    if(base.length<3||(base.endsWith('E')&&!/[AEIOUY]/.test(base.slice(0,-1)))||FUNCTION_WORDS.has(base)||(not&&not.has(base))||!knownWord(base))return;
    if(advisory.includes(base)||strict.some(c=>c.base===base)||!regularForms(base)[kind].includes(word))return;
    const level=formEvidence(word,base,kind);
    if(!level)return;
    if(distinct&&distinct.has(base))advisory.push(base);else strict.push({base,kind,level});
  };
  if(n>=4&&word.endsWith('S')&&!word.endsWith('SS')){
    consider(word.slice(0,-1),'s');
    if(word.endsWith('ES')){consider(word.slice(0,-2),'s');if(/(SS|ZZ)ES$/.test(word))consider(word.slice(0,-3),'s');}
    if(word.endsWith('IES'))consider(word.slice(0,-3)+'Y','s');
  }else if(n>=4&&word.endsWith('ED')){
    consider(word.slice(0,-1),'ed');consider(word.slice(0,-2),'ed');consider(word.slice(0,-3),'ed');
    if(word.endsWith('IED'))consider(word.slice(0,-3)+'Y','ed');
  }else if(n>=5&&word.endsWith('ING')){
    consider(word.slice(0,-3),'ing');consider(word.slice(0,-3)+'E','ing');consider(word.slice(0,-4),'ing');
    if(word.endsWith('YING'))consider(word.slice(0,-4)+'IE','ing');
  }
  if(!strict.length)return advisory.length?{base:null,kind:null,advisory}:NO_STEP;
  // Two plural readings that differ by a final E: DOSES is DOSE + S, not DOS + ES. The reading
  // without the E survives only where that word is far more common (LENSES; LENSE is rare) or
  // ends in a letter that always takes ES (PASSES and TOUCHES, decided by frequency below).
  // In the same way a form with a doubled S or Z belongs to the word that already ends in the
  // double letter (CUSSED is CUSS + ED, not CUS + S + ED; LASSES is LASS + ES, not LAS) unless
  // the shorter word is far more common (BUSSED; BUS against BUSS).
  const strongest=Math.max(...strict.map(c=>c.level));
  let pool=strict.filter(c=>c.level===strongest);
  if(pool.length>1)pool=pool.filter(c=>{
    const b=c.base,rivals=[];
    if(c.kind==='s'&&!/(SS|X|Z|CH|SH)$/.test(b))rivals.push(b+'E');
    if(/[^SZ][SZ]$/.test(b))rivals.push(b+b[b.length-1]);
    return rivals.every(r=>!pool.some(o=>o.base===r)||evidenceZipf(b)>=evidenceZipf(r)+1.5);
  });
  // The most plausible base is the most common one. For a verb form a base is no more plausible
  // than its own S form makes it (that form's Zipf value plus a half), which tells a verb from a
  // name: the frequency model drops apostrophes, so a name has only its possessive there, about
  // one and a half below the name, while a verb or noun has an S form close to its own
  // frequency. MATTED belongs to MAT (MATS is common) and not to MATT, CALLED to CALL and not to
  // the Spanish CALLE, CHANGED to CHANGE and not to the name CHANG. An exact tie goes to the regular reading: the E reading of a plural
  // (ADZES is ADZE + S), the shorter base of a verb form (KIDDING is KID, doubled).
  const top=list=>{let m=0;for(const x of list)if(x!==word)m=Math.max(m,evidenceZipf(x));return m;};
  const plausible=c=>c.kind==='s'?evidenceZipf(c.base):Math.min(evidenceZipf(c.base),0.5+top(regularForms(c.base).s));
  let best=null,bestValue=-1;
  for(const c of pool){
    const v=plausible(c);
    if(v>bestValue+1e-9||(v>bestValue-1e-9&&(c.kind==='s'?c.base.length>best.base.length:c.base.length<best.base.length))){best=c;bestValue=v;}
  }
  return {base:best.base,kind:best.kind,advisory};
}

// The canonical word of an answer, following chains of forms to the end (MEETINGS, MEETING,
// MEET), with the words it is only possibly a form of.
function lemmaInfo(word) {
  let hit=lemmaCache.get(word);
  if(hit)return hit;
  let w=word;const possible=[];
  for(let i=0;i<6;i++){
    const step=reduceStep(w);
    for(const a of step.advisory)possible.push(a);
    if(!step.base||step.base===w)break;
    w=step.base;
  }
  const advisory=new Set();
  for(const a of possible){const l=a===word?a:lemmaInfo(a).lemma;if(l!==w)advisory.add(l);}
  hit={lemma:w,advisory};
  if(lemmaCache.size>=250000)lemmaCache.clear();
  lemmaCache.set(word,hit);
  return hit;
}
// The word an answer is a form of, or the answer itself (JETS: JET; JET: JET).
function lemmaOf(word) {
  repeatCachesCurrent();
  return lemmaInfo(word).lemma;
}
// The word an answer is directly a form of, or null (MEETINGS: MEETING; MEETING: MEET; MEET: null).
function formBase(word) {
  repeatCachesCurrent();
  const base=reduceStep(word).base;
  return base&&base!==word?base:null;
}

// Suffixes and prefixes that make one word out of another (RIPEST, PEEPER, DECLAW). An unlisted
// answer that reads as a common word plus one of these is a single word, not two.
const FORM_STEP=4.5;
const DERIVED_SUFFIXES=[['NESS',3.5],['ABLE',3.5],['EST',2.5],['ISH',3.5],['LET',3.5],['ER',2.5],['LY',3.5],['ST',2.5,'E'],['R',2.5,'E'],['ING',FORM_STEP],['ED',FORM_STEP],['D',FORM_STEP,'E']];
const DERIVED_PREFIXES=['DE','UN','RE','PRE','NON','MIS'];
const SPLIT_STEP=1.5,SPLIT_BAD_END=3,SPLIT_MARGIN=1,SPLIT_MAX_RARITY=1.65;
const BAD_ENDINGS=new Set('A AN THE AND OR MY YOUR ITS OUR THEIR I'.split(' '));
// Two-letter words that can stand in a phrase besides the joining words (OK SIGN, HOUSE AD,
// NINE PM). Like every word under three letters they are never a key.
const SHORT_WORDS=new Set('IF OK PM AD TV ID PC DJ EX OH AH HI MR MS DR'.split(' '));
const structural=w=>FUNCTION_WORDS.has(w)||PARTICLES.has(w)||LIGHT_WORDS.has(w);

// The cost of reading an unlisted answer as one derived word, or Infinity.
function derivedCost(word) {
  let best=Infinity;
  const stemCost=(stem,extra)=>{
    const z=tokenZipfOf(stem);
    if(z===undefined||structural(stem)||JOINING_WORDS.has(stem))return;
    best=Math.min(best,9-z+SPLIT_STEP+extra);
  };
  for(const [suffix,extra,after] of DERIVED_SUFFIXES){
    if(!word.endsWith(suffix))continue;
    const stem=word.slice(0,-suffix.length);
    if(stem.length<3||(after&&!stem.endsWith(after)))continue;
    stemCost(stem,extra);
    // A doubled consonant (BIGGEST) or a Y turned to I (TEARIEST) before the suffix; a dropped E
    // (NICEST) is covered by ST and R.
    if(!after&&/([^AEIOU])\1$/.test(stem)&&stem.length>=4)stemCost(stem.slice(0,-1),extra);
    if(!after&&stem.endsWith('I')&&stem.length>=4)stemCost(stem.slice(0,-1)+'Y',extra);
  }
  for(const prefix of DERIVED_PREFIXES){
    if(!word.startsWith(prefix))continue;
    const stem=word.slice(prefix.length);
    if(stem.length>=4&&(tokenZipfOf(stem)||0)>=3)stemCost(stem,3.5);
  }
  return best;
}

// A real word too rare to stand in a run of common words (GAPE, OMELET, SLAW; SLOSHED from
// SLOSH): a Clean answer of four letters or more that the frequency model lists, or a form of
// one, that WordNet does not document as a phrase (EATIN is EAT IN) and that cannot itself be
// read as a run of common words (ICAN is I CAN, BEANBAG is BEAN BAG, and ABET may be A BET).
// Its Zipf value, or undefined.
function rareWordZipf(part) {
  if(part.length<4||(allWords.get(part)||0)<50||qualityModel.isLemma(part)||segmentAnswer(part))return undefined;
  const z=tokenZipfOf(part),lemma=lemmaInfo(part).lemma,zl=lemma===part?undefined:tokenZipfOf(lemma);
  const value=Math.max(z||0,zl!==undefined?zl-1:0);
  return value>=1?value:undefined;
}

// The best reading of an unlisted answer as a run of words, with the cost of the next best
// different reading. Each word costs more the rarer it is (9 minus its Zipf value) plus a fixed
// step, so fewer and more common words win (LOGS IN, not LOG SIN; AS AN ASIDE, not AS AN A SIDE);
// ending on an article or possessive costs extra. A word must be a joining, function or listed
// two-letter word, or a word of three or more letters with Zipf 3 or more. A reading made only of the
// former (ITS IN, IF IT IS) is a reading all the same: such an answer has no meaningful parts,
// and must not be forced into one that has (IT SIN). The wide reading also lets a rarer real word
// stand at its own cost; it is used only to test a reading that would otherwise be sure.
function segmentAnswer(word,wide) {
  const n=word.length,costs=[];
  for(let pos=0;pos<n;pos++){
    const row=[];
    for(let end=pos+1;end<=n;end++){
      const part=word.slice(pos,end);
      let z=tokenZipfOf(part);
      const joining=JOINING_WORDS.has(part)||FUNCTION_WORDS.has(part)||(part.length<3&&(LIGHT_WORDS.has(part)||SHORT_WORDS.has(part)));
      // A form the frequency model omits or rates rare counts one below its word (BARGED IN).
      if(!joining&&part.length>=4&&part.length<n&&(z===undefined||z<3)&&knownWord(part)){
        const lemma=lemmaInfo(part).lemma,zl=lemma===part?undefined:tokenZipfOf(lemma);
        if(zl!==undefined&&zl>=3.5)z=Math.max(z||0,zl-1,3);
      }
      if(wide&&!joining&&part.length<n&&(z===undefined||z<3)){
        const zr=rareWordZipf(part);
        if(zr!==undefined){row.push({cost:9-zr+SPLIT_STEP,content:1,part});continue;}
      }
      if(z===undefined||(!joining&&(part.length<3||z<3))){row.push(null);continue;}
      row.push({cost:9-z+SPLIT_STEP+(end===n&&BAD_ENDINGS.has(part)?SPLIT_BAD_END:0),content:joining?0:1,part});
    }
    costs.push(row);
  }
  const memo=new Map();
  const best=(pos,count)=>{
    if(pos===n)return count>=2?[{cost:0,parts:[]}]:[];
    if(count>=6)return [];
    const id=pos*8+count;
    let found=memo.get(id);
    if(found)return found;
    found=[];
    const row=costs[pos];
    for(let k=0;k<row.length;k++){
      const c=row[k];
      if(!c)continue;
      for(const rest of best(pos+k+1,count+1)){
        const cost=rest.cost+c.cost;
        if(found.length<2||cost<found[1].cost){
          found.push({cost,parts:[c.part,...rest.parts]});
          found.sort((x,y)=>x.cost-y.cost);
          if(found.length>2)found.length=2;
        }
      }
    }
    memo.set(id,found);
    return found;
  };
  const top=best(0,0);
  if(!top.length)return null;
  // A reading whose words are too rare for its length is a rare word cut into scraps (DES ICC
  // ATE for DESICCATE): the rarity of the words, without the fixed steps, is held per letter.
  const parts=top[0].parts,rarity=top[0].cost-parts.length*SPLIT_STEP-(BAD_ENDINGS.has(parts[parts.length-1])?SPLIT_BAD_END:0);
  if(rarity>SPLIT_MAX_RARITY*n)return null;
  return {parts,cost:top[0].cost,margin:top.length>1?top[1].cost-top[0].cost:Infinity,next:top.length>1?top[1].parts:null};
}

// The words an answer is made of, for repeat checks: {parts, sure} or null for a single word;
// `also` holds the words of a rival reading when there is one (then sure is false).
//   A WordNet phrase supplies its own word breaks. When the run-together spelling is also a
//   listed word, the phrase must be the likelier reading (as the quality model weighs it), and a
//   phrase with a function word, joining word or two-letter word in it is then only a possible
//   reading (PUT IN and the name PUTIN, LEG IT and LEGIT).
//   A listed single word, or anything under five letters, has no parts.
//   Anything else is one derived word (RIPEST, PEEPER, DECLAW) or a run of common words. The run
//   is sure only when the next best reading is clearly worse and every meaningful word is common
//   (Zipf 4 or more), so a name broken into rarer pieces (HEN REID) is only worth a look.
function answerParts(word) {
  let hit=partsCache.get(word);
  if(hit!==undefined)return hit;
  if(partsCache.size>=60000)partsCache.clear();
  hit=answerPartsRaw(word);
  partsCache.set(word,hit);
  return hit;
}
function answerPartsRaw(word) {
  if(repeatRules.single.has(word))return null;
  const whole=tokenZipfOf(word);
  if(qualityModel.isLemma(word)){
    const a=qualityModel.analyze(word);
    if(a.kind==='phrase'&&a.parts.length>=2){
      const doubtful=whole!==undefined&&a.parts.some(p=>p!=='UP'&&(p.length===2||FUNCTION_WORDS.has(p)||JOINING_WORDS.has(p)));
      return {parts:a.parts.slice(),sure:!doubtful};
    }
  }
  if(whole!==undefined||word.length<5)return null;
  const split=segmentAnswer(word);
  if(!split||derivedCost(word)<=split.cost)return null;
  if(!split.parts.some(p=>p.length>=3&&!FUNCTION_WORDS.has(p)))return null;
  const content=split.parts.filter(p=>p.length>=3&&!structural(p));
  // A form counts with the frequency of its word (BUYS IN: BUYS is rarer than BUY).
  const common=p=>Math.max(tokenZipfOf(p)||0,tokenZipfOf(lemmaInfo(p).lemma)||0)>=4;
  if(!(split.margin>=SPLIT_MARGIN&&content.length>=1&&content.every(common)))return {parts:split.parts,sure:false};
  // A sure reading must also beat the readings that use a rarer real word. SPANISH OMELET costs
  // less than SPAN IS HOME LET, and GAPE AT is too close to GAP EAT. The answer is then
  // ambiguous: the words of both readings are worth a look and none is a clear repeat.
  const wide=segmentAnswer(word,true);
  if(!wide)return {parts:split.parts,sure:true};
  const same=wide.parts.join(' ')===split.parts.join(' ');
  if(same&&wide.margin>=SPLIT_MARGIN)return {parts:split.parts,sure:true};
  return {parts:split.parts,sure:false,also:same?wide.next:wide.parts};
}

// Family keys of one answer. Strict keys mark clear repeats (same word, its plural or verb form,
// or a meaningful word of a known or confidently split phrase); advisory keys mark possible
// repeats to review (uncertain forms and splits, shared particles, derived words, lexicalized
// plurals).
function familyKeys(word) {
  repeatCachesCurrent();
  let f=familyCache.get(word);
  if(f)return f;
  const strict=new Set(),advisory=new Set();
  const whole=lemmaInfo(word),base=whole.lemma;
  strict.add(base);
  for(const k of whole.advisory)advisory.add(k);
  if(qualityModel){
    const split=answerParts(base);
    if(split)for(const part of split.also?split.parts.concat(split.also):split.parts){
      if(part.length<3||FUNCTION_WORDS.has(part))continue;
      const key=lemmaInfo(part).lemma;
      if(structural(part)||structural(key)||!split.sure)advisory.add(key);else strict.add(key);
    }
  }
  for(const suffix of DERIVATIONAL){
    if(!base.endsWith(suffix)||base.length-suffix.length<4)continue;
    const stem=base.slice(0,-suffix.length);
    for(const s of [stem,stem+'E',stem.endsWith('I')?stem.slice(0,-1)+'Y':null])if(s&&(allWords.has(s)||corrections.has(s))&&!strict.has(s)){advisory.add(s);break;}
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
    const whole=f.keys.find(k=>memberWords.some(w=>w===k||lemmaInfo(w).lemma===k));
    const key=whole||f.keys[0];
    const same=memberWords.every(w=>w===memberWords[0]);
    const forms=!same&&memberWords.every(w=>w===key||lemmaInfo(w).lemma===key);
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
