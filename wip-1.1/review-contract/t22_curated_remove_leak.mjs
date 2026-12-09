// Item 4. Does anything on the [remove] list come back in another form? Membership from the shipped
// bundle's `eligibility` op under Curated and under Curated + Advanced.
import {engine,banned,data} from './lib.mjs';
import {probeEngine} from './probe.mjs';
import fs from 'node:fs';
const real=engine();const p=probeEngine();
const lines=data('curated-rules.txt').split(/\r?\n/).map(s=>s.trim());
const remove=lines.slice(lines.indexOf('[remove]')+1,lines.indexOf('[restore]')).filter(s=>s&&!s.startsWith('#'));
const all=new Map(JSON.parse(fs.readFileSync('/home/user/work/review-contract/allwords.json','utf8')));
const forms=w=>[w+'S',w+'ES',w+'ED',w+'D',w+'ING',w.replace(/Y$/,'IES'),w.replace(/E$/,'ING')].filter(f=>f!==w&&all.has(f)&&all.get(f)>=50);
const cand=[];for(const w of remove)for(const f of forms(w))cand.push([w,f]);
const check=(extra)=>new Map(real({op:'eligibility',words:[...remove,...cand.map(c=>c[1])],banned,profile:'curated',...extra}).words.map(r=>[r.word,r.eligible]));
const plain=check({}),adv=check({advanced:true});
console.log('remove list entries',remove.length,'; any eligible under Curated:',remove.filter(w=>plain.get(w)).length,'; under Curated + Advanced:',remove.filter(w=>adv.get(w)).length);
console.log('forms of removed answers that are Clean answers:',cand.length);
for(const [w,f] of cand)console.log(' ',w,'->',f,plain.get(f)?'IN ':'OUT',p.probe.rule(f));
