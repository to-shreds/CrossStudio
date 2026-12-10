// Shows whether a change to the quality model (scripts/data/quality.js) or to the way the engine
// builds a vocabulary changed any value. Two comparisons, each exact:
//
// 1. Two engine bundles (--a, --b). Each is loaded in a fresh engine with the shipped data; then
//    every word of the source list and of the score corrections is asked for its `wordQuality`
//    (value and flags, under an Advanced profile), and for whether the Curated, Familiar and
//    Clean lists admit it (`eligibility`, Advanced on, default exclusions banned). The replies are
//    compared word by word. The three kept profiles are also audited by the engine against its
//    plain build (`profileStats` with audit, bundles that have it).
// 2. Two copies of the model source (--qa, --qb), without the engine: `analyze` (Zipf value,
//    kind, parts, flags) and the score at source scores 0, 45 and 50, for every word of the list,
//    the corrections, every phrase lemma, every token, and --random made-up strings (run-together
//    tokens and short words, up to 40 letters, some with stray letters), with the shipped token
//    model and again with a token model that lacks some short function words (the NaN path).
//
// Usage:
//   node engine/tools/quality-identity.mjs --a base-bundle.js --b engine/dist/crossword-engine.js
//     [--qa base-quality.js --qb scripts/data/quality.js] [--random 200000] [--out file.json]
// Exit status 0 when nothing differs, 1 otherwise.
import fs from 'node:fs';
import vm from 'node:vm';
import path from 'node:path';
import {createHash} from 'node:crypto';
const root=path.resolve(import.meta.dirname,'../..');
const read=file=>fs.readFileSync(path.resolve(root,file),'utf8');
const arg=(name,fallback)=>{const i=process.argv.indexOf('--'+name);return i>0?process.argv[i+1]:fallback;};
const data=n=>read('data/'+n);
const sha=text=>createHash('sha256').update(text).digest('hex');
const listWords=text=>text.split(/\r?\n/).map(l=>l.trim()).filter(l=>l&&!l.startsWith('#')).map(l=>l.split(';')[0].toUpperCase());
const sourceWords=Array.from(new Set(listWords(data('wordlist.txt')).filter(w=>/^[A-Z]{3,21}$/.test(w))));
const correctionWords=listWords(data('score-corrections.txt'));
const words=Array.from(new Set([...sourceWords,...correctionWords]));
const banned=data('default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
const summary={tool:'engine/tools/quality-identity.mjs',node:process.version,words:words.length,sourceWords:sourceWords.length,corrections:correctionWords.length};
let different=0;

function engineDump(bundle){
  const ctx=vm.createContext({});
  vm.runInContext(fs.readFileSync(bundle,'utf8'),ctx);
  const call=a=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(a)));
  const loaded=call({op:'loadDictionary',text:data('wordlist.txt'),qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),
    scoreCorrections:data('score-corrections.txt'),familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt'),
    curatedRules:data('curated-rules.txt')});
  if(!loaded.ok)throw Error(loaded.error);
  const out={quality:null,lists:{},audits:{}};
  // Curated first, in a fresh engine: this is the order a cold start takes.
  const settings={curated:{profile:'curated',minScore:50},familiar:{familiarOnly:true,minScore:50},clean:{minScore:50}};
  for(const [name,vocab] of Object.entries(settings)){
    const r=call({op:'eligibility',words,banned,advanced:true,...vocab});
    if(!r.ok)throw Error(r.error);
    out.lists[name]={eligibleEntries:r.eligibleEntries,text:r.words.map(w=>w.word+(w.eligible?' 1':' 0')).join('\n')};
    const audit=call({op:'profileStats',audit:true,banned,advanced:true,...vocab});
    out.audits[name]=audit.ok&&audit.audit?audit.audit:null;
  }
  // The Curated list below the default minimum score as well (every word is then examined).
  const low=call({op:'eligibility',words,banned:[],advanced:true,profile:'curated',minScore:0});
  if(!low.ok)throw Error(low.error);
  out.lists.curatedAll={eligibleEntries:low.eligibleEntries,text:low.words.map(w=>w.word+(w.eligible?' 1':' 0')).join('\n')};
  const q=call({op:'wordQuality',words,banned,advanced:true,minScore:50});
  if(!q.ok)throw Error(q.error);
  out.quality=q.words.map(w=>w.word+' '+w.quality+' '+JSON.stringify(w.flags)).join('\n');
  return out;
}

const bundleA=arg('a'),bundleB=arg('b');
if(bundleA&&bundleB){
  const a=engineDump(bundleA),b=engineDump(bundleB);
  const diffLines=(x,y)=>{const p=x.split('\n'),q=y.split('\n');let n=p.length===q.length?0:Math.abs(p.length-q.length);const first=[];
    for(let i=0;i<Math.min(p.length,q.length);i++)if(p[i]!==q[i]){n++;if(first.length<5)first.push(p[i]+' | '+q[i]);}return {n,first};};
  const q=diffLines(a.quality,b.quality);
  different+=q.n;
  console.log('wordQuality (value and flags), '+words.length+' words ('+sourceWords.length+' of the list, '+correctionWords.length+' corrections): '
    +q.n+' different. sha256 A '+sha(a.quality).slice(0,16)+' B '+sha(b.quality).slice(0,16)+(q.first.length?' first: '+q.first.join('; '):''));
  summary.engine={a:{file:path.basename(bundleA),sha256:sha(fs.readFileSync(bundleA,'utf8'))},b:{file:path.basename(bundleB),sha256:sha(fs.readFileSync(bundleB,'utf8'))},
    quality:{different:q.n,sha256A:sha(a.quality),sha256B:sha(b.quality)},lists:{},audits:{a:a.audits,b:b.audits}};
  for(const name of Object.keys(a.lists)){
    const d=diffLines(a.lists[name].text,b.lists[name].text);
    different+=d.n;
    if(a.lists[name].eligibleEntries!==b.lists[name].eligibleEntries)different++;
    console.log('list '+name+': admitted A '+a.lists[name].eligibleEntries+' B '+b.lists[name].eligibleEntries+'; membership of '+words.length+' words: '+d.n+' different'
      +(d.first.length?' first: '+d.first.join('; '):''));
    summary.engine.lists[name]={a:a.lists[name].eligibleEntries,b:b.lists[name].eligibleEntries,different:d.n,sha256A:sha(a.lists[name].text),sha256B:sha(b.lists[name].text)};
  }
  for(const [name,audit] of Object.entries(b.audits)){
    const ok=audit&&audit.eligible===true&&audit.index===true;
    if(audit&&!ok)different++;
    console.log('audit of the '+name+' profile in B against the plain build: '+(audit?JSON.stringify(audit):'not available'));
  }
}

const qualityA=arg('qa'),qualityB=arg('qb');
if(qualityA&&qualityB){
  const make=(file,tokens,lemmas)=>vm.runInNewContext(fs.readFileSync(file,'utf8')+'\ncreateQualityModel',{})(tokens,lemmas);
  const tokensText=data('quality-tokens.txt'),lemmasText=data('phrase-lemmas.txt');
  const tokenList=listWords(tokensText),lemmaKeys=listWords(lemmasText.replace(/ /g,''));
  // A deterministic generator, so a run can be repeated.
  let seed=20261209;
  const rnd=n=>{seed=(Math.imul(seed,1103515245)+12345)&0x7fffffff;return seed%n;};
  const shorts='A I AN AS AT BY IN IS IT ME MY NO OF ON OR SO TO UP US WE THE AND ITS HER HIS OUR'.split(' ');
  const made=[];
  const count=Number(arg('random','200000'));
  for(let i=0;i<count;i++){
    let s='';
    const parts=1+rnd(6);
    for(let p=0;p<parts;p++){
      const kind=rnd(10);
      if(kind<6)s+=tokenList[rnd(tokenList.length)];
      else if(kind<9)s+=shorts[rnd(shorts.length)];
      else s+=String.fromCharCode(65+rnd(26));
    }
    made.push(s.slice(0,40));
  }
  const inputs=Array.from(new Set([...words,...lemmaKeys,...tokenList,...made,'','A','AB','ABC','ZZZZZZ','QQQQQQQQQQQQQQQQQQQQQQQQQQQQQQ']));
  const models=[['the shipped token model',tokensText],
    ['a token model without AN, AS, IT, OF, TO and I',tokensText.split(/\r?\n/).filter(l=>!/^(AN|AS|IT|OF|TO|I);/.test(l)).join('\n')]];
  summary.model={a:{file:path.basename(qualityA),sha256:sha(fs.readFileSync(qualityA,'utf8'))},b:{file:path.basename(qualityB),sha256:sha(fs.readFileSync(qualityB,'utf8'))},runs:[]};
  for(const [label,tokens] of models){
    const a=make(qualityA,tokens,lemmasText),b=make(qualityB,tokens,lemmasText);
    let n=0,segmented=0,nan=0;const first=[];
    const ha=createHash('sha256'),hb=createHash('sha256');
    for(const w of inputs){
      const ra=a.analyze(w),rb=b.analyze(w);
      // JSON has no NaN, so the Zipf value is written out by hand; Object.is tells 0 from -0.
      const ta=String(ra.zipf)+(Object.is(ra.zipf,-0)?'-':'')+JSON.stringify([ra.kind,ra.parts,ra.flags])+[a(w,0),a(w,45),a(w,50)].join(),
        tb=String(rb.zipf)+(Object.is(rb.zipf,-0)?'-':'')+JSON.stringify([rb.kind,rb.parts,rb.flags])+[b(w,0),b(w,45),b(w,50)].join();
      ha.update(ta+'\n');hb.update(tb+'\n');
      if(ra.kind==='segmented')segmented++;
      if(Number.isNaN(ra.zipf))nan++;
      if(ta!==tb){n++;if(first.length<5)first.push(w+': '+ta+' | '+tb);}
    }
    different+=n;
    const da=ha.digest('hex'),db=hb.digest('hex');
    console.log('model, '+label+': analyze and three scores for '+inputs.length+' strings ('+segmented+' segmented, '+nan+' with a NaN value): '+n+' different. sha256 A '
      +da.slice(0,16)+' B '+db.slice(0,16)+(first.length?' first: '+first.join('; '):''));
    summary.model.runs.push({tokens:label,strings:inputs.length,segmented,nan,different:n,sha256A:da,sha256B:db});
  }
}
summary.different=different;
const out=arg('out','');
if(out)fs.writeFileSync(out,JSON.stringify(summary,null,1)+'\n');
console.log(different?'DIFFERENT: '+different:'identical');
process.exit(different?1:0);
