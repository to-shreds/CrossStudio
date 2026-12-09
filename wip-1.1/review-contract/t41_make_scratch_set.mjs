// Item 6. A scratch fixture set for the real evaluator (engine/tools/bench-evaluate.mjs is run
// unmodified from the repository; only its inputs live here).
import fs from 'node:fs';
import {REPO,data} from './lib.mjs';
const cat=JSON.parse(fs.readFileSync(REPO+'/fixtures/bench-1.1/catalog.json','utf8')).cases;
const c=cat.find(x=>x.id==='themed-daily-15-021');
const all=new Map(data('wordlist.txt').split(/\r?\n/).filter(Boolean).map(l=>l.split(';')).map(([w,s])=>[w,Number(s)]));
const corr=data('score-corrections.txt').split(/\r?\n/).filter(l=>l&&!l.startsWith('#')).map(l=>l.split(';')[0]);
const withRow7=text=>c.rows.map((r,y)=>y===7?'###'+text+'###':r);
console.log('GRIDSMITH in the word list:',all.has('GRIDSMITH'),'; HANDBRAKE in the word list:',all.has('HANDBRAKE'),'; HANDBRAKE is a score correction:',corr.includes('HANDBRAKE'));
const re=/^HANDBRA.E$/;console.log('word list entries matching HANDBRA.E:',[...all.keys()].filter(w=>re.test(w)).length,'; corrections matching:',corr.filter(w=>re.test(w)).join(' '));
const set={name:'scratch',description:'Review inputs for bench-evaluate.mjs',cases:[
  {id:'lock-outside-profile',size:15,width:15,height:15,layout:c.id,kind:'locked',source:'review',rows:withRow7('GRIDSMITH'),locked:['GRIDSMITH']},
  {id:'needs-correction',size:15,width:15,height:15,layout:c.id,kind:'locked',source:'review',rows:withRow7('HANDBRA.E')},
  {id:'required-twice',size:15,width:15,height:15,layout:c.id,kind:'required',source:'review',rows:c.rows,required:['BOX TOP','BOXTOP']}
]};
fs.writeFileSync('/home/user/work/review-contract/bench/scratch-set.json',JSON.stringify(set,null,1)+'\n');
console.log('wrote bench/scratch-set.json');
