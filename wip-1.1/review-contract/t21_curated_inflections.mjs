// Item 4. Rule 7 of the Curated gate (adapter.js 105) admits an inflection when its base is listed
// by the frequency model (4+ letters, Zipf 2+), not when its base is itself a Curated answer.
// So: (a) plain inflections of Curated answers that Curated rejects, (b) inflections Curated admits
// although it rejects the base. Membership is from the shipped bundle's `eligibility` op.
import {engine,banned} from './lib.mjs';
import {probeEngine} from './probe.mjs';
import fs from 'node:fs';
const real=engine();
const p=probeEngine();
const rows=JSON.parse(fs.readFileSync('/home/user/work/review-contract/curated_rows.json','utf8'));
const cur=new Set(rows.filter(r=>r.inn).map(r=>r.w)),clean=new Set(rows.map(r=>r.w));
const named=['OBOE','OBOES','EON','EONS','QUIP','QUIPS','VEX','VEXES','VEXED','ZITI','ZITIS','JINX','JINXES','JINXED','EPEE','EPEES','QTIP','QTIPS','ADZE','ADZES','JETE','JETES','JILT','JILTS','JUDD','JUDDS','THEA','THEAS','HOJO','HOJOS','AXE','AXES','AXED','EMU','EMUS','GNU','GNUS'];
const el=Object.fromEntries(real({op:'eligibility',words:named,banned,profile:'curated'}).words.map(r=>[r.word,r.eligible]));
for(const w of named)console.log(w.padEnd(8),el[w]?'IN ':'OUT',clean.has(w)?'':'(not a Clean answer) ',p.probe.rule(w));
// (a) rejected Clean answers that are a regular S / ES / ED / D / ING form of a Curated answer
const simple=w=>{const out=[];
  if(w.endsWith('S')&&!/(SS|US|IS)$/.test(w)){out.push(w.slice(0,-1));if(w.endsWith('ES'))out.push(w.slice(0,-2));if(w.endsWith('IES'))out.push(w.slice(0,-3)+'Y');}
  if(w.endsWith('ED')){out.push(w.slice(0,-2),w.slice(0,-1));if(w.endsWith('IED'))out.push(w.slice(0,-3)+'Y');if(w.length>4&&w[w.length-3]===w[w.length-4])out.push(w.slice(0,-3));}
  if(w.endsWith('ING')){out.push(w.slice(0,-3),w.slice(0,-3)+'E');if(w.length>5&&w[w.length-4]===w[w.length-5])out.push(w.slice(0,-4));}
  return out.filter(b=>b.length>=3);};
const a=[];for(const r of rows){if(r.inn)continue;const base=simple(r.w).find(b=>cur.has(b));if(base)a.push([r.w,base,r.rule]);}
const byLen={};for(const [w] of a){const L=Math.min(w.length,8);byLen[L]=(byLen[L]||0)+1;}
console.log('\n(a) rejected answers that are a regular form of a Curated answer:',a.length,'by length (8 = 8 and over)',JSON.stringify(byLen));
console.log('4 letters:',a.filter(x=>x[0].length===4).map(x=>x[0]+'<'+x[1]+'>').join(' '));
console.log('5 letters:',a.filter(x=>x[0].length===5).map(x=>x[0]+'<'+x[1]+'>').join(' '));
console.log('6 letters (first 120):',a.filter(x=>x[0].length===6).slice(0,120).map(x=>x[0]+'<'+x[1]+'>').join(' '));
// (b) admitted by rule 7 although the base is not a Curated answer
const b=rows.filter(r=>r.inn&&/inflection/.test(r.rule)).map(r=>[r.w,r.rule.match(/listed word (\w+)/)[1]]).filter(([w,base])=>!cur.has(base));
console.log('\n(b) admitted by rule 7 with a base outside Curated:',b.length,'; base is a Clean answer that Curated rejects:',b.filter(x=>clean.has(x[1])).length);
console.log(b.filter(x=>clean.has(x[1])).map(x=>x[0]+'<'+x[1]+'>').join(' '));
