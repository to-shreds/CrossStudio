// Re-evaluate each previous starter and catalog reference under the current data. A missing
// witness leaves an unknown result. Cold search proofs and timings never carry across versions.
import fs from 'node:fs';
import {createAuditor, buildCompact, compactText, fingerprint, sha256, verifyCompact} from './gallery-audit.mjs';

const [previous,output,...benchmarks]=process.argv.slice(2);
if(!previous||!output)throw Error('Usage: node engine/tools/recheck-starters.mjs previous-audit.json output.json [other-audit.json or checked-benchmark.json ...]');
const read=p=>fs.readFileSync(p,'utf8');
const source=read('engine/dist/crossword-engine.js'),catalogText=read('fixtures/layout-catalog.json');
const catalog=JSON.parse(catalogText).templates,old=JSON.parse(read(previous));
const auditor=createAuditor({engineSource:source,data:name=>read('data/'+name)});
const byId=new Map(), archives=[old];
for(const path of benchmarks){
  const evidence=JSON.parse(read(path));
  if(evidence.layouts){archives.push(evidence);continue;}
  for(const r of evidence.results){
    if((r.kind==='cold' || r.kind==='locked') && r.solution){
      if(!byId.has(r.id))byId.set(r.id,[]);
      byId.get(r.id).push(r.solution.map(row=>row.join('')));
    }
  }
}
const layouts=catalog.map(t=>{
  const geometry=fingerprint(t.rows),rows=byId.get(t.id)||[],seen=new Set(rows.map(r=>r.join('/')));
  for(const archive of archives){
    const entry=archive.layouts[t.id];
    if(entry?.g!==geometry)continue;
    for(const f of entry.fills||[]){
      // buildCompact separately judges catalog reference rows from the current catalog.
      if(!f.rows || seen.has(f.rows.join('/')))continue;
      seen.add(f.rows.join('/'));rows.push(f.rows);
    }
  }
  const matching=rows.filter(r=>!t.manualRows||t.manualRows.every((line,y)=>Array.from(line).every((ch,x)=>!/[A-Z]/.test(ch)||r[y][x]===ch)));
  const searches=matching.map((r,i)=>({seed:i+1,fill:auditor.judgeRows(r,t)}));
  return {id:t.id,geometry,profiles:{rechecked:{searches}}};
});
const merged={layouts,profiles:[],seeds:[],engineSha256:sha256(source),inputs:auditor.inputs,progress:{complete:false},config:{method:'rechecked previous starters and catalog references; no inherited cold-search verdicts'}};
const result=buildCompact(merged,catalog,auditor,{catalogSha256:sha256(catalogText)});
result.checkedStartersOnly=true;
const errors=verifyCompact(result,catalog,auditor,sha256(catalogText));
if(errors.length)throw Error(errors.join('\n'));
fs.writeFileSync(output,compactText(result));
console.log(JSON.stringify({layouts:layouts.length,starters:result.starters,counts:result.counts}));
