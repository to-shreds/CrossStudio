// A scratch copy of the built bundle with read-only probes appended inside the IIFE, so a review
// script can name the Curated rule that admitted or rejected a word, or time an internal step.
// Membership itself is always taken from the unpatched bundle through the public `eligibility` op.
import {source,rawEngine,realLoad} from './lib.mjs';
const marker='globalThis.CrosswordEngine = {';
if(source.split(marker).length!==2)throw Error('marker not unique');
export const probed=source.replace(marker,`globalThis.__probe={
  curatedAccepts:w=>curatedAccepts(w),
  inflectionCandidates:w=>inflectionCandidates(w),
  zipf:w=>qualityModel.tokenZipf(w)||0,
  lemmaParts:w=>qualityModel.lemmaParts(w),
  analyze:w=>qualityModel.analyze(w),
  inRemove:w=>curatedRules.remove.has(w),
  inRestore:w=>curatedRules.restore.has(w),
  familiar:w=>familiarWords.has(w)||familiarCorrections.has(w),
  score:w=>allWords.has(w)?allWords.get(w):corrections.has(w)?corrections.get(w):null,
  counts:()=>({remove:curatedRules.remove.size,restore:curatedRules.restore.size,all:allWords.size,corrections:corrections.size}),
  // The lazily built per-length letter counts of the shared fill lexicon (fillrun.js 410-418):
  // for each length that has them, the words of that length and the words actually counted.
  lexCounts:()=>{if(!fillLexicon)return null;const out={};for(const [L,d] of fillLexicon.lex.byLen){if(!d.letterCounts)continue;let first=0;for(let c=0;c<26;c++)first+=d.letterCounts[c];let last=0;for(let c=0;c<26;c++)last+=d.letterCounts[(d.L-1)*26+c];out[L]={words:d.n,countedFirstLetter:first,countedLastLetter:last};}return out;},
  profileKey:()=>profileKey,
  // The rule of curatedAccepts (adapter.js 95-110) that decides the word, in the order the code tests them.
  rule:w=>{
    if(curatedRules.remove.has(w))return 'out: remove list (96)';
    if(curatedRules.restore.has(w))return 'in: restore list (97)';
    if(familiarWords.has(w)||familiarCorrections.has(w))return 'in: Familiar (98)';
    if(w.length<5)return 'out: under 5 letters, not Familiar, not restored (99)';
    const zipf=x=>qualityModel.tokenZipf(x)||0;
    if(zipf(w)>=2)return 'in: whole word listed by the frequency model, Zipf '+zipf(w)+' (102)';
    const lemma=qualityModel.lemmaParts(w);
    if(lemma&&lemma.every(p=>zipf(p)>=(p.length<=2?3:2.8)))return 'in: documented phrase "'+lemma.join(' ')+'" of listed parts (104)';
    for(const base of inflectionCandidates(w))if(base.length>=4&&zipf(base)>=2)return 'in: inflection of listed word '+base+' Zipf '+zipf(base)+' (105)';
    if(w.length<6)return 'out: 5 letters, no frequency, phrase or inflection evidence (106)';
    const a=qualityModel.analyze(w);
    if(lemma)return (a.zipf>=1.6?'in':'out')+': documented phrase "'+lemma.join(' ')+'" with phrase Zipf '+a.zipf+' (108)';
    const ok=a.kind==='segmented'&&!!a.parts&&a.parts.length<=4&&a.parts.every(p=>zipf(p)>=(p.length<=2?4.5:3.5));
    return (ok?'in':'out')+': '+a.kind+(a.parts?' "'+a.parts.join(' ')+'"':'')+' (109)';
  }
};
`+marker);
export function probeEngine(opts={}){
  const call=rawEngine({...opts,src:probed});
  const loaded=call({op:'loadDictionary',...realLoad()});
  if(!loaded.ok)throw Error(loaded.error);
  call.probe=call.ctx.__probe;
  return call;
}

// Coarse inclusive timers for attributing slow public calls (item 5). Only functions that run a
// handful of times per public call are wrapped, so the overhead is far below the 1 ms noise.
// The context must provide __clock() (performance.now).
export const timed=source.replace(marker,`const __T=new Map(),__D=new Map();
const __acc=(name,d)=>{const e=__T.get(name);if(e){e[0]+=d;e[1]++;if(d>e[2])e[2]=d;}else __T.set(name,[d,1,d]);};
const __wrap=(name,fn)=>function(...a){const depth=__D.get(name)||0;__D.set(name,depth+1);const t=__clock();try{return fn.apply(this,a);}finally{__D.set(name,depth);if(depth===0)__acc(name,__clock()-t);}};
for(const m of ['step','stepConstruct','stepArea','startConstruct','racer','offer','afterFill','startTask','startProof','nextLetterTask','nextPolishTask'])FillRunner.prototype[m]=__wrap('FillRunner.'+m,FillRunner.prototype[m]);
for(const m of ['startRegion','build','prepareRoot','seed','beginRun','extract','candidates','probeBack','assign','chooseSlot','endOfTree','propagate'])Fill2.FillSearch.prototype[m]=__wrap('FillSearch.'+m,Fill2.FillSearch.prototype[m]);
for(const m of ['step','stepRegion']){const o=Fill2.FillSearch.prototype[m];Fill2.FillSearch.prototype[m]=function(b){const t=__clock();try{return o.call(this,b);}finally{const d=__clock()-t;__acc('FillSearch.'+m,d);if(b!==undefined&&d>b)__acc('FillSearch.'+m+' past its own budget',d-b);}};}
{const O=Fill2.FillSearch;Fill2.FillSearch=class extends O{constructor(...a){const t=__clock();super(...a);__acc('new FillSearch',__clock()-t);}};}
{const O=Fill2.Lexicon;Fill2.Lexicon=class extends O{constructor(...a){const t=__clock();super(...a);__acc('new Lexicon',__clock()-t);}};}
{const O=FillRunner;FillRunner=class extends O{constructor(...a){const t=__clock();super(...a);__acc('new FillRunner',__clock()-t);}};}
FillPool.prototype.offer=__wrap('FillPool.offer',FillPool.prototype.offer);
evaluatePolicy=__wrap('evaluatePolicy',evaluatePolicy);
validateWitness=__wrap('validateWitness',validateWitness);
repeatFamilies=__wrap('repeatFamilies',repeatFamilies);
ensureProfile=__wrap('ensureProfile',ensureProfile);
curatedSet=__wrap('curatedSet',curatedSet);
lexiconForProfile=__wrap('lexiconForProfile',lexiconForProfile);
slotsFor=__wrap('slotsFor',slotsFor);
snapshot=__wrap('snapshot',snapshot);
startFill2=__wrap('startFill2',startFill2);
normalizeCells=__wrap('normalizeCells',normalizeCells);
loadQuality=__wrap('loadQuality',loadQuality);
createQualityModel=__wrap('createQualityModel',createQualityModel);
createFamiliarityGate=__wrap('createFamiliarityGate',createFamiliarityGate);
{const j=JSON.stringify,p=JSON.parse;globalThis.__json={stringify:0,parse:0};
 globalThis.CrosswordEngineTimed={command(json){const t0=__clock();const args=p(json);const t1=__clock();let out;try{out=dispatch(args);}catch(error){out={ok:false,state:'error',revision,error:String(error&&error.message||error)};}const t2=__clock();const s=j(out);const t3=__clock();
   __acc('JSON.parse(args)',t1-t0);__acc('dispatch',t2-t1);__acc('JSON.stringify(reply)',t3-t2);return s;}};}
globalThis.__timing={take(){const o={};for(const [k,v] of __T)o[k]=[Math.round(v[0]*100)/100,v[1],Math.round(v[2]*100)/100];__T.clear();return o;}};
`+marker);
