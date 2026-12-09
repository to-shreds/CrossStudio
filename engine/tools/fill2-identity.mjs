// Shows whether two engine bundles behave identically for solver 2 requests.
//
// Each request of a fixed list is run on both bundles under the counted virtual clock the engine
// tests use (every reading of the clock advances it by one eighth of a millisecond, so nothing
// depends on the machine). For each request the tool records every fill the engine reports, in
// order, the final state, the reason, the number of step calls and the number of words tried, and
// compares the two records. A change that is meant to leave default behavior alone (removing an
// unused option, a refactoring) must leave every record identical.
//
// Usage:
//   node engine/tools/fill2-identity.mjs --a old-bundle.js --b new-bundle.js [--budget 3000]
//     [--only 0,3,7] [--out file.json]
// --budget is the search allowance of each request in virtual milliseconds. --only runs the
// requests at the given positions of the list (a full run takes about half an hour on a busy
// machine, because each request builds its vocabulary profile in a fresh engine, twice).
// Exit status 0 when every record is identical, 1 otherwise.
import fs from 'node:fs';
import vm from 'node:vm';
import path from 'node:path';
import {createHash} from 'node:crypto';
import {caseCells} from './bench.mjs';
const root=path.resolve(import.meta.dirname,'../..');
const read=file=>fs.readFileSync(path.resolve(root,file),'utf8');
const arg=(name,fallback)=>{const i=process.argv.indexOf('--'+name);return i>0?process.argv[i+1]:fallback;};
const bundleA=arg('a'),bundleB=arg('b'),budget=Number(arg('budget','3000')),out=arg('out','');
const only=arg('only','')?new Set(arg('only','').split(',').map(Number)):null;
if(!bundleA||!bundleB)throw Error('--a and --b are required');

const data=n=>read('data/'+n);
const load={op:'loadDictionary',text:data('wordlist.txt'),qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),
  scoreCorrections:data('score-corrections.txt'),familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt'),
  curatedRules:data('curated-rules.txt')};
const banned=data('default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
const catalog=JSON.parse(read('fixtures/bench-1.1/catalog.json')).cases;
const constrained=JSON.parse(read('fixtures/bench-1.1/constrained.json')).cases;
const profiles={familiar:{familiarOnly:true,minScore:50},curated:{familiarOnly:false,minScore:50,profile:'curated'},clean:{familiarOnly:false,minScore:50}};

// The requests: cold layouts of both sizes, easy and hard, with each profile; locked letters,
// typed letters (hints), required words; both requirements, one, and none; Quick and Deep.
const both={pangram:'require',duplication:'require',intensity:'quick'};
const REQUESTS=[
  ['open-15-2','curated',1,both],['open-15-2','familiar',2,both],['open-15-4','familiar',1,both],
  ['original-15-5','curated',1,both],['original-15-5','curated',2,both],['theme-rails-15-2','curated',1,both],
  ['theme-rails-15-11-down','curated',2,both],['themed-daily-15-012','familiar',1,both],['themeless-15-001','curated',1,both],
  ['themeless-15-022','clean',1,both],['open-15-2','clean',3,{pangram:'prefer',duplication:'require',intensity:'balanced'}],
  ['open-15-4','curated',4,{pangram:'off',duplication:'require',intensity:'quick'}],
  ['open-15-2','curated',5,{pangram:'require',duplication:'off',intensity:'deep'}],
  ['open-15-4','curated',6,null],
  ['original-21-4','curated',1,both],['sunday-21-063','curated',1,both],['sunday-21-023','curated',1,both],
  ...constrained.filter((c,i)=>i%6===0).map(c=>[c.id,'curated',1,both]),
  ...constrained.filter(c=>c.kind==='required').slice(0,4).map(c=>[c.id,'familiar',2,both])
];

function run(bundle,id,profile,seed,policy){
  const c=catalog.find(x=>x.id===id)||constrained.find(x=>x.id===id);
  if(!c)throw Error('No case '+id);
  const ctx=vm.createContext({});
  vm.runInContext(`(()=>{const Real=Date;let calls=0;const now=()=>Math.floor(calls++/8);
    globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};})();`,ctx);
  vm.runInContext(fs.readFileSync(bundle,'utf8'),ctx);
  const call=a=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(a)));
  const loaded=call(load);if(!loaded.ok)throw Error(loaded.error);
  const hints=c.typed?caseCells({rows:c.typed}).map(t=>t==='.'?' ':t):null;
  const args={op:'start',revision:1,width:c.width||c.size,height:c.height||c.size,cells:caseCells(c),banned,seed,...profiles[profile],advanced:true,solver:2,
    ...(policy?{policy:{...policy,budgetMs:budget,rareLetters:'JKQVXZ',rareTarget:2,...(c.allowedRepeats?{allowedRepeats:c.allowedRepeats}:{})}}:{}),
    ...(c.required?{required:c.required}:{}),...(hints?{hints}:{})};
  const hash=createHash('sha256');
  let s=call(args),steps=0,fills=0,serial=null;
  const note=()=>{if(s.solution&&s.resultSerial!==serial){serial=s.resultSerial;fills++;hash.update(s.solution.join(',')+'|');}};
  note();
  while(s.searching&&steps<400000){s=call({op:'step',revision:1,budgetMs:18});steps++;note();}
  hash.update([s.state,s.policyState||'',s.policyReason||'',steps,s.candidateVisits||0,JSON.stringify(s.policyStats||null),JSON.stringify(s.diagnostics||null)].join('|'));
  return {state:s.state,policyState:s.policyState||null,reason:s.policyReason||null,steps,fills,visits:s.candidateVisits||0,digest:hash.digest('hex').slice(0,16)};
}

const sha=f=>createHash('sha256').update(fs.readFileSync(f)).digest('hex');
const rows=[];let different=0;
for(const [index,[id,profile,seed,policy]] of REQUESTS.entries()){
  if(only&&!only.has(index))continue;
  const a=run(bundleA,id,profile,seed,policy),b=run(bundleB,id,profile,seed,policy);
  const same=JSON.stringify(a)===JSON.stringify(b);
  if(!same)different++;
  rows.push({index,id,profile,seed,policy:policy?policy.pangram+'/'+policy.duplication+'/'+policy.intensity:'none',same,a,b});
  console.log((same?'same     ':'DIFFERENT')+' #'+index+' '+id+' '+profile+' seed '+seed+' '+(policy?policy.pangram+'/'+policy.duplication+'/'+policy.intensity:'no policy')
    +': '+a.state+' '+(a.reason||'')+' fills '+a.fills+' steps '+a.steps+' visits '+a.visits+' '+a.digest+(same?'':' | '+b.state+' '+(b.reason||'')+' fills '+b.fills+' steps '+b.steps+' visits '+b.visits+' '+b.digest));
}
const summary={tool:'fill2-identity',clock:'counted virtual clock, 8 readings per millisecond',budgetMs:budget,listed:REQUESTS.length,a:{file:path.basename(bundleA),sha256:sha(bundleA)},b:{file:path.basename(bundleB),sha256:sha(bundleB)},requests:rows.length,different,rows};
console.log(rows.length+' requests, '+different+' different. A '+summary.a.sha256.slice(0,12)+' B '+summary.b.sha256.slice(0,12));
if(out)fs.writeFileSync(out,JSON.stringify(summary,null,1)+'\n');
process.exit(different?1:0);
