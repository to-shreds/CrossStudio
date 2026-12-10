// CrossStudio 1.1 cold start: what the first fill request in a fresh engine may spend on building
// its vocabulary, and that the fast word-quality code gives the values of the plain rule.
//
// Cost is counted in operations (the `work` counts of the profileStats operation), never in
// milliseconds: a timing test fails on a busy machine and passes on a fast one. The bounds sit
// roughly a third to a half above what the shipped data needs (the measured counts are in the
// comments), far below what the code did before the cold-start work of December 2026, when
// every search state made its own substrings and looked each of them up. A change of the word list or of
// the quality inputs moves the counts a little; a bound that fails by a wide margin means the
// start does the work twice or lost one of its shortcuts.
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
const source=fs.readFileSync(new URL('../dist/crossword-engine.js',import.meta.url),'utf8');
const data=name=>fs.readFileSync(new URL('../../data/'+name,import.meta.url),'utf8');
const banned=data('default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
const inputs={text:data('wordlist.txt'),qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt'),
  familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt'),curatedRules:data('curated-rules.txt')};

// A fresh engine with every data file loaded and no vocabulary setting, as the app has it when
// no fill was asked for while it started.
function engine() {
  const ctx=vm.createContext({});
  vm.runInContext(`(()=>{const Real=Date;let calls=0;const now=()=>Math.floor(calls++/8);
    globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};})();`,ctx);
  vm.runInContext(source,ctx);
  const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));
  const loaded=call({op:'loadDictionary',...inputs});
  assert.equal(loaded.ok,true,loaded.error);
  call.loaded=loaded;
  return call;
}
// An open 15 x 15 layout of the benchmark set.
const layout=JSON.parse(fs.readFileSync(new URL('../../fixtures/bench-1.1/catalog.json',import.meta.url),'utf8')).cases.find(c=>c.id==='open-15-2');
const open15=layout.rows.flatMap(row=>row.split('').map(ch=>ch==='#'?'.':' '));
const both={pangram:'require',duplication:'require',intensity:'quick',budgetMs:3000};

// Per list: the most a cold start may count. Measured on the shipped data (December 9, 2026):
// Curated   values 97,180  examined 120,478  forms 28,534  segmentations 73,943  table reads 594,861  states 597,841
// Familiar  values 65,042  examined 0        forms 0       segmentations 29,985  table reads 271,999  states 267,473
// Clean     values 120,478 examined 0        forms 0       segmentations 61,474  table reads 500,830  states 502,463
const LISTS=[
  ['Curated',{profile:'curated',minScore:50},{curatedForms:45000,segmentations:100000,probes:900000,states:900000}],
  ['Familiar',{familiarOnly:true,minScore:50},{curatedForms:0,segmentations:42000,probes:410000,states:400000}],
  ['Clean',{familiarOnly:false,minScore:50},{curatedForms:0,segmentations:86000,probes:750000,states:750000}]
];

for(const [name,vocab,bounds] of LISTS)test('cold start, '+name+' with Advanced scoring: the first fill request builds its vocabulary within the counted bounds, and the next one builds nothing',()=>{
  const call=engine();
  const before=call({op:'profileStats'}).work;
  assert.ok(before,'profileStats reports the work counts');
  assert.equal(before.qualityComputed,0,'loading the data computes no word value');
  assert.equal(before.segmentations,0,'loading the data segments nothing');
  const request={op:'start',solver:2,width:15,height:15,cells:open15,seed:1,banned,advanced:true,policy:both,...vocab};
  const s=call({...request,revision:1});
  assert.equal(s.ok,true,s.error);
  assert.equal(s.state,'searching');
  const work=call({op:'profileStats'}).work;
  // Every eligible word gets its value once (the index and the 1.1 lexicon both need it), and no other word gets one.
  assert.equal(work.qualityComputed,s.eligibleEntries,'one value per eligible word');
  // Curated examines the words that pass the minimum score and the bans, each once, not the whole source list.
  const passing=call({op:'eligibility',words:[],banned,minScore:vocab.minScore}).eligibleEntries;
  if(name==='Curated'){
    assert.ok(work.curatedExamined>=s.eligibleEntries&&work.curatedExamined<=passing+call.loaded.corrections,'Curated examined '+work.curatedExamined+' words; '+passing+' of the list pass the score and bans');
    assert.ok(work.curatedExamined<call.loaded.entries*0.8,'not the whole source list');
  }else assert.equal(work.curatedExamined,0,'no Curated question for another list');
  for(const [key,most] of Object.entries(bounds))assert.ok(work[key]<=most,name+' '+key+': '+work[key]+' is over the bound of '+most);
  // At most one segmentation per examined word and one per value.
  assert.ok(work.segmentations<=work.curatedExamined+work.qualityComputed);
  // The same request again, and a 1.0 request under the same settings, find everything built.
  call({op:'cancel',revision:1});
  assert.equal(call({...request,revision:2}).ok,true);
  call({op:'cancel',revision:2});
  const {solver,...first}=request;
  assert.equal(call({...first,revision:3}).ok,true);
  assert.deepEqual(call({op:'profileStats'}).work,work,'a second start does no vocabulary work');
});

// The plain statement of the segmentation rule, as the quality model was written before it was
// made fast (scripts/data/quality.js at commit 72b31b0): every split is tried with substrings
// and map lookups. The fast code must give exactly its values, to the last bit.
function plainModel(zipf,lemmas) {
  const shortWords=new Set('A I AN AS AT BY IN IS IT ME MY NO OF ON OR SO TO UP US WE'.split(' '));
  const partialEnds=new Set('A AN THE MY YOUR HIS HER ITS OUR THEIR AND OR'.split(' '));
  const RARE=1.5,SEGMENT_CAP=3.5,PHRASE_DISCOUNT=0.5;
  const combine=zs=>-Math.log10(zs.reduce((sum,z)=>sum+Math.pow(10,-z),0));
  function segment(word) {
    const maxParts=word.length>=16?5:4;
    const memo=new Map();
    function best(pos,parts,content,small) {
      if(pos===word.length)return parts>=2&&content>=2?{cost:0,parts:[]}:null;
      if(parts>=maxParts)return null;
      const key=pos*64+parts*16+content*4+small;
      if(memo.has(key))return memo.get(key);
      let found=null;
      for(let end=pos+1;end<=word.length;end++){
        const part=word.slice(pos,end);
        const isContent=part.length>=3&&zipf.has(part);
        const isSmall=part.length<=2&&shortWords.has(part)&&small<2;
        if(!isContent&&!isSmall)continue;
        const rest=best(end,parts+1,Math.min(3,content+(isContent?1:0)),small+(isSmall?1:0));
        if(!rest)continue;
        const cost=rest.cost+Math.pow(10,-zipf.get(part));
        if(!found||cost<found.cost)found={cost,parts:[part,...rest.parts]};
      }
      memo.set(key,found);
      return found;
    }
    const result=best(0,0,0,0);
    return result?{zipf:-Math.log10(result.cost),parts:result.parts}:null;
  }
  function analyze(word) {
    const whole=zipf.get(word),lemma=lemmas.get(word);
    let z=whole===undefined?0:whole,kind=whole===undefined?'unknown':'whole',parts=[word];
    if(lemma){
      const phrase=combine(lemma.map(p=>zipf.has(p)?zipf.get(p):RARE))-PHRASE_DISCOUNT;
      if(phrase>z||kind==='unknown'){z=phrase;kind='phrase';parts=lemma;}
    }else if(kind==='unknown'&&word.length>=6){
      const split=segment(word);
      if(split){z=Math.min(SEGMENT_CAP,Math.max(0,split.zipf-0.5));kind='segmented';parts=split.parts;}
    }
    const flags=[];
    if(kind==='segmented'&&partialEnds.has(parts[parts.length-1]))flags.push('partial');
    if(word.length<=5&&!/[AEIOUY]/.test(word))flags.push('abbreviation');
    return {zipf:Math.round(z*100)/100,kind,parts,flags};
  }
  function score(word,sourceScore) {
    const a=analyze(word);
    const familiarity=Math.max(0,Math.min(1,(a.zipf-2)/3.5));
    const source=sourceScore>=50?1:sourceScore>=40?0.5:0;
    let q=70*familiarity+30*source;
    if(a.flags.includes('partial'))q-=15;
    if(a.flags.includes('abbreviation'))q-=15;
    return Math.max(0,Math.min(100,Math.round(q)));
  }
  score.analyze=analyze;
  return score;
}

test('word quality: the fast model gives exactly the values of the plain rule (a sample of the list, every correction, long and made-up strings, and a token model with gaps)',()=>{
  const make=vm.runInNewContext(fs.readFileSync(new URL('../../scripts/data/quality.js',import.meta.url),'utf8')+'\ncreateQualityModel',{});
  const lemmaMap=new Map(inputs.phraseLemmas.split(/\r?\n/).map(l=>l.trim()).filter(l=>l&&!l.startsWith('#')).map(l=>[l.replace(/ /g,''),l.split(' ')]));
  const listed=inputs.text.split(/\r?\n/).map(l=>l.trim().split(';')[0].toUpperCase()).filter(w=>/^[A-Z]{3,21}$/.test(w));
  const corrections=inputs.scoreCorrections.split(/\r?\n/).map(l=>l.trim()).filter(l=>l&&!l.startsWith('#')).map(l=>l.split(';')[0]);
  const tokenWords=inputs.qualityTokens.split(/\r?\n/).map(l=>l.trim()).filter(l=>l&&!l.startsWith('#')).map(l=>l.split(';')[0]);
  // A fixed generator: the same strings in every run.
  let seed=7;
  const rnd=n=>{seed=(Math.imul(seed,1103515245)+12345)&0x7fffffff;return seed%n;};
  const shorts='A I AN AS AT BY IN IS IT ME MY NO OF ON OR SO TO UP US WE THE AND ITS'.split(' ');
  const made=[];
  for(let i=0;i<4000;i++){
    let s='';
    for(let p=1+rnd(6);p>0;p--){const kind=rnd(10);s+=kind<6?tokenWords[rnd(tokenWords.length)]:kind<9?shorts[rnd(shorts.length)]:String.fromCharCode(65+rnd(26));}
    made.push(s.slice(0,40));
  }
  const sample=[...listed.filter((w,i)=>i%12===0),...corrections,...listed.filter(w=>w.length>=16),...made,
    '','A','INTHE','ZZZZZZ','INANUTSHELL','GETARAISE','ITSATRAP','WHATA','ICECREAM','UPTOHERE','ASOFNOW','QQQQQQQQQQQQQQQQQQQQQQQQQQ','MADE UP','madeup','ÉCLAIRS'];
  const gaps=inputs.qualityTokens.split(/\r?\n/).filter(l=>!/^(AN|AS|IT|OF|TO|I);/.test(l)).join('\n');
  let compared=0,segmented=0,notANumber=0;
  for(const tokens of [inputs.qualityTokens,gaps]){
    const zipf=new Map(tokens.split(/\r?\n/).map(l=>l.trim()).filter(l=>l&&!l.startsWith('#')).map(l=>{const [w,v]=l.split(';');return [w,Number(v)/10];}));
    const fast=make(tokens,inputs.phraseLemmas),plain=plainModel(zipf,lemmaMap);
    for(const word of sample){
      const a=fast.analyze(word),b=plain.analyze(word);
      // Object.is tells NaN from a number and 0 from -0; deepEqual compares kind, parts and flags.
      assert.ok(Object.is(a.zipf,b.zipf),word+': '+a.zipf+' against '+b.zipf);
      assert.deepEqual([a.kind,Array.from(a.parts),Array.from(a.flags)],[b.kind,b.parts,b.flags],word);
      for(const sourceScore of [0,45,50])assert.ok(Object.is(fast(word,sourceScore),plain(word,sourceScore)),word+' at source score '+sourceScore);
      compared++;if(b.kind==='segmented')segmented++;if(Number.isNaN(b.zipf))notANumber++;
    }
  }
  // The sample exercises what it claims to: many segmented answers, and the NaN path of a short
  // word the token model does not list.
  // (39,344 comparisons, 20,924 segmented, 1,398 NaN on the shipped data.)
  assert.ok(compared>30000&&segmented>15000&&notANumber>1000,compared+' compared, '+segmented+' segmented, '+notANumber+' NaN');
});
