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
const load={op:'loadDictionary',text:data('wordlist.txt'),qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt')};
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
const policy={pangram:arg('pangram','require'),duplication:arg('duplication','require'),intensity,budgetMs:budget};
const results=[];
for(const id of layouts)for(const seed of seeds){
  const L=catalog.find(t=>t.id===id);if(!L)throw Error('Unknown layout '+id);
  const cells=L.rows.flatMap(r=>r.split('').map(c=>c==='#'?'.':' '));
  fresh();
  const began=Date.now();
  let s=call({op:'start',revision:1,width:L.width,height:L.height,cells,advanced:true,banned,seed,...(legacy?{}:{policy})});
  let first=null,firstQualified=null,serials=0,last=-1,monotonic=true,prev=null;
  // The legacy path is measured the way the app runs it: 10 s of optimizing after the first fill.
  while(s.searching){
    s=call({op:'step',revision:1,budgetMs:20});
    const now=Date.now()-began;
    if(s.solution&&first===null)first=now;
    if(legacy&&first!==null&&now-first>=10000)break;
    if(!legacy&&now>budget+60000)break;
    if(s.resultSerial!==last&&s.solution){
      last=s.resultSerial;serials++;
      if(s.policy){
        if(s.policy.qualifies&&firstQualified===null)firstQualified=now;
        if(prev&&better(prev,s.policy))monotonic=false;
        prev=s.policy;
      }
    }
  }
  const report=s.solution?call({op:'policyReport',policy:{...policy},solution:s.solution}).policy:null;
  results.push({layout:id,size:L.width,seed,legacy,intensity:legacy?null:intensity,budgetMs:legacy?null:budget,
    state:s.state,policyState:s.policyState||null,reason:s.policyReason||null,firstFillMs:first,firstQualifiedMs:firstQualified,
    totalMs:Date.now()-began,improvements:serials,monotonic,visits:s.candidateVisits,
    qualifies:report?report.qualifies:false,missing:report?report.pangram.missing.join(''):null,
    rareDeficits:report?Object.keys(report.pangram.rareDeficits).length:null,strict:report?report.duplication.strictConflicts:null,
    advisories:report?report.duplication.advisories:null,conflicts:report?report.duplication.strict.map(c=>c.key+':'+c.answers.map(a=>a.word).join('/')):null,averageQuality:report?report.averageValue:null,objective:report?report.objective:null,
    weak:report?report.weakAnswers.length:null,stats:s.policyStats||null});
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
const summary={tool:'engine/tools/policy-benchmark.mjs',node:process.version,policy:legacy?'legacy (no policy)':policy,runs:results};
if(out)fs.writeFileSync(out,JSON.stringify(summary,null,1));
else console.log(JSON.stringify(summary,null,1));
