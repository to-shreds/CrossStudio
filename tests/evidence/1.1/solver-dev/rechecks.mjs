// Lists every run of one result set with the engine's verdict and, for an impossibility claim,
// the independent evaluator's check of it.
// Usage: node rechecks.mjs <dir> <tag> [<long tag>]
// Reads <dir>/<tag>-<k>.json and <dir>/<tag>.eval.json. When <dir>/<tag>.evallong.json exists
// (the evaluator run again with a longer limit for its own search, see README.md), its verdict
// is listed beside the first one.
import fs from 'node:fs';
const [dir,tag]=process.argv.slice(2);
const runs=[];
for(let k=0;k<8;k++){const f=`${dir}/${tag}-${k}.json`;if(fs.existsSync(f))runs.push(...JSON.parse(fs.readFileSync(f,'utf8')).results);}
function verdicts(file){
  const out=new Map();
  if(!fs.existsSync(file))return null;
  const ev=JSON.parse(fs.readFileSync(file,'utf8')).summaries;
  const judged=ev.reduce((n,s)=>n+s.runs,0);
  if(judged!==runs.length)throw Error(`${file}: ${runs.length} runs recorded but ${judged} evaluated; evaluate again`);
  for(const s of ev){
    if(s.invalidFills)throw Error(file+': the evaluator found invalid fills');
    for(const c of s.impossibleConfirmed)out.set(c.id+'@'+c.seed,'confirmed ('+c.how+')');
    for(const c of s.impossibleRefuted)out.set(c.id+'@'+c.seed,'REFUTED ('+c.how+')');
    for(const c of s.impossibleNotConfirmedHere)out.set(c.id+'@'+c.seed,'not confirmed ('+c.why+')');
    for(const m of s.filledNotQualifying)out.set(m.id+'@'+m.seed,'lacks '+(m.missing||'nothing')+(m.strictRepeats.length?', strict repeats '+m.strictRepeats.length:''));
  }
  return out;
}
const first=verdicts(`${dir}/${tag}.eval.json`)||new Map(),long=verdicts(`${dir}/${tag}.evallong.json`);
const evaluated=fs.existsSync(`${dir}/${tag}.eval.json`);
const ms=v=>v===null||v===undefined?'none':v.toLocaleString('en-US')+' ms';
let claims=0,confirmed=0,refuted=0,filled=0,none=0;
const lines=[];
for(const r of runs){
  const key=r.id+'@'+r.seed;
  let text;
  if(r.state==='impossible'){
    claims++;
    const proof=(r.impossibleBecause||[]).map(d=>d.type+(d.area?' on an area of '+d.cells.length+' squares':d.letters?' '+d.letters.join(''):'')).join('; ')||r.reason;
    const v=first.get(key)||'not checked',v2=long?long.get(key):null;
    if(v.startsWith('confirmed')||(v2&&v2.startsWith('confirmed')))confirmed++;
    if(v.startsWith('REFUTED')||(v2&&v2.startsWith('REFUTED')))refuted++;
    text=`reported impossible after ${ms(r.totalMs)} (${proof}); evaluator: ${v}${v2&&v2!==v?'; evaluator with the longer limit: '+v2:''}`;
  }else if(r.solution){
    filled++;
    const v=first.get(key);
    text=`filled (first fill ${ms(r.firstFillMs)}), ${v?v:evaluated?'meets both requirements':'engine reports '+r.policyState}`;
  }else{
    none++;
    text=`no fill and no proof in ${ms(r.totalMs)} (${r.reason}; the proof attempt had ${ms(r.stats&&r.stats.prove?r.stats.prove[2]:null)})`;
  }
  lines.push(`- ${r.id}${r.required?' (required words)':''}, seed ${r.seed}: ${text}; largest step ${r.maxStepMs} ms`);
}
if(!evaluated)console.log(`The evaluator was not run on \`${tag}\`: what follows is the engine's own report.\n`);
console.log(`Result set \`${tag}\`: ${runs.length} runs, ${filled} filled, ${claims} reported impossible (${confirmed} confirmed by the evaluator's own search, ${refuted} refuted, ${claims-confirmed-refuted} neither), ${none} ended without a fill and without a proof.\n`);
console.log(lines.join('\n'));
