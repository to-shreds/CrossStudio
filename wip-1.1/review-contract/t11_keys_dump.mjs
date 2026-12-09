// Dump the classifier's strict and advisory keys for every Clean answer (score 50+, default
// exclusions applied), with Curated/Familiar membership and the frequency model's value, so the
// scans that follow can run without the engine.
import {engine,data,banned} from './lib.mjs';
import fs from 'node:fs';
const call=engine();
const all=data('wordlist.txt').split(/\r?\n/).filter(Boolean).map(l=>l.split(';')).map(([w,s])=>[w,Number(s)]);
const words=all.map(x=>x[0]);
const mark=(extra)=>{const out=new Set();for(let i=0;i<words.length;i+=20000)for(const r of call({op:'eligibility',words:words.slice(i,i+20000),banned,...extra}).words)if(r.eligible)out.add(r.word);return out;};
const clean=mark({}),familiar=mark({familiarOnly:true}),curated=mark({profile:'curated'});
console.log('clean',clean.size,'familiar',familiar.size,'curated',curated.size);
const zipf=new Map();for(const line of data('quality-tokens.txt').split(/\r?\n/)){if(!line||line.startsWith('#'))continue;const [w,v]=line.split(';');zipf.set(w,Number(v)/10);}
const lemma=new Map();for(const line of data('phrase-lemmas.txt').split(/\r?\n/)){if(!line||line.startsWith('#'))continue;const p=line.trim().split(' ');lemma.set(p.join(''),p);}
const list=all.filter(x=>x[1]>=40);   // keys for everything the engine can know at Broader
const out=[];
const t=Date.now();
for(let i=0;i<list.length;i+=120){
  const chunk=list.slice(i,i+120).map(x=>x[0]);
  const r=call({op:'wordFamilies',words:chunk});
  if(!r.ok)throw Error(r.error);
  r.keys.forEach((k,j)=>{const w=chunk[j];out.push({w,s:list[i+j][1],c:clean.has(w)?1:0,f:familiar.has(w)?1:0,u:curated.has(w)?1:0,z:zipf.get(w)??null,l:lemma.has(w)?lemma.get(w).join(' '):null,strict:k.strict,adv:k.advisory});});
}
console.log('keys for',out.length,'answers in',Date.now()-t,'ms');
fs.writeFileSync('/home/user/work/review-contract/keys.json',JSON.stringify(out));
fs.writeFileSync('/home/user/work/review-contract/allwords.json',JSON.stringify(all));
