// CrossStudio 1.1 benchmark evaluator. Reads result files written by engine/tools/bench.mjs and
// judges every recorded fill itself; nothing an engine reported about its own fill is trusted.
//
//   structure   the fill has the case's size and blocks, every open square holds letters, and the
//               case's fixed letters are unchanged (checked here, from the fixture);
//   answers     read off the grid here; no answer appears twice; every answer is in the run's
//               vocabulary profile, or is one of the case's fixed or required answers;
//   pangram     all 26 letters counted from the squares here;
//   repeats     one classifier for every engine: the 1.1 repeated-word families (wordFamilies of
//               the reference engine bundle), so 1.0 and 1.1 fills are held to the same rule;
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
const root=path.resolve(import.meta.dirname,'../..');
const read=file=>fs.readFileSync(path.resolve(root,file),'utf8');
const argv=process.argv.slice(2);
const opt=(name,fallback)=>{const i=argv.indexOf('--'+name);if(i<0)return fallback;const v=argv[i+1];argv.splice(i,2);return v;};
const flag=name=>{const i=argv.indexOf('--'+name);if(i<0)return false;argv.splice(i,1);return true;};
const referencePath=opt('reference','engine/dist/crossword-engine.js');
const setOverride=opt('set',null),outPath=opt('out',null),showFills=flag('fills');

const ctx=vm.createContext({});vm.runInContext(read(referencePath),ctx);
const call=a=>{const r=JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(a)));if(r.ok===false)throw Error(r.error);return r;};
const data=n=>read('data/'+n);
const banned=data('default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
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
  const width=c.width||c.size,height=c.height||c.size,cells=caseCells(c);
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
  return {valid:failures.length===0,failures,answers:words.length,pangram:missing.length===0,missing,
    strictRepeats:strict.map(f=>f.key+': '+f.answers.join(' ')),advisoryRepeats:advisory.length,
    qualifies:failures.length===0&&missing.length===0&&strict.length===0,
    averageQuality:free.length?Math.round(q.reduce((a,b)=>a+b,0)/free.length*10)/10:null,weak,outsideCurated:outside};
}

const pct=(n,d)=>d?(100*n/d).toFixed(1)+'%':'n/a';
const quant=(values,p)=>{const a=values.filter(v=>v!==null&&v!==undefined).sort((x,y)=>x-y);return a.length?a[Math.min(a.length-1,Math.floor(a.length*p))]:null;};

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
    rows.push({r,c,j:r.error?null:judge(r,c,profile,advanced),first:r.firstSolution&&r.firstSolution!==r.solution?judge({solution:r.firstSolution},c,profile,advanced):null});
  }
  const bySize=new Map();
  for(const row of rows){const k=row.r.size;if(!bySize.has(k))bySize.set(k,[]);bySize.get(k).push(row);}
  for(const [size,list] of Array.from(bySize).sort((a,b)=>a[0]-b[0])){
    const filled=list.filter(x=>x.j&&x.j.valid),invalid=list.filter(x=>x.j&&!x.j.valid);
    const pangrams=filled.filter(x=>x.j.pangram),clean=filled.filter(x=>x.j.strictRepeats.length===0),joint=filled.filter(x=>x.j.qualifies);
    const s={engine:g.engine,engineSha256:g.engineSha256,set:g.set,config:typeof g.config==='string'&&!g.config.trim().startsWith('{')?g.config:null,
      profile,scoring:g.configuration.scoring,policy:g.configuration.policy,budgetMs:g.configuration.budget[size]||g.configuration.budget[15],solver:g.configuration.extra&&g.configuration.extra.solver||1,
      seeds:g.seeds,size,runs:list.length,errors:list.filter(x=>x.r.error).length,
      filled:filled.length,invalidFills:invalid.length,pangram:pangrams.length,noStrictRepeat:clean.length,joint:joint.length,
      engineSaidImpossible:list.filter(x=>x.r.state==='impossible').length,
      engineSaidQualified:list.filter(x=>x.r.engineQualifies).length,
      firstFillMs:{median:quant(list.map(x=>x.j&&x.j.valid?x.r.firstFillMs:null),0.5),p95:quant(list.map(x=>x.j&&x.j.valid?x.r.firstFillMs:null),0.95)},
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
    console.log([path.basename(String(g.engine)).replace('crossword-engine','engine'),g.set,profile,g.configuration.scoring,'solver'+s.solver,(g.configuration.policy?g.configuration.policy.intensity:'no-policy'),s.budgetMs+'ms',size+'x'+size,
      'runs '+s.runs,'filled '+s.filled+' ('+pct(s.filled,s.runs)+')','pangram '+s.pangram+' ('+pct(s.pangram,s.runs)+' of runs, '+pct(s.pangram,s.filled)+' of fills)',
      'no-repeat '+s.noStrictRepeat,'joint '+s.joint+' ('+pct(s.joint,s.runs)+')','invalid '+s.invalidFills,'said-impossible '+s.engineSaidImpossible,
      'first-fill median '+s.firstFillMs.median+' p95 '+s.firstFillMs.p95,'total median '+s.totalMs.median,'cpu median '+s.cpuMs.median,'rss max '+s.peakRssMb+'MB','max-step '+s.maxStepMs+'ms',
      'quality '+s.averageQuality,'weak/fill '+s.weakPerFill,'outside-curated/fill '+s.outsideCuratedPerFill].join(' | '));
  }
}
if(outPath)fs.writeFileSync(outPath,JSON.stringify({tool:'engine/tools/bench-evaluate.mjs',reference:referencePath,summaries},null,1)+'\n');
if(summaries.some(s=>s.invalidFills>0)){console.error('At least one recorded fill failed the independent check.');process.exitCode=2;}
