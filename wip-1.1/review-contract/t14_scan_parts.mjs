// Scan C: answers split by the classifier's own splitter (no WordNet phrase) whose parts became
// strict keys. Scan D: WordNet-phrase splits of answers that are also ordinary single words.
// Scan E: single-token compounds of two common words, which get no parts at all.
import fs from 'node:fs';
const rows=JSON.parse(fs.readFileSync('/home/user/work/review-contract/keys.json','utf8'));
const by=new Map(rows.map(r=>[r.w,r]));
const zipf=new Map(rows.filter(r=>r.z!==null).map(r=>[r.w,r.z]));
const tok=new Map();for(const line of fs.readFileSync('/home/user/CrossStudio/data/quality-tokens.txt','utf8').split(/\r?\n/)){if(!line||line.startsWith('#'))continue;const [w,v]=line.split(';');tok.set(w,Number(v)/10);}
const cur=rows.filter(r=>r.u);
const partKeys=r=>r.strict.filter(k=>k!==r.w&&k.length<r.w.length);
// C
const c=cur.filter(r=>!r.l&&r.z===null&&partKeys(r).length>0&&r.strict.includes(r.w));
console.log('Scan C: Curated answers with strict part keys from the splitter (no WordNet phrase, not a listed token):',c.length);
// suspicious: short answers (5-7 letters) or a part of exactly 3 letters
const short=c.filter(r=>r.w.length<=6);
console.log('  of 5-6 letters:',short.length);
console.log(short.slice(0,400).map(r=>r.w+'{'+partKeys(r).join('+')+'}').join(' '));
// D
const d=cur.filter(r=>r.l&&r.z!==null&&partKeys(r).length>0).sort((a,b)=>b.z-a.z);
console.log('\nScan D: Curated answers that are listed single tokens AND WordNet phrases, split into strict parts:',d.length);
console.log(d.slice(0,150).map(r=>r.w+'('+r.z+'){'+r.l+'}').join(' '));
// E
const e=[];
for(const r of cur){
  if(r.l||r.z===null||r.w.length<6)continue;
  if(partKeys(r).length||r.adv.length)continue;
  for(let i=3;i<=r.w.length-3;i++){const a=r.w.slice(0,i),b=r.w.slice(i);
    if((tok.get(a)||0)>=4&&(tok.get(b)||0)>=4&&by.has(a)&&by.has(b)){e.push({w:r.w,a,b,z:r.z});break;}}
}
e.sort((x,y)=>y.z-x.z);
console.log('\nScan E: Curated single-token answers that are two common words (each Zipf 4+) run together, with no strict or advisory part keys:',e.length);
console.log(e.slice(0,260).map(x=>x.w+'='+x.a+'+'+x.b).join(' '));
