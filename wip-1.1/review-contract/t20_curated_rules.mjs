// Item 4. Which rule of curatedAccepts decides each answer, and how many answers each rule decides.
// Membership is checked against the unpatched bundle's `eligibility` op first, so the probe's rule
// attribution is known to agree with the shipped build.
import {engine,banned,data} from './lib.mjs';
import {probeEngine} from './probe.mjs';
import fs from 'node:fs';
const real=engine();
const p=probeEngine();
const all=JSON.parse(fs.readFileSync('/home/user/work/review-contract/allwords.json','utf8'));
const bannedSet=new Set(banned.map(w=>w.toUpperCase().replace(/[^A-Z]/g,'')));
const clean=all.filter(([w,s])=>s>=50&&!bannedSet.has(w)).map(x=>x[0]);
// 1. agreement between the probe's rule() and the shipped eligibility
const shipped=new Set();
for(let i=0;i<clean.length;i+=20000)for(const r of real({op:'eligibility',words:clean.slice(i,i+20000),banned,profile:'curated'}).words)if(r.eligible)shipped.add(r.word);
let disagree=0;const byRule=new Map();const rows=[];
for(const w of clean){
  const rule=p.probe.rule(w);const inn=rule.startsWith('in');
  if(inn!==shipped.has(w))disagree++;
  const key=rule.replace(/Zipf [\d.]+/,'Zipf n').replace(/"[^"]*"/,'"..."').replace(/listed word [A-Z]+/,'listed word X').replace(/phrase Zipf n/,'phrase Zipf n');
  byRule.set(key,(byRule.get(key)||0)+1);
  rows.push({w,rule,inn,z:p.probe.zipf(w),s:p.probe.score(w),fam:p.probe.familiar(w)});
}
console.log('Clean answers',clean.length,'shipped Curated',shipped.size,'rule attribution disagreements',disagree);
console.log('rule sizes',JSON.stringify(p.probe.counts()));
for(const [k,n] of [...byRule].sort((a,b)=>b[1]-a[1]))console.log(String(n).padStart(7),k);
// by length
const len={};for(const r of rows){const L=Math.min(r.w.length,9);len[L]=len[L]||{clean:0,curated:0};len[L].clean++;if(r.inn)len[L].curated++;}
console.log('by length (9 = 9 and over)',JSON.stringify(len));
// user bans win, including over the restore list and Familiar
const probeWords=['OBOE','EON','QUIP','VEX','ZITI','JINX','EPEE','CORA','INA','LILI','YASIR'];
const el=(extra)=>Object.fromEntries(real({op:'eligibility',words:probeWords,...extra}).words.map(r=>[r.word,r.eligible]));
console.log('Curated            ',JSON.stringify(el({banned,profile:'curated'})));
console.log('Curated + bans     ',JSON.stringify(el({banned:[...banned,'oboe','Quip','Z-I-T-I'],profile:'curated'})));
console.log('Curated + advanced ',JSON.stringify(el({banned,profile:'curated',advanced:true})));
console.log('Curated + preferred CORA, discouraged OBOE',JSON.stringify(el({banned,profile:'curated',ratings:{preferred:['CORA'],discouraged:['OBOE']}})));
fs.writeFileSync('/home/user/work/review-contract/curated_rows.json',JSON.stringify(rows));
