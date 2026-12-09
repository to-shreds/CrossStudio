// CrossStudio 1.1 benchmark evaluator. Reads result files written by engine/tools/bench.mjs and
// judges every recorded fill itself; nothing an engine reported about its own fill is trusted.
//
//   structure   the fill has the case's size and blocks, every open square holds letters, and the
//               case's locked letters are unchanged (checked here, from the fixture); ordinary
//               typed answers count as fixed only for a run that passed them as fixed letters;
//   answers     read off the grid here; no answer appears twice; every answer is in the run's
//               vocabulary profile, or is one of the case's fixed or required answers;
//   pangram     all 26 letters counted from the squares here;
//   repeats     one classifier for every engine: the 1.1 repeated-word families (wordFamilies of
//               the reference engine bundle), so 1.0 and 1.1 fills are held to the same rule;
//   impossible  when an engine reports that a case cannot be filled, a separate plain search here
//               tries to confirm it, and reports a claim as refuted if it finds a fill; claims it
//               can neither confirm nor refute are listed for review, never counted as proven;
//   quality     the reference engine's word quality per answer, the answers below 35, and the
//               answers outside the Curated profile, listed per fill so outliers can be read.
//
// The reference bundle (default engine/dist/crossword-engine.js) is used only as a dictionary
// (eligibility, word families, word quality). It never sees the engines' own reports.
//
// Usage: node engine/tools/bench-evaluate.mjs [--reference bundle.js] [--set fixtures/...json]
//          [--out summary.json] [--fills] result.json [result.json ...]
// Result files of one run (shards) are merged when they share engine, set and configuration.
import fs from 'node:fs';
import vm from 'node:vm';
import path from 'node:path';
import {pathToFileURL} from 'node:url';
// True when this file was started as the program (also through a symbolic link), false when it is imported.
const isProgram=()=>{try{return import.meta.url===pathToFileURL(fs.realpathSync(process.argv[1])).href;}catch{return false;}};
const root=path.resolve(import.meta.dirname,'../..');
const read=file=>fs.readFileSync(path.resolve(root,file),'utf8');
const argv=process.argv.slice(2);
const opt=(name,fallback)=>{const i=argv.indexOf('--'+name);if(i<0)return fallback;const v=argv[i+1];argv.splice(i,2);return v;};
const flag=name=>{const i=argv.indexOf('--'+name);if(i<0)return false;argv.splice(i,1);return true;};
const referencePath=opt('reference','engine/dist/crossword-engine.js');
const setOverride=opt('set',null),outPath=opt('out',null),showFills=flag('fills');

// The judging code as a library: engine/tools/gallery-audit.mjs builds its own evaluator from a
// reference bundle (`source`, the text of the bundle), a reader of the data inputs by file name
// (`data`) and the excluded words (`banned`). The body of this function is not indented, so the
// code inside it keeps its line history.
export function createEvaluator({source,data,banned}) {
const ctx=vm.createContext({});vm.runInContext(source,ctx);
const call=a=>{const r=JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(a)));if(r.ok===false)throw Error(r.error);return r;};
call({op:'loadDictionary',text:data('wordlist.txt'),qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt'),
  familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt'),curatedRules:data('curated-rules.txt'),banned});
const profileArgs=(profile,advanced)=>({banned,advanced,...(profile==='familiar'?{familiarOnly:true}:profile==='curated'?{profile:'curated'}:profile==='broader'?{minScore:40}:{})});
const eligibleCache=new Map();
function eligible(profile,advanced,words){
  const key=profile+'|'+advanced;if(!eligibleCache.has(key))eligibleCache.set(key,new Map());
  const cache=eligibleCache.get(key),ask=words.filter(w=>!cache.has(w));
  if(ask.length)for(const r of call({op:'eligibility',words:ask,...profileArgs(profile,advanced)}).words)cache.set(r.word,r.eligible);
  return words.map(w=>cache.get(w));
}
// Every answer of a profile, by length, for the independent check of an "impossible" report.
const allWords=data('wordlist.txt').split(/\r?\n/).map(l=>l.split(';')[0].trim().toUpperCase()).filter(w=>/^[A-Z]+$/.test(w));
const listCache=new Map();
function profileWords(profile,advanced){
  const key=profile+'|'+advanced;
  if(!listCache.has(key)){
    const ok=eligible(profile,advanced,allWords),byLength=new Map();
    allWords.forEach((w,k)=>{if(ok[k]){if(!byLength.has(w.length))byLength.set(w.length,[]);byLength.get(w.length).push(w);}});
    listCache.set(key,byLength);
  }
  return listCache.get(key);
}
// An engine said "impossible". The claim is checked here by a separate, deliberately plain
// search that shares no code with any engine: word lists as arrays of strings, one set of
// possible letters per square, and arc consistency by filtering (keep a word only while every
// square allows its letter; keep a letter only while some word of each answer through the square
// uses it). On top of that:
//   - letter search: fix one square of an area to each of its letters in turn and filter again,
//     to the bottom. If every lettering of the area dies, the grid has no fill (confirmed). The
//     area is the one the engine named, the whole grid otherwise; any area gives a sound proof.
//   - required words: every arrangement of them into answers of the right length is tried, each
//     followed by the letter search over the answers that cross them.
// Outcomes: 'confirmed' (no fill exists), 'refuted' (this search found a complete fill, so the
// engine's claim is false), or 'unconfirmed' (out of time or too many arrangements; listed for
// review and never counted as proven). A wholly locked answer stands as it is. No answer may appear
// twice in a fill (as judge requires), so a lettering that repeats one refutes nothing. The
// repeated-word family rule is not applied, so a confirmation never depends on it.
function checkImpossible(result,c,profile,advanced,limitMs=60000){
  const width=c.width||c.size,height=c.height||c.size,cells=caseCells(result.typedAs==='cells'?{rows:c.typed}:c);
  if(cells.some(t=>t.length>1))return {status:'unconfirmed',why:'rebus square'};
  const lists=profileWords(profile,advanced),required=(c.required||[]).map(r=>String(r.word||r).toUpperCase().replace(/[^A-Z]/g,''));
  const answers=answersOf(cells,width,height).filter(a=>a.cells.length>=3);
  const through=new Map();answers.forEach((a,n)=>a.cells.forEach(k=>{if(!through.has(k))through.set(k,[]);through.get(k).push(n);}));
  const deadline=Date.now()+limitMs;
  const mask0=new Int32Array(cells.length).fill((1<<26)-1);
  cells.forEach((t,i)=>{if(t!==' '&&t!=='.')mask0[i]=1<<(t.charCodeAt(0)-65);});
  // A wholly locked answer stands as it is, in or out of the vocabulary (as in judge and the engines).
  const pools0=answers.map(a=>a.cells.every(k=>cells[k]!==' ')?[a.cells.map(k=>cells[k]).join('')]:
    (lists.get(a.cells.length)||[]).concat(required.filter(w=>w.length===a.cells.length&&!(lists.get(w.length)||[]).includes(w))));
  // Filter to a fixed point, starting from the answers in `queue`. Mutates mask and pools.
  function filter(mask,pools,queue){
    const waiting=new Set(queue);
    while(waiting.size){
      const n=waiting.values().next().value;waiting.delete(n);
      const a=answers[n],keep=pools[n].filter(w=>a.cells.every((k,p)=>(mask[k]>>>(w.charCodeAt(p)-65))&1));
      if(!keep.length)return false;
      pools[n]=keep;
      a.cells.forEach((k,p)=>{let m=0;for(const w of keep)m|=1<<(w.charCodeAt(p)-65);if((mask[k]&m)!==mask[k]){mask[k]&=m;for(const other of through.get(k))if(other!==n)waiting.add(other);}});
    }
    return true;
  }
  const bits=v=>{let n=0;while(v){v&=v-1;n++;}return n;};
  // Two answers whose squares are all decided and spell the same word: no fill extends this
  // lettering, since no answer may appear twice (as judge requires of a fill).
  function repeats(mask){
    const seen=new Set();
    for(const a of answers){
      if(!a.cells.every(k=>bits(mask[k])===1))continue;
      const w=a.cells.map(k=>String.fromCharCode(65+31-Math.clz32(mask[k]))).join('');
      if(seen.has(w))return true;
      seen.add(w);
    }
    return false;
  }
  // 'dead' every lettering of the area fails; 'open' one survives; 'time' out of time.
  function letters(mask,pools,area){
    if(Date.now()>deadline)return 'time';
    let best=-1,fewest=99;
    for(const k of area){const b=bits(mask[k]);if(b>1&&b<fewest){fewest=b;best=k;}}
    if(best<0)return repeats(mask)?'dead':'open';
    for(let m=mask[best];m;m&=m-1){
      const m2=mask.slice(),p2=pools.slice();m2[best]=m&-m;
      if(filter(m2,p2,through.get(best))){const r=letters(m2,p2,area);if(r!=='dead')return r;}
    }
    return 'dead';
  }
  const mask=mask0.slice(),pools=pools0.slice();
  if(!filter(mask,pools,answers.map((_,n)=>n)))return {status:'confirmed',how:'the fixed letters leave some answer with no word'};
  const everything=cells.map((t,i)=>i).filter(i=>cells[i]===' ');
  if(!required.length){
    const named=(result.impossibleBecause||[]).find(d=>d.cells&&d.cells.length);
    const area=named?named.cells.filter(i=>cells[i]===' '):everything;
    const r=letters(mask,pools,area);
    if(r==='dead')return {status:'confirmed',how:'every lettering of '+(named?'the named area ('+area.length+' squares)':'the grid')+' fails'};
    if(r==='open'&&!named)return {status:'refuted',how:'a complete fill exists'};
    return {status:'unconfirmed',why:r==='time'?'out of time':'the named area has a consistent lettering'};
  }
  // Required words: try every arrangement.
  let tried=0,outcome='confirmed',why='';
  const neighbours=n=>{const set=new Set();for(const k of answers[n].cells)for(const other of through.get(k))for(const q of answers[other].cells)if(cells[q]===' ')set.add(q);return set;};
  function arrange(index,mask,pools,taken,area){
    if(outcome!=='confirmed')return;
    if(Date.now()>deadline||tried>20000){outcome='unconfirmed';why='out of time';return;}
    if(index===required.length){
      tried++;
      const r=letters(mask,pools,Array.from(area));
      if(r==='dead')return;
      if(r==='time'){outcome='unconfirmed';why='out of time';return;}
      // The neighbourhood of the required words can be lettered: decide the rest of the grid too.
      const whole=letters(mask,pools,everything);
      if(whole==='dead')return;
      if(whole==='open'){outcome='refuted';why='a complete fill with every required word exists';return;}
      outcome='unconfirmed';why='out of time';return;
    }
    const word=required[index];
    for(let n=0;n<answers.length;n++){
      if(taken.has(n)||answers[n].cells.length!==word.length||!pools[n].includes(word))continue;
      const m2=mask.slice(),p2=pools.slice();p2[n]=[word];
      // No answer appears twice: the word leaves every other pool.
      for(let o=0;o<answers.length;o++)if(o!==n&&answers[o].cells.length===word.length)p2[o]=p2[o].filter(w=>w!==word);
      if(!filter(m2,p2,answers.map((_,q)=>q)))continue;
      taken.add(n);const more=new Set(area);for(const q of neighbours(n))more.add(q);
      arrange(index+1,m2,p2,taken,more);
      taken.delete(n);
      if(outcome!=='confirmed')return;
    }
  }
  arrange(0,mask,pools,new Set(),new Set());
  return outcome==='confirmed'?{status:'confirmed',how:'no arrangement of the required words can be filled'}:{status:outcome,why};
}
const qualityCache=new Map();
function qualities(words){
  const ask=words.filter(w=>!qualityCache.has(w));
  if(ask.length)for(const r of call({op:'wordQuality',words:ask}).words)qualityCache.set(r.word,r.quality);
  return words.map(w=>qualityCache.get(w));
}

function caseCells(c){
  if(Array.isArray(c.cells))return c.cells.map(t=>t==='#'||t==='.'?'.':t===' '||t===''||t===null?' ':String(t).toUpperCase());
  return c.rows.flatMap(r=>r.split('').map(ch=>ch==='#'?'.':ch==='.'||ch===' '||ch==='-'?' ':ch.toUpperCase()));
}
function answersOf(tokens,width,height){
  const out=[];
  for(let i=0;i<tokens.length;i++){
    if(tokens[i]==='.')continue;
    const x=i%width,y=Math.floor(i/width);
    for(const [dx,dy,starts] of [[1,0,x===0||tokens[i-1]==='.'],[0,1,y===0||tokens[i-width]==='.']]){
      if(!starts)continue;
      const cells=[];let xx=x,yy=y;
      while(xx<width&&yy<height&&tokens[yy*width+xx]!=='.'){cells.push(yy*width+xx);xx+=dx;yy+=dy;}
      if(cells.length>1)out.push({cells,word:cells.map(k=>tokens[k]).join('')});
    }
  }
  return out;
}

// Judge one recorded fill against its case. Returns null when there is no fill.
function judge(result,c,profile,advanced){
  if(!result.solution)return null;
  // Ordinary typed answers are fixed only where the run passed them to the engine as fixed
  // letters (the 1.0 behaviour); under the 1.1 lock model they may be replaced.
  const width=c.width||c.size,height=c.height||c.size,cells=caseCells(result.typedAs==='cells'?{rows:c.typed}:c);
  const tokens=result.solution.flatMap(row=>row.map(t=>t==='#'?'.':t));
  const failures=[];
  if(tokens.length!==cells.length)return {valid:false,failures:['wrong size']};
  for(let i=0;i<cells.length;i++){
    if(cells[i]==='.'){if(tokens[i]!=='.')failures.push('block changed at '+i);continue;}
    if(!/^[A-Z]+$/.test(tokens[i]))failures.push('square '+i+' is not letters');
    else if(cells[i]===' '&&tokens[i].length!==1)failures.push('square '+i+' holds more than one letter');
    else if(cells[i]!==' '&&tokens[i]!==cells[i])failures.push('fixed square '+i+' changed');
  }
  const list=answersOf(tokens,width,height),words=list.map(a=>a.word);
  if(new Set(words).size!==words.length)failures.push('an answer appears twice');
  const required=(c.required||[]).map(r=>String(r.word||r).toUpperCase().replace(/[^A-Z]/g,''));
  for(const r of required)if(!words.includes(r))failures.push('required word missing: '+r);
  const fixed=list.map(a=>a.cells.every(k=>cells[k]!==' '));
  const ok=eligible(profile,advanced,words);
  words.forEach((w,k)=>{if(!ok[k]&&!fixed[k]&&!required.includes(w))failures.push('not in the '+profile+' vocabulary: '+w);});
  const letters=new Set();for(const t of tokens)if(t!=='.')for(const ch of t)letters.add(ch);
  const missing='ABCDEFGHIJKLMNOPQRSTUVWXYZ'.split('').filter(ch=>!letters.has(ch));
  const families=call({op:'wordFamilies',words,allowedRepeats:c.allowedRepeats||[]}).families;
  const strict=families.filter(f=>f.kind==='strict'),advisory=families.filter(f=>f.kind==='advisory');
  const free=words.filter((w,k)=>!fixed[k]);
  const q=qualities(free);
  const weak=free.filter((w,k)=>q[k]<35);
  const curated=eligible('curated',true,free);
  const outside=free.filter((w,k)=>!curated[k]);
  let typedKept=null;
  if(c.typed){const typed=caseCells({rows:c.typed});let all=0,same=0;typed.forEach((t,i)=>{if(t!=='.'&&t!==' '){all++;if(tokens[i]===t)same++;}});typedKept=all?same/all:null;}
  return {valid:failures.length===0,failures,answers:words.length,pangram:missing.length===0,missing,typedKept,
    strictRepeats:strict.map(f=>f.key+': '+f.answers.join(' ')),advisoryRepeats:advisory.length,
    qualifies:failures.length===0&&missing.length===0&&strict.length===0,
    averageQuality:free.length?Math.round(q.reduce((a,b)=>a+b,0)/free.length*10)/10:null,weak,outsideCurated:outside};
}
return {call,eligible,profileWords,checkImpossible,qualities,caseCells,answersOf,judge};
}

const pct=(n,d)=>d?(100*n/d).toFixed(1)+'%':'n/a';
const quant=(values,p)=>{const a=values.filter(v=>v!==null&&v!==undefined).sort((x,y)=>x-y);return a.length?a[Math.min(a.length-1,Math.floor(a.length*p))]:null;};

// The command line: everything below runs only when this file is the program, not when it is imported.
if(isProgram()){
const data=n=>read('data/'+n);
const banned=data('default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
const {judge,checkImpossible}=createEvaluator({source:read(referencePath),data,banned});
const groups=new Map(),sets=new Map();
for(const file of argv){
  const j=JSON.parse(fs.readFileSync(file,'utf8'));
  const key=[j.engineSha256,j.set,JSON.stringify(j.configuration),(j.seeds||[]).join(',')].join('|');
  if(!groups.has(key))groups.set(key,{engine:j.engine,engineSha256:j.engineSha256,set:j.set,config:j.config,configuration:j.configuration,seeds:j.seeds,host:j.host,node:j.node,files:[],results:[]});
  const g=groups.get(key);g.files.push(path.basename(file));g.results.push(...j.results);
}
const setFile=name=>setOverride||({'catalog':'fixtures/bench-1.1/catalog.json','heldout':'fixtures/bench-1.1/heldout.json','constrained':'fixtures/bench-1.1/constrained.json'})[name];
const summaries=[];
for(const g of groups.values()){
  const file=setFile(g.set);
  if(!sets.has(file))sets.set(file,new Map(JSON.parse(read(file)).cases.map(c=>[c.id,c])));
  const cases=sets.get(file),profile=g.configuration.profile,advanced=g.configuration.scoring==='advanced';
  const rows=[];
  for(const r of g.results){
    const c=cases.get(r.id);if(!c)throw Error('Result for a case the set lacks: '+r.id);
    const j=r.error||r.unsupported?null:judge(r,c,profile,advanced);
    // The first fill an engine showed, judged the same way: separates "found a fill" from "improved it until it qualified".
    const first=j&&r.firstSolution?(JSON.stringify(r.firstSolution)===JSON.stringify(r.solution)?j:judge({solution:r.firstSolution,typedAs:r.typedAs},c,profile,advanced)):null;
    rows.push({r,c,j,first,check:r.state==='impossible'?checkImpossible(r,c,profile,advanced):null});
  }
  // One summary per grid size and case kind (cold, locked, typed, edited, required).
  const bySize=new Map();
  for(const row of rows){const k=row.r.size+'|'+(row.c.kind||'cold');if(!bySize.has(k))bySize.set(k,[]);bySize.get(k).push(row);}
  for(const [groupKey,all] of Array.from(bySize).sort((a,b)=>a[0]<b[0]?-1:1)){
    const size=Number(groupKey.split('|')[0]),kind=groupKey.split('|')[1];
    const unsupported=all.filter(x=>x.r.unsupported),list=all.filter(x=>!x.r.unsupported);
    const filled=list.filter(x=>x.j&&x.j.valid),invalid=list.filter(x=>x.j&&!x.j.valid);
    const kept=filled.map(x=>x.j.typedKept).filter(v=>v!==null);
    const pangrams=filled.filter(x=>x.j.pangram),clean=filled.filter(x=>x.j.strictRepeats.length===0),joint=filled.filter(x=>x.j.qualifies);
    const s={engine:g.engine,engineSha256:g.engineSha256,set:g.set,config:typeof g.config==='string'&&!g.config.trim().startsWith('{')?g.config:null,
      profile,scoring:g.configuration.scoring,policy:g.configuration.policy,budgetMs:g.configuration.budget[size]||g.configuration.budget[15],solver:g.configuration.extra&&g.configuration.extra.solver||1,
      seeds:g.seeds,size,kind,runs:list.length,unsupported:unsupported.length,errors:list.filter(x=>x.r.error).length,
      typedLettersKept:kept.length?Math.round(kept.reduce((a,b)=>a+b,0)/kept.length*1000)/10:null,
      filled:filled.length,invalidFills:invalid.length,pangram:pangrams.length,noStrictRepeat:clean.length,joint:joint.length,
      firstFillJoint:list.filter(x=>x.first&&x.first.qualifies).length,firstFillInvalid:list.filter(x=>x.first&&!x.first.valid).length,
      engineSaidImpossible:list.filter(x=>x.r.state==='impossible').length,
      impossibleConfirmed:list.filter(x=>x.check&&x.check.status==='confirmed').map(x=>({id:x.r.id,seed:x.r.seed,how:x.check.how,ms:x.r.totalMs})),
      impossibleRefuted:list.filter(x=>x.check&&x.check.status==='refuted').map(x=>({id:x.r.id,seed:x.r.seed,how:x.check.how})),
      impossibleNotConfirmedHere:list.filter(x=>x.check&&x.check.status==='unconfirmed').map(x=>({id:x.r.id,seed:x.r.seed,why:x.check.why,ms:x.r.totalMs})),
      engineSaidQualified:list.filter(x=>x.r.engineQualifies).length,
      firstFillMs:{median:quant(list.map(x=>x.j&&x.j.valid?x.r.firstFillMs:null),0.5),p95:quant(list.map(x=>x.j&&x.j.valid?x.r.firstFillMs:null),0.95)},
      startMs:{median:quant(list.map(x=>x.r.startMs),0.5)},
      totalMs:{median:quant(list.map(x=>x.r.totalMs),0.5),p95:quant(list.map(x=>x.r.totalMs),0.95)},
      cpuMs:{median:quant(list.map(x=>x.r.cpuMs),0.5)},peakRssMb:quant(list.map(x=>x.r.peakRssMb),1),maxStepMs:quant(list.map(x=>x.r.maxStepMs),1),
      averageQuality:filled.length?Math.round(filled.reduce((a,x)=>a+x.j.averageQuality,0)/filled.length*10)/10:null,
      weakPerFill:filled.length?Math.round(filled.reduce((a,x)=>a+x.j.weak.length,0)/filled.length*10)/10:null,
      outsideCuratedPerFill:filled.length?Math.round(filled.reduce((a,x)=>a+x.j.outsideCurated.length,0)/filled.length*10)/10:null,
      invalid:invalid.map(x=>({id:x.r.id,seed:x.r.seed,failures:x.j.failures.slice(0,6)})),
      unfilled:list.filter(x=>!x.j).map(x=>x.r.id+(x.r.seed!==1?'@'+x.r.seed:'')),
      filledNotQualifying:filled.filter(x=>!x.j.qualifies).map(x=>({id:x.r.id,seed:x.r.seed,missing:x.j.missing.join(''),strictRepeats:x.j.strictRepeats})),
      ...(showFills?{fills:filled.map(x=>({id:x.r.id,seed:x.r.seed,qualifies:x.j.qualifies,missing:x.j.missing.join(''),strictRepeats:x.j.strictRepeats,averageQuality:x.j.averageQuality,
        weak:x.j.weak,outsideCurated:x.j.outsideCurated,firstFillMs:x.r.firstFillMs,totalMs:x.r.totalMs,rows:x.r.solution.map(row=>row.map(t=>t.length>1?'('+t+')':t).join(''))}))}:{})};
    summaries.push(s);
    console.log([path.basename(String(g.engine)).replace('crossword-engine','engine'),g.set,profile,g.configuration.scoring,'solver'+s.solver,(g.configuration.policy?g.configuration.policy.intensity:'no-policy'),s.budgetMs+'ms',size+'x'+size,kind,
      'runs '+s.runs+(s.unsupported?' (+'+s.unsupported+' unsupported)':''),'filled '+s.filled+' ('+pct(s.filled,s.runs)+')','pangram '+s.pangram+' ('+pct(s.pangram,s.runs)+' of runs, '+pct(s.pangram,s.filled)+' of fills)',
      'no-repeat '+s.noStrictRepeat,'joint '+s.joint+' ('+pct(s.joint,s.runs)+')','first-fill-joint '+s.firstFillJoint,'invalid '+s.invalidFills,'said-impossible '+s.engineSaidImpossible+(s.engineSaidImpossible?' ('+s.impossibleConfirmed.length+' confirmed here'+(s.impossibleRefuted.length?', '+s.impossibleRefuted.length+' REFUTED':'')+')':''),
      'first-fill median '+s.firstFillMs.median+' p95 '+s.firstFillMs.p95+(s.startMs.median!==null?' (start call '+s.startMs.median+')':''),'total median '+s.totalMs.median,'cpu median '+s.cpuMs.median,'rss max '+s.peakRssMb+'MB','max-step '+s.maxStepMs+'ms',
      'quality '+s.averageQuality,'weak/fill '+s.weakPerFill,'outside-curated/fill '+s.outsideCuratedPerFill,
      ...(s.typedLettersKept!==null?['typed-letters-kept '+s.typedLettersKept+'%']:[])].join(' | '));
  }
}
if(outPath)fs.writeFileSync(outPath,JSON.stringify({tool:'engine/tools/bench-evaluate.mjs',reference:referencePath,summaries},null,1)+'\n');
if(summaries.some(s=>s.invalidFills>0)){console.error('At least one recorded fill failed the independent check.');process.exitCode=2;}
if(summaries.some(s=>s.impossibleRefuted.length>0)){console.error('At least one "impossible" report is false: the independent search found a fill.');process.exitCode=2;}
}
