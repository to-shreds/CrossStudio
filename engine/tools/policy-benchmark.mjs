// Policy search benchmark (CrossStudio 1.0). Runs catalog layouts with fixed seeds through the
// production engine bundle on the host and records first-fill time, time to a fill that meets the
// requirements, and the final fill's coverage, repeats and editorial score. Host Node/V8 only; it
// is not a phone measurement. Usage:
//   node engine/tools/policy-benchmark.mjs --layouts a,b --seeds 1,2 --intensity quick --budget 20000
//     [--pangram require] [--duplication require] [--legacy] [--out file.json]
import fs from 'node:fs';
import vm from 'node:vm';
const root=new URL('../../',import.meta.url);
const arg=(name,fallback)=>{const i=process.argv.indexOf('--'+name);return i>0?process.argv[i+1]:fallback;};
const flag=name=>process.argv.includes('--'+name);
const source=fs.readFileSync(new URL('engine/dist/crossword-engine.js',root),'utf8');
const data=n=>fs.readFileSync(new URL('data/'+n,root),'utf8');
const catalog=JSON.parse(fs.readFileSync(new URL('fixtures/layout-catalog.json',root),'utf8')).templates;
const banned=data('default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
const load={op:'loadDictionary',text:data('wordlist.txt'),qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt'),familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt')};
// Every run gets a fresh engine, so no run inherits an earlier fill or cache.
let call;
function fresh(){
  const ctx=vm.createContext({});vm.runInContext(source,ctx);
  call=a=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(a)));
  const loaded=call(load);if(!loaded.ok)throw Error(loaded.error);
}
const layouts=arg('layouts','open-15-2').split(',');
const seeds=arg('seeds','1').split(',').map(Number);
const intensity=arg('intensity','balanced'),budget=Number(arg('budget','30000'));
const legacy=flag('legacy');
// The app's 1.0 defaults: familiar vocabulary, minimum score 50, rare letters JKQVXZ with a target of 2.
const allWords=flag('all-words');
const policy={pangram:arg('pangram','require'),duplication:arg('duplication','require'),intensity,budgetMs:budget,rareLetters:'JKQVXZ',rareTarget:2};
const results=[];
for(const id of layouts)for(const seed of seeds){
  const L=catalog.find(t=>t.id===id);if(!L)throw Error('Unknown layout '+id);
  const cells=L.rows.flatMap(r=>r.split('').map(c=>c==='#'?'.':' '));
  fresh();
  const began=Date.now(),cpu0=process.cpuUsage();let peakRss=process.memoryUsage().rss,firstSolution=null,firstQualifiedSolution=null,steps=0;
  let s=call({op:'start',revision:1,width:L.width,height:L.height,cells,minScore:50,familiarOnly:!allWords,advanced:!legacy||flag('legacy-advanced'),banned,seed,...(legacy?{}:{policy})});
  let first=null,firstQualified=null,serials=0,last=-1,monotonic=true,prev=null;
  // The legacy path is measured the way the app runs it: 10 s of optimizing after the first fill.
  while(s.searching){
    s=call({op:'step',revision:1,budgetMs:20});
    const now=Date.now()-began;
    if(s.solution&&first===null){first=now;firstSolution=s.solution;}
    if((++steps%50)===0)peakRss=Math.max(peakRss,process.memoryUsage().rss);
    if(legacy&&first!==null&&now-first>=10000)break;
    if(!legacy&&now>budget+60000)break;
    if(s.resultSerial!==last&&s.solution){
      last=s.resultSerial;serials++;
      if(s.policy){
        if(s.policy.qualifies&&firstQualified===null){firstQualified=now;firstQualifiedSolution=s.solution;}
        if(prev&&better(prev,s.policy))monotonic=false;
        prev=s.policy;
      }
    }
  }
  const cpu=process.cpuUsage(cpu0),totalMs=Date.now()-began;peakRss=Math.max(peakRss,process.memoryUsage().rss);
  const report=s.solution?call({op:'policyReport',policy:{...policy},solution:s.solution}).policy:null;
  const initial=firstSolution?call({op:'policyReport',policy:{...policy},solution:firstSolution}).policy:null;
  const firstQ=firstQualifiedSolution?call({op:'policyReport',policy:{...policy},solution:firstQualifiedSolution}).policy:null;
  results.push({layout:id,size:L.width,seed,legacy,intensity:legacy?null:intensity,budgetMs:legacy?null:budget,
    state:s.state,policyState:s.policyState||null,reason:s.policyReason||null,firstFillMs:first,firstQualifiedMs:firstQualified,
    totalMs,cpuMs:Math.round((cpu.user+cpu.system)/1000),peakRssMb:Math.round(peakRss/1048576),improvements:serials,monotonic,visits:s.candidateVisits,
    qualifies:report?report.qualifies:false,missing:report?report.pangram.missing.join(''):null,
    rareDeficits:report?Object.keys(report.pangram.rareDeficits).length:null,strict:report?report.duplication.strictConflicts:null,
    advisories:report?report.duplication.advisories:null,conflicts:report?report.duplication.strict.map(c=>c.key+':'+c.answers.map(a=>a.word).join('/')):null,averageQuality:report?report.averageValue:null,objective:report?report.objective:null,
    weak:report?report.weakAnswers.length:null,stats:s.policyStats||null,
    initial:initial?{qualifies:initial.qualifies,missing:initial.pangram.missing.join(''),strict:initial.duplication.strictConflicts,averageQuality:initial.averageValue,objective:initial.objective}:null,
    firstQualifiedFill:firstQ?{averageQuality:firstQ.averageValue,objective:firstQ.objective}:null});
  const r=results[results.length-1];
  console.error([r.layout,r.seed,r.state,r.policyState,'first',r.firstFillMs,'qualified',r.firstQualifiedMs,'q',r.averageQuality,'missing',r.missing,'strict',r.strict,(r.conflicts||[]).join(' ')].join(' '));
}
// Independent ranking rule (requirements, missing letters, clear repeats, score) for the monotonic check.
function better(a,b){
  if(a.qualifies!==b.qualifies)return a.qualifies;
  if(a.rankMissing!==b.rankMissing)return a.rankMissing<b.rankMissing;
  if(a.rankStrict!==b.rankStrict)return a.rankStrict<b.rankStrict;
  return a.objective>b.objective+1e-9;
}
const out=arg('out',null);
const pct=(xs,p)=>{const v=xs.filter(x=>x!=null).sort((a,b)=>a-b);return v.length?v[Math.min(v.length-1,Math.ceil(p*v.length)-1)]:null;};
const mean=xs=>{const v=xs.filter(x=>x!=null);return v.length?Math.round(v.reduce((a,b)=>a+b,0)/v.length*10)/10:null;};
const aggregate={runs:results.length,completed:results.filter(r=>r.firstFillMs!=null).length,qualified:results.filter(r=>r.qualifies).length,
  firstFillMs:{median:pct(results.map(r=>r.firstFillMs),.5),p95:pct(results.map(r=>r.firstFillMs),.95)},
  firstQualifiedMs:{median:pct(results.map(r=>r.firstQualifiedMs),.5),p95:pct(results.map(r=>r.firstQualifiedMs),.95)},
  totalMs:{median:pct(results.map(r=>r.totalMs),.5),p95:pct(results.map(r=>r.totalMs),.95)},
  initialQuality:mean(results.map(r=>r.initial&&r.initial.averageQuality)),finalQuality:mean(results.map(r=>r.averageQuality)),
  firstQualifiedQuality:mean(results.map(r=>r.firstQualifiedFill&&r.firstQualifiedFill.averageQuality)),
  improvedOverFirstQualified:results.filter(r=>r.firstQualifiedFill&&r.objective>r.firstQualifiedFill.objective+1e-9).length,
  improvedOverInitial:results.filter(r=>r.initial&&r.objective!=null&&r.objective>r.initial.objective+1e-9).length,
  allMonotonic:results.every(r=>r.monotonic),peakRssMb:Math.max(0,...results.map(r=>r.peakRssMb)),meanCpuMs:mean(results.map(r=>r.cpuMs))};
const summary={tool:'engine/tools/policy-benchmark.mjs',node:process.version,host:'cloud session host (not a phone)',vocabulary:allWords?'all words, minimum score 50':'familiar words (app default), minimum score 50',scoring:legacy&&!flag('legacy-advanced')?'Standard':'Advanced',policy:legacy?'legacy (no policy)':policy,aggregate,runs:results};
if(out)fs.writeFileSync(out,JSON.stringify(summary,null,1));
else console.log(JSON.stringify(summary,null,1));
