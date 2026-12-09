// Do recorded fills that the evaluator counts as "no strict repeat" hold repeats by a plain,
// independent rule? Rule here: two answers where one is the other plus S, ES, D, ED, ING, ER, ERS,
// LY, or the Y->IES/IED, drop-E and doubled-consonant variants; or two answers of 5+ letters that
// share their first 5 letters and differ only in a short ending.
import fs from 'node:fs';
const rows=JSON.parse(fs.readFileSync('/home/user/work/review-contract/keys.json','utf8'));
const by=new Map(rows.map(r=>[r.w,r]));
const dir='/home/user/CrossStudio/tests/evidence/1.1/';
const files=fs.readdirSync(dir+'interim').filter(f=>f.endsWith('.json')).map(f=>dir+'interim/'+f).concat(fs.readdirSync(dir+'baseline').map(f=>dir+'baseline/'+f));
function answers(solution,width,height){const out=[];for(let i=0;i<solution.length;i++){if(solution[i]==='.')continue;const x=i%width,y=Math.floor(i/width);
  for(const [dx,dy,starts] of [[1,0,x===0||solution[i-1]==='.'],[0,1,y===0||solution[i-width]==='.']]){if(!starts)continue;let word='',xx=x,yy=y;while(xx<width&&yy<height&&solution[yy*width+xx]!=='.'){word+=solution[yy*width+xx];xx+=dx;yy+=dy;}if(word.length>1)out.push(word);}}return out;}
const variants=w=>{const n=w.length,last=w[n-1],out=new Set();
  for(const s of ['S','ES','D','ED','ING','ER','ERS','LY','EST','R','RS'])out.add(w+s);
  if(last==='Y'){for(const s of ['IES','IED','IER','IEST','ILY'])out.add(w.slice(0,-1)+s);}
  if(last==='E'){for(const s of ['ING','ED','ER','EST'])out.add(w.slice(0,-1)+s);}
  for(const s of ['ED','ING','ER','ERS','EST'])out.add(w+last+s);
  return out;};
let fills=0,hits=[];
for(const file of files){
  const j=JSON.parse(fs.readFileSync(file,'utf8'));
  for(const r of j.results){
    if(!r.solution)continue;fills++;
    const tokens=r.solution.flatMap(row=>row.map(t=>t==='#'?'.':t));
    const list=answers(tokens,r.size,r.size),set=new Set(list);
    for(const a of list)for(const v of variants(a))if(set.has(v)){
      const ka=by.get(a),kv=by.get(v);
      const linked=ka&&kv&&ka.strict.some(k=>kv.strict.includes(k));
      hits.push({file:file.split('/').pop(),engine:j.engine,id:r.id,pair:a+'/'+v,linked,engineQualifies:r.engineQualifies});
    }
  }
}
console.log('fills read',fills,'inflection-like pairs found',hits.length,'of which the 1.1 classifier links as strict',hits.filter(h=>h.linked).length);
for(const h of hits.filter(h=>!h.linked))console.log('NOT flagged strict:',h.pair.padEnd(22),h.id.padEnd(22),h.file,'engineQualifies='+h.engineQualifies);
console.log('--- flagged (for comparison), first 15');
for(const h of hits.filter(h=>h.linked).slice(0,15))console.log('flagged:',h.pair.padEnd(22),h.id.padEnd(22),h.file);
