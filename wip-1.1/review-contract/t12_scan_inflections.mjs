// Scan A: regular inflection pairs of Curated answers that the classifier does not link at all.
// Scan B: pairs it links as strict "forms" although the longer word is far more common than the
// supposed base (a sign that the base is an unrelated entry).
import fs from 'node:fs';
const rows=JSON.parse(fs.readFileSync('/home/user/work/review-contract/keys.json','utf8'));
const by=new Map(rows.map(r=>[r.w,r]));
const cur=rows.filter(r=>r.u);
const V=/[AEIOU]/,C=/[^AEIOU]/;
function forms(w){
  const out=[],n=w.length,last=w[n-1],prev=w[n-2];
  if(/(S|X|Z|CH|SH)$/.test(w))out.push([w+'ES','plural']);else if(last==='Y'&&C.test(prev))out.push([w.slice(0,-1)+'IES','plural']);else if(last==='O')out.push([w+'ES','plural -OES'],[w+'S','plural']);else out.push([w+'S','plural']);
  if(last==='E'){out.push([w+'D','past'],[w.slice(0,-1)+'ING','gerund']);}
  else if(last==='Y'&&C.test(prev)){out.push([w.slice(0,-1)+'IED','past'],[w+'ING','gerund']);}
  else if(n<=4&&C.test(last)&&V.test(prev)&&C.test(w[n-3]||'A')&&!/[WXY]/.test(last)&&!(n===4&&V.test(w[n-3]))){out.push([w+last+'ED','past, doubled'],[w+last+'ING','gerund, doubled']);}
  else{out.push([w+'ED','past'],[w+'ING','gerund']);}
  return out;
}
const linked=(a,b)=>a.strict.some(k=>b.strict.includes(k));
const fn=[];
for(const r of cur){
  for(const [f,kind] of forms(r.w)){
    const o=by.get(f);if(!o||!o.u)continue;
    if(linked(r,o))continue;
    const adv=r.adv.some(k=>o.strict.includes(k)||o.adv.includes(k))||o.adv.some(k=>r.strict.includes(k));
    fn.push({base:r.w,form:f,kind,formKeys:o.strict.join(','),advisory:adv,zb:r.z,zf:o.z});
  }
}
const classOf=x=>{
  const k=x.formKeys.split(',')[0];
  if(x.advisory)return 'advisory only (NOT_INFLECTED list)';
  if(k===x.form){
    if(x.form.length===4&&x.form.endsWith('ED'))return 'four-letter -ED form never reduced (n>=5 rule)';
    if(x.form.length===5&&x.form.endsWith('ING'))return 'five-letter -ING form never reduced (n>=6 rule)';
    if(x.form.endsWith('OES'))return '-OES plural not handled';
    if(/(SS|US|IS)$/.test(x.form))return 'plural ending SS/US/IS skipped';
    return 'form not reduced: other';
  }
  return 'reduced to another list entry ('+ (k.length>x.base.length?'longer stem':'different stem') +')';
};
const groups=new Map();for(const x of fn){const c=classOf(x);if(!groups.has(c))groups.set(c,[]);groups.get(c).push(x);}
console.log('Scan A: Curated base/form pairs with no shared strict key:',fn.length);
for(const [c,list] of Array.from(groups).sort((a,b)=>b[1].length-a[1].length)){
  // show the pairs where both words are common, most common first
  list.sort((a,b)=>Math.min(b.zb||0,b.zf||0)-Math.min(a.zb||0,a.zf||0));
  console.log('\n## '+c+': '+list.length+' pairs');
  console.log(list.slice(0,45).map(x=>x.base+'/'+x.form+(x.formKeys!==x.form?'->'+x.formKeys:'')).join('  '));
}
fs.writeFileSync('/home/user/work/review-contract/scanA.json',JSON.stringify(fn));

// Scan B
const fp=[];
for(const r of cur){
  if(r.strict.includes(r.w))continue;           // not reduced
  if(r.l)continue;                              // phrase keys are another matter
  const base=r.strict.find(k=>by.has(k)&&by.get(k).u&&k.length<r.w.length+1);
  if(!base)continue;
  const b=by.get(base);
  fp.push({base,form:r.w,zb:b.z,zf:r.z,gap:(r.z||0)-(b.z||0),famBase:b.f,famForm:r.f});
}
console.log('\n\nScan B: Curated answers reduced to another Curated answer (strict "forms" pairs):',fp.length);
const sus=fp.filter(x=>x.zf!==null&&x.gap>=0.8).sort((a,b)=>b.gap-a.gap);
console.log('of which the longer word is at least 0.8 Zipf (6x) more common than its supposed base:',sus.length);
console.log(sus.slice(0,220).map(x=>x.base+'/'+x.form+' ('+(x.zb??'-')+'<'+x.zf+')').join('  '));
fs.writeFileSync('/home/user/work/review-contract/scanB.json',JSON.stringify(sus));
