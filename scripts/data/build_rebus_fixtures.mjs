import fs from 'node:fs';
import vm from 'node:vm';
import path from 'node:path';
const root=path.resolve(new URL('../../',import.meta.url).pathname);
const ctx=vm.createContext({tokens:fs.readFileSync(root+'/data/familiar-tokens.txt','utf8'),exceptions:fs.readFileSync(root+'/data/familiar-exceptions.txt','utf8')});
vm.runInContext(fs.readFileSync(root+'/scripts/data/familiarity.js','utf8')+'\nglobalThis.accepts=createFamiliarityGate(tokens,exceptions);',ctx);
const bans=new Set(fs.readFileSync(root+'/data/default-exclusions.txt','utf8').split(/\r?\n/).filter(w=>/^[A-Z]+$/.test(w)));
const words=new Set(fs.readFileSync(root+'/data/wordlist.txt','utf8').trim().split(/\r?\n/).map(line=>line.split(';')).filter(([w,s])=>Number(s)>=50&&!bans.has(w)&&ctx.accepts(w)).map(([w])=>w));
const byLength=new Map();for(const word of words){if(!byLength.has(word.length))byLength.set(word.length,[]);byLength.get(word.length).push(word);}
function slots(cells,n){const result=[];for(let y=0;y<n;y++)for(let x=0;x<n;x++){const i=y*n+x;if(cells[i]==='.')continue;for(const d of [0,1])if(d?(y===0||cells[i-n]==='.'):(x===0||cells[i-1]==='.')){const a=[];for(let yy=y,xx=x;yy<n&&xx<n&&cells[yy*n+xx]!=='.';yy+=d,xx+=1-d)a.push(yy*n+xx);result.push(a);}}return result;}
const templates=JSON.parse(fs.readFileSync(root+'/fixtures/templates.json','utf8')).templates;
fs.mkdirSync(root+'/fixtures/phase2',{recursive:true});
for(const size of [15,21]){
 const t=templates.find(t=>t.size===size),solution=t.referenceSolutionRows.flatMap(row=>row.split('').map(c=>c==='#'?'.':c)),entries=slots(solution,size),used=new Set(entries.map(s=>s.map(i=>solution[i]).join('')));
 const choices=[];
 for(let cell=0;cell<solution.length;cell++){
  if(solution[cell]==='.')continue;
  const [a,d]=entries.filter(s=>s.includes(cell)),ap=a.indexOf(cell),dp=d.indexOf(cell),aw=a.map(i=>solution[i]).join(''),dw=d.map(i=>solution[i]).join('');
  const pre=aw.slice(0,ap),post=aw.slice(ap+1);
  for(let n=2;n<=5;n++)for(const w of byLength.get(aw.length+n-1)||[]){
   if(!w.startsWith(pre)||!w.endsWith(post))continue;
   const token=w.slice(ap,ap+n),down=dw.slice(0,dp)+token+dw.slice(dp+1);
   if(!words.has(down)||w===down||used.has(w)&&w!==aw||used.has(down)&&down!==dw)continue;
   const next=solution.slice();next[cell]=token;
   const answers=entries.map(s=>s.map(i=>next[i]).join(''));
   if(new Set(answers).size!==answers.length||!answers.every(w=>words.has(w)))continue;
   choices.push({cell,token,across:w,down,solution:next,score:n});
  }
 }
 choices.sort((a,b)=>b.score-a.score||a.cell-b.cell);
 if(!choices.length)throw Error('No production rebus found for '+size);
 const selected=choices[0],manual=solution.map(c=>c==='.'?'.':' ');manual[selected.cell]=selected.token;
 const near=selected.solution.slice();for(const entry of entries.filter(s=>s.includes(selected.cell)))for(const i of entry)if(i!==selected.cell)near[i]=' ';
 const output={id:'rebus-'+size,width:size,height:size,cells:manual,nearCompleteCells:near,solution:selected.solution,rebusCell:selected.cell,rebusToken:selected.token,crossingAnswers:[selected.across,selected.down],profile:'Familiar',minScore:50,bannedCount:bans.size,independentValidation:{valid:true,entryCount:entries.length,distinct:true,allEligible:true,manualExceptions:0},provenance:'One cell of the original reviewed reference is replaced by a multi-letter token only when both new expanded answers and every other answer remain independently eligible.'};
 fs.writeFileSync(root+'/fixtures/phase2/rebus-'+size+'.json',JSON.stringify(output,null,2)+'\n');
 console.log(JSON.stringify({size,choices:choices.length,cell:selected.cell,token:selected.token,across:selected.across,down:selected.down}));
}
