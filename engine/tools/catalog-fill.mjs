// Catalog fill evidence (CrossStudio 1.0). Each layout gets one cold fill from a fresh production
// engine with the 1.0 default policy (pangram and repeated words required, Quick search) and a fixed
// budget. A fill is kept as a starter only after an independent check that does not use the engine's
// validator: geometry matches, every answer is eligible under the shipped lists, answers are distinct.
// Host Node/V8 timing, not a phone measurement, and never a guarantee that a layout can be filled.
// Usage: node engine/tools/catalog-fill.mjs --in fixtures/catalog-1.0/generated.json --out file.json
//          [--ids a,b] [--shard 0/4] [--budget15 15000] [--budget21 40000]
import fs from 'node:fs';
import vm from 'node:vm';
import {createHash} from 'node:crypto';
const root=new URL('../../',import.meta.url).pathname;
const read=file=>fs.readFileSync(root+file,'utf8');
const arg=(name,fallback)=>{const i=process.argv.indexOf('--'+name);return i>0?process.argv[i+1]:fallback;};
const source=read('engine/dist/crossword-engine.js'),engineSha256=createHash('sha256').update(source).digest('hex');
const bannedList=read('data/default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
const load={op:'loadDictionary',text:read('data/wordlist.txt'),qualityTokens:read('data/quality-tokens.txt'),phraseLemmas:read('data/phrase-lemmas.txt'),scoreCorrections:read('data/score-corrections.txt'),familiarTokens:read('data/familiar-tokens.txt'),familiarExceptions:read('data/familiar-exceptions.txt')};
// Independent eligibility, as engine/tools/verify-phase2.mjs checks Advanced witnesses: the shipped list
// and score corrections at 50 or above, minus default exclusions, under the separate familiarity gate.
const gate=vm.createContext({tokens:read('data/familiar-tokens.txt'),exceptions:read('data/familiar-exceptions.txt')});
vm.runInContext(read('scripts/data/familiarity.js')+'\nglobalThis.accepts=createFamiliarityGate(tokens,exceptions);',gate);
const banned=new Set(bannedList);
const eligible=new Set();
for(const file of ['data/wordlist.txt','data/score-corrections.txt'])for(const line of read(file).split(/\r?\n/)){
  const [w,s]=line.split(';');if(/^[A-Z]{3,21}$/.test(w)&&Number(s)>=50&&!banned.has(w)&&gate.accepts(w))eligible.add(w);
}
function answers(cells,n){
  const out=[];
  for(let y=0;y<n;y++)for(let x=0;x<n;x++){
    const i=y*n+x;if(cells[i]==='.')continue;
    for(const [dx,dy] of [[1,0],[0,1]]){
      if(dx?x>0&&cells[i-1]!=='.':y>0&&cells[i-n]!=='.')continue;
      let w='',len=0;for(let xx=x,yy=y;xx<n&&yy<n&&cells[yy*n+xx]!=='.';xx+=dx,yy+=dy){w+=cells[yy*n+xx];len++;}
      out.push({w,len});
    }
  }
  return out;
}
function independentCheck(rows,solution){
  const n=rows.length;
  for(let i=0;i<n*n;i++){const block=rows[Math.floor(i/n)][i%n]==='#';if(block!==(solution[i]==='.'))return 'geometry';if(!block&&!/^[A-Z]$/.test(solution[i]))return 'token';}
  const list=answers(solution,n);
  if(list.some(a=>a.len<3))return 'short answer';
  if(new Set(list.map(a=>a.w)).size!==list.length)return 'duplicate answer';
  const bad=list.find(a=>!eligible.has(a.w));if(bad)return 'ineligible '+bad.w;
  return null;
}
let call;
function fresh(){const ctx=vm.createContext({});vm.runInContext(source,ctx);call=a=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(a)));const r=call(load);if(!r.ok)throw Error(r.error);}
const input=JSON.parse(read(arg('in','fixtures/catalog-1.0/generated.json')));
let patterns=input.patterns||input.templates;
const ids=arg('ids',null);if(ids){const want=new Set(ids.split(','));patterns=patterns.filter(p=>want.has(p.id));}
const [shard,shards]=arg('shard','0/1').split('/').map(Number);patterns=patterns.filter((_,i)=>i%shards===shard);
const budgets={15:Number(arg('budget15','15000')),21:Number(arg('budget21','40000'))};
const results=[];
for(const p of patterns){
  const n=p.size||p.width,budgetMs=budgets[n],cells=p.rows.flatMap(r=>r.split('').map(c=>c==='#'?'.':' '));
  const policy={pangram:'require',duplication:'require',intensity:'quick',budgetMs,rareLetters:'JKQVXZ',rareTarget:2};
  fresh();
  const began=Date.now();
  let s=call({op:'start',revision:1,width:n,height:n,cells,minScore:50,familiarOnly:true,advanced:true,banned:bannedList,seed:1,policy});
  let first=null,qualified=null;
  while(s.searching&&Date.now()-began<budgetMs+5000){
    s=call({op:'step',revision:1,budgetMs:20});
    const now=Date.now()-began;
    if(s.solution&&first===null)first=now;
    if(s.policy&&s.policy.qualifies&&qualified===null)qualified=now;
  }
  if(s.searching)call({op:'cancel',revision:1});
  const r={id:p.id,size:n,budgetMs,firstFillMs:first,qualifiedMs:qualified,state:s.policyState||s.state||null};
  if(s.solution){
    const problem=independentCheck(p.rows,s.solution);
    const rep=call({op:'policyReport',policy,solution:s.solution}).policy;
    Object.assign(r,{verified:!problem,problem,qualifies:rep.qualifies,missing:rep.pangram.missing.join(''),strict:rep.duplication.strictConflicts,averageQuality:rep.averageValue});
    if(!problem)r.witnessRows=Array.from({length:n},(_,y)=>s.solution.slice(y*n,(y+1)*n).map(c=>c==='.'?'#':c).join(''));
  }
  results.push(r);
  console.error([r.id,r.state,'first',r.firstFillMs,'qualified',r.qualifiedMs,'verified',r.verified,r.problem||'','q',r.averageQuality,'missing',r.missing,'strict',r.strict].join(' '));
}
const out={tool:'engine/tools/catalog-fill.mjs',node:process.version,engineSha256,host:'cloud session host (not a phone)',
  policy:'app 1.0 defaults: familiar words, minimum score 50, Advanced, pangram and repeated words required, Quick, seed 1, fresh engine per layout',budgets,results};
const file=arg('out',null);if(file)fs.writeFileSync(file,JSON.stringify(out,null,1)+'\n');else console.log(JSON.stringify(out,null,1));
