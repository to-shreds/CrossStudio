// Builds the comparison tables of this directory from benchmark output.
// Input: for each tag, the bench.mjs result files <dir>/<tag>-<k>.json and the bench-evaluate.mjs
// output <dir>/<tag>.eval.json. Every count comes from the evaluator (it rereads each recorded
// grid); the times come from the benchmark records.
// "Median start call" is the time of the `start` command (building the vocabulary profile), which is
// the same code in every engine compared here: it shows how fast the machine was during each run.
// Usage: node table.mjs <dir> <title> <base tag> <candidate tag> [--list] [--common]
// --common: compare only the runs (layout and seed) that both tags hold; mean quality and weak
// answers are then left out of the table, because the evaluator reports them per result file.
import fs from 'node:fs';
const [dir,title,baseTag,candTag]=process.argv.slice(2);const list=process.argv.includes('--list');const common=process.argv.includes('--common');
function load(tag){
  const runs=[];
  for(let k=0;k<8;k++){const f=`${dir}/${tag}-${k}.json`;if(fs.existsSync(f))runs.push(...JSON.parse(fs.readFileSync(f,'utf8')).results);}
  const ev=JSON.parse(fs.readFileSync(`${dir}/${tag}.eval.json`,'utf8')).summaries;
  const unfilled=new Set(),miss=new Map(),confirmed=new Set(),refuted=new Set(),unconfirmed=new Set();
  let quality=0,weak=0,filledAll=0,sha='';
  // The evaluation must cover exactly the runs read here (an evaluation of a run still in progress would not).
  const judged=ev.reduce((n,s)=>n+s.runs,0);
  if(judged!==runs.length)throw Error(`${tag}: ${runs.length} runs recorded but ${judged} evaluated; evaluate again`);
  for(const s of ev){
    sha=s.engineSha256;
    for(const u of s.unfilled)unfilled.add(u.includes('@')?u:u+'@1');
    for(const m of s.filledNotQualifying)miss.set(m.id+'@'+m.seed,m);
    for(const c of s.impossibleConfirmed)confirmed.add(c.id+'@'+c.seed);
    for(const c of s.impossibleRefuted)refuted.add(c.id+'@'+c.seed);
    for(const c of s.impossibleNotConfirmedHere)unconfirmed.add(c.id+'@'+c.seed);
    quality+=(s.averageQuality||0)*s.filled;weak+=(s.weakPerFill||0)*s.filled;filledAll+=s.filled;
    if(s.invalidFills)throw Error(tag+': the evaluator found invalid fills');
  }
  const rows=runs.map(r=>{
    const key=r.id+'@'+r.seed,filled=!unfilled.has(key),m=miss.get(key);
    return {key,id:r.id,seed:r.seed,filled,impossible:r.state==='impossible',pangram:filled&&(!m||m.missing===''),clean:filled&&(!m||m.strictRepeats.length===0),both:filled&&!m,
      missing:m?m.missing:'',start:r.startMs,first:filled?r.firstFillMs:null,qualified:filled&&!m?r.engineQualifiedMs:null,step:r.maxStepMs,rss:r.peakRssMb,
      check:confirmed.has(key)?'confirmed':refuted.has(key)?'REFUTED':unconfirmed.has(key)?'not confirmed':''};
  });
  return {tag,rows,quality:filledAll?quality/filledAll:null,weak:filledAll?weak/filledAll:null,sha};
}
const quant=(a,q)=>{a=a.filter(v=>v!==null&&v!==undefined).sort((x,y)=>x-y);return a.length?a[Math.min(a.length-1,Math.floor(a.length*q))]:null;};
const ms=v=>v===null?'none':v.toLocaleString('en-US')+' ms';
function row(name,X,all){
  const n=X.length,c=f=>X.filter(f).length,pct=v=>v+' ('+(100*v/n).toFixed(1)+'%)';
  const imp=X.filter(r=>r.impossible);
  return `| ${name} | ${n} | ${ms(quant(X.map(r=>r.start),0.5))} | ${pct(c(r=>r.filled))} | ${c(r=>r.pangram)} | ${c(r=>r.clean)} | ${pct(c(r=>r.both))} | ${ms(quant(X.map(r=>r.first),0.5))} | ${ms(quant(X.map(r=>r.first),0.95))} | ${ms(quant(X.map(r=>r.qualified),0.5))} | ${Math.max(...X.map(r=>r.step))} ms | ${all&&all.quality!==null?all.quality.toFixed(1):''} | ${all&&all.weak!==null?all.weak.toFixed(1):''} | ${imp.length}${imp.length?' ('+imp.filter(r=>r.check==='confirmed').length+' confirmed, '+imp.filter(r=>r.check==='REFUTED').length+' refuted)':''} | ${Math.max(...X.map(r=>r.rss))} MB |`;
}
const B=load(baseTag),C=load(candTag);
let partial=false;
if(common){
  const bk=new Set(B.rows.map(r=>r.key)),ck=new Set(C.rows.map(r=>r.key));
  partial=bk.size!==ck.size||[...bk].some(k=>!ck.has(k));
  if(partial){
    console.error(`${baseTag}: ${B.rows.length} runs, ${candTag}: ${C.rows.length} runs; comparing the ${B.rows.filter(r=>ck.has(r.key)).length} runs both hold`);
    B.rows=B.rows.filter(r=>ck.has(r.key));C.rows=C.rows.filter(r=>bk.has(r.key));B.quality=B.weak=C.quality=C.weak=null;
  }
}
console.log(`### ${title}\n`);
console.log(`Base \`${baseTag}\` (engine ${B.sha.slice(0,12)}), candidate \`${candTag}\` (engine ${C.sha.slice(0,12)}).\n`);
console.log('| Engine | Runs | Median start call | Filled | Pangram | No strict repeat | Both | Median first fill | p95 first fill | Median time to qualify | Largest step | Mean quality | Weak answers per fill | Reported impossible | Peak RSS |');
console.log('|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|');
console.log(row('base, all seeds',B.rows,B));console.log(row('candidate, all seeds',C.rows,C));
for(const seed of [...new Set(C.rows.map(r=>r.seed))].sort()){
  console.log(row('base, seed '+seed,B.rows.filter(r=>r.seed===seed)));console.log(row('candidate, seed '+seed,C.rows.filter(r=>r.seed===seed)));
}
const bm=new Map(B.rows.map(r=>[r.key,r]));
const word=r=>!r?'not run':r.impossible?'impossible'+(r.check?' ('+r.check+')':''):!r.filled?'no fill':r.both?'both':'lacks '+(r.missing||'(repeat)');
let gained=0,lost=0;const changes=[];
for(const r of C.rows){const b=bm.get(r.key);if(!b)continue;if(r.both&&!b.both){gained++;changes.push('+ '+r.key+': '+word(b)+' -> both');}if(!r.both&&b.both){lost++;changes.push('- '+r.key+': both -> '+word(r));}}
const fg=C.rows.filter(r=>r.filled&&bm.get(r.key)&&!bm.get(r.key).filled).map(r=>r.key),fl=C.rows.filter(r=>!r.filled&&bm.get(r.key)&&bm.get(r.key).filled).map(r=>r.key);
if(partial)console.log('\nOnly the runs that both result sets hold are compared; mean quality and weak answers per fill are not shown for a part of a result file.');
console.log(`\nRuns that meet both requirements with the candidate and not with base: ${gained}. The reverse: ${lost}.`);
console.log(`Runs filled by the candidate and not by base: ${fg.length}${fg.length?' ('+fg.join(', ')+')':''}. The reverse: ${fl.length}${fl.length?' ('+fl.join(', ')+')':''}.`);
{
  // Times on the runs both engines filled (and both qualified): the table's medians are over each engine's own fills,
  // so an engine that fills harder layouts shows later medians there for that reason alone.
  const med=a=>quant(a,0.5);
  const bf=C.rows.filter(r=>r.filled&&bm.get(r.key)&&bm.get(r.key).filled),bq=C.rows.filter(r=>r.both&&bm.get(r.key)&&bm.get(r.key).both);
  console.log(`First fill on the ${bf.length} runs both filled: base median ${ms(med(bf.map(r=>bm.get(r.key).first)))}, candidate median ${ms(med(bf.map(r=>r.first)))}; candidate later on ${bf.filter(r=>r.first>bm.get(r.key).first).length}, earlier on ${bf.filter(r=>r.first<bm.get(r.key).first).length}.`);
  console.log(`Time to qualify on the ${bq.length} runs both qualified: base median ${ms(med(bq.map(r=>bm.get(r.key).qualified)))}, candidate median ${ms(med(bq.map(r=>r.qualified)))}; candidate later on ${bq.filter(r=>r.qualified>bm.get(r.key).qualified).length}, earlier on ${bq.filter(r=>r.qualified<bm.get(r.key).qualified).length}.`);
}
if(list){
  console.log('\nPer layout (base -> candidate, one entry per seed):\n');
  const ids=[...new Set(C.rows.map(r=>r.id))];
  for(const id of ids){
    const parts=C.rows.filter(r=>r.id===id).sort((a,b)=>a.seed-b.seed).map(r=>`seed ${r.seed}: ${word(bm.get(r.key))} -> ${word(r)}${r.first!==null?' (first fill '+r.first+' ms'+(r.qualified!==null?', qualified '+r.qualified+' ms':'')+')':''}`);
    console.log(`- ${id}: ${parts.join('; ')}`);
  }
}
