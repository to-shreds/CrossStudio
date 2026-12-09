// Item 4. User bans and the Curated profile on the 1.1 search paths: a fresh fill, a fill started
// from hints that hold banned and non-Curated answers, the kept alternatives, the candidate list,
// and the legacy path (no "solver":2) for comparison. Membership is asked of a second engine
// instance, so the check does not depend on the instance that searched.
import {engine,run,catalog,cellsOf,banned,answers} from './lib.mjs';
const c=catalog().find(x=>x.id==='themed-daily-15-021');const cells=cellsOf(c);
const call=engine(),judge=engine();
const pol={pangram:'require',duplication:'require',intensity:'quick',budgetMs:5000};
const base={op:'start',solver:2,width:15,height:15,cells,seed:3,profile:'curated',advanced:true,policy:pol};
const inProfile=(words,bans)=>new Map(judge({op:'eligibility',words,banned:bans,profile:'curated',advanced:true}).words.map(r=>[r.word,r.eligible]));
const check=(label,solution,bans)=>{const words=answers(solution,15,15).map(a=>a.word);const ok=inProfile(words,bans);const bad=words.filter(w=>!ok.get(w));const hit=words.filter(w=>bans.map(b=>b.toUpperCase()).includes(w));
  console.log(label.padEnd(58),'answers',words.length,'outside Curated-with-bans:',bad.length,bad.slice(0,5).join(' '),'| banned answers present:',hit.length,hit.join(' '));};
// 1. a first fill, then ban eight of its answers and fill again from that fill as hints
call({...base,revision:1,banned});let s=run(call,1);
check('1. fresh Curated fill',s.solution,banned);
const first=s.solution,words=answers(first,15,15).map(a=>a.word);
const extra=words.filter(w=>w.length>=4).slice(0,8),bans2=[...banned,...extra.map(w=>w.toLowerCase())];
call({...base,revision:2,banned:bans2,hints:first});s=run(call,2);
check('2. refill from hints holding 8 newly banned answers',s.solution,bans2);
console.log('   newly banned:',extra.join(' '),'| state',s.state,s.policyState);
const alts=call({op:'alternatives',revision:2}).alternatives;
alts.forEach((a,k)=>check('   alternative '+(k+1),a.solution,bans2));
// 3. candidates for the first Across answer of each banned word's length
const cand=call({op:'candidates',revision:2,cell:0,direction:0,limit:200});
const cw=cand.candidates.map(x=>x.word),okc=inProfile(cw,bans2);
console.log('3. candidates for 1 Across:',cand.total,'listed',cw.length,'outside Curated-with-bans:',cw.filter(w=>!okc.get(w)).length);
// 4. hints taken from a Clean fill (answers outside Curated) under a Curated request
call({...base,revision:3,banned,profile:undefined});const clean=run(call,3).solution;
const cleanWords=answers(clean,15,15).map(a=>a.word),okClean=inProfile(cleanWords,banned);
call({...base,revision:4,banned,hints:clean});s=run(call,4);
check('4. Curated refill from a Clean fill ('+cleanWords.filter(w=>!okClean.get(w)).length+' answers outside Curated in the hints)',s.solution,banned);
// 5. the same hints through warmSolution (the 1.0 argument name)
call({...base,revision:5,banned:bans2,warmSolution:first});s=run(call,5);
check('5. refill with warmSolution holding banned answers',s.solution,bans2);
// 6. legacy path (no solver 2), Curated with the bans
call({...base,solver:undefined,revision:6,banned:bans2,warmSolution:first,policy:{...pol,budgetMs:4000}});s=run(call,6);
if(s.solution)check('6. legacy path, Curated with bans',s.solution,bans2);else console.log('6. legacy path: no fill,',s.state);
