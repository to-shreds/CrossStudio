// CrossStudio 1.1 gallery audit. Searches every layout of the catalog with the 1.1 engine
// ("solver":2) from an empty grid, once per vocabulary profile and seed, and judges every fill it
// gets with the code of the independent benchmark evaluator (engine/tools/bench-evaluate.mjs:
// structure, vocabulary, all 26 letters, repeated-word families, quality). Nothing an engine says
// about its own fill decides a state here.
//
// One state per layout and profile, never blurred:
//   qualified   a checked fill with all 26 letters and no strict repeat;
//   filled      a checked fill that misses a requirement (the record says what it misses);
//   unfilled    no checked fill within the allowance. This says nothing about the layout;
//   impossible  the engine reported a proof and the evaluator's own plain search confirmed it.
// A fill the evaluator rejects, a proof it refutes, a proof it could not confirm, a request the
// engine refused and an engine report that differs from the judgment are listed under "problems";
// the first two end the run with exit code 2.
//
// Every search runs in a fresh engine from an empty grid (a cold construction). A starter the app
// loads later is a warm start and is never counted as a cold solve: the compact file marks every
// starter with where it came from, and the engine validates it again when a layout is opened.
// Host Node/V8 timing only, never a phone measurement.
//
// Run (resumable, shardable; the records file is rewritten after every search):
//   node engine/tools/gallery-audit.mjs --out records.json [--profiles familiar,curated,clean]
//     [--seeds 1,2] [--intensity quick|balanced|best|deep] [--budget15 15000] [--budget21 40000]
//     [--clock wall|cpu] [--shard k/n] [--resume] [--minutes 24] [--stop-when-qualified]
//     [--ids a,b] [--sizes 15,21] [--spread 15:12,21:4] [--engine bundle.js] [--reference bundle.js]
//     [--catalog fixtures/layout-catalog.json] [--check-ms 60000]
// Export the compact file the app packages (states and starters per profile):
//   node engine/tools/gallery-audit.mjs --export fixtures/layout-audit.json [--pilot] records.json [...]
// Summarize records:        node engine/tools/gallery-audit.mjs --summary records.json [...]
// Detect a stale compact file (engine, data or catalog changed, or a starter no longer holds):
//   node engine/tools/gallery-audit.mjs --verify fixtures/layout-audit.json
//
// --clock wall is real time. --clock cpu gives the engine the CPU time of its own thread, so an
// allowance buys the same computing on a busy machine (development and shared hosts). The tests
// use a third, counted clock (every reading advances time), which makes a search repeat exactly.
// --minutes stops cleanly before a wall-time limit; the same command with --resume continues
// (--resume with no records file yet starts one, so one command serves every chunk of a long run).
// --stop-when-qualified skips a layout's remaining seeds once a fill meets both requirements.
// Records are never continued with another engine, other data or another configuration, an
// unknown argument is refused, and --export without --pilot needs finished records of every
// layout under all three profiles. Exit codes: 0 done, 1 refused or stale, 2 a false engine report.
import fs from 'node:fs';
import vm from 'node:vm';
import path from 'node:path';
import {createHash} from 'node:crypto';
import {pathToFileURL} from 'node:url';
import {createEvaluator} from './bench-evaluate.mjs';

const root=path.resolve(import.meta.dirname,'../..');
export const AUDIT_PROFILES=['familiar','curated','clean'];
export const STATES=['qualified','filled','unfilled','impossible'];
// The engine's data inputs: load argument and file name under data/.
export const DATA_INPUTS={text:'wordlist.txt',qualityTokens:'quality-tokens.txt',phraseLemmas:'phrase-lemmas.txt',scoreCorrections:'score-corrections.txt',
  familiarTokens:'familiar-tokens.txt',familiarExceptions:'familiar-exceptions.txt',curatedRules:'curated-rules.txt'};
export const EXCLUSIONS='default-exclusions.txt';
export const sha256=text=>createHash('sha256').update(text).digest('hex');
export const parseExclusions=text=>text.split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));

// A layout's geometry in eight hex digits (FNV-1a over the rows joined by "/"). LayoutAudit.java
// computes the same value, so an entry made for other blocks is recognized as stale in the app.
export function fingerprint(rows) {
  let h=0x811c9dc5;const s=rows.join('/');
  for(let i=0;i<s.length;i++)h=Math.imul(h^s.charCodeAt(i),16777619);
  return (h>>>0).toString(16).padStart(8,'0');
}
const sizeOf=layout=>layout.width||layout.size;
const cellsOf=layout=>layout.rows.flatMap(r=>r.split('').map(ch=>ch==='#'?'.':' '));
const profileArgs=profile=>{
  if(profile==='familiar')return {familiarOnly:true,minScore:50};
  if(profile==='curated')return {familiarOnly:false,minScore:50,profile:'curated'};
  if(profile==='clean')return {familiarOnly:false,minScore:50};
  throw Error('Unknown profile '+profile+'. The audit knows '+AUDIT_PROFILES.join(', ')+'.');
};

const REPLACE_DATE=`(()=>{const Real=Date,now=globalThis.__auditNow;delete globalThis.__auditNow;
  globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};})();`;
const COUNTED_DATE=`(()=>{const Real=Date;let calls=0;const now=()=>Math.floor(calls++/8);
  globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};})();`;
// install: prepare a fresh context before the engine is evaluated in it. reader: this tool's clock for that context.
const CLOCKS={
  wall:{install(){},reader:()=>()=>Date.now()},
  cpu:{install(ctx){ctx.__auditNow=cpuNow;vm.runInContext(REPLACE_DATE,ctx);},reader:()=>cpuNow},
  counted:{install(ctx){vm.runInContext(COUNTED_DATE,ctx);},reader:ctx=>()=>vm.runInContext('Date.now()',ctx)}
};
function cpuNow(){const u=process.threadCpuUsage();return Math.floor((u.user+u.system)/1000);}

// Whether a judged fill meets both requirements (given that it is valid for the profile in question).
export const meetsBoth=fill=>fill.pangram&&fill.strictRepeats.length===0;
// The order in which fills are kept: one that meets both requirements first, then fewest weak
// answers, then highest mean quality. The rest only makes the choice reproducible.
export function betterFill(a,b) {
  if(meetsBoth(a)!==meetsBoth(b))return meetsBoth(a);
  if(a.weak.length!==b.weak.length)return a.weak.length<b.weak.length;
  if(a.averageQuality!==b.averageQuality)return a.averageQuality>b.averageQuality;
  if(a.missing.length!==b.missing.length)return a.missing.length<b.missing.length;
  if(a.strictRepeats.length!==b.strictRepeats.length)return a.strictRepeats.length<b.strictRepeats.length;
  return a.rows.join('/')<b.rows.join('/');
}

// The audit's working parts: one evaluator (a reference engine used as a dictionary only) and a
// search that runs one layout, profile and seed in a fresh engine.
//   engineSource, referenceSource  bundle texts (the reference defaults to the engine);
//   data(name)                     the text of a data input by file name (the seven inputs of
//                                  DATA_INPUTS and the excluded words of EXCLUSIONS);
//   clock wall|cpu|counted, intensity, budget {size: ms, default: ms}, checkMs (limit of one
//   independent impossibility check, wall time).
export function createAuditor({engineSource,referenceSource=engineSource,data,clock='wall',intensity='quick',budget={15:15000,21:40000},checkMs=60000}) {
  if(!CLOCKS[clock])throw Error('--clock must be wall or cpu');
  const banned=parseExclusions(data(EXCLUSIONS));
  if(!['quick','balanced','best','deep'].includes(intensity))throw Error('Unknown intensity '+intensity);
  if(!engineSource.includes('class FillRunner'))throw Error('This engine bundle has no 1.1 search ("solver":2).');
  const budgetFor=size=>{const ms=Number(budget[size]??budget.default??budget[15]);if(!(ms>=500))throw Error('The engine\'s smallest allowance is 500 ms.');return ms;};
  const evaluator=createEvaluator({source:referenceSource,data,banned});
  // Every profile's word list is built once here, so judging never switches the reference engine's profile again.
  for(const p of AUDIT_PROFILES)evaluator.profileWords(p,true);
  const load={op:'loadDictionary'};
  for(const [key,name] of Object.entries(DATA_INPUTS))load[key]=data(name);
  const policyFor=budgetMs=>({pangram:'require',duplication:'require',intensity,budgetMs,rareLetters:'JKQVXZ',rareTarget:2});
  const caseOf=layout=>({id:layout.id,size:sizeOf(layout),width:sizeOf(layout),height:layout.height||layout.size,rows:layout.rows});

  // Judge one complete grid (rows of letters, # for a block) under every profile, with the evaluator's code.
  function judgeRows(rows,layout) {
    const tokens=rows.map(r=>typeof r==='string'?r.split(''):r),c=caseOf(layout);
    const flat=tokens.map(r=>r.join(''));
    const fill={rows:flat,valid:{},pangram:false,missing:'',strictRepeats:[],advisoryRepeats:0,answers:0,weak:[],averageQuality:null};
    const outside={};let structure=null;
    for(const profile of AUDIT_PROFILES){
      const j=evaluator.judge({solution:tokens},c,profile,true);
      fill.valid[profile]=j.valid;
      const vocabulary='not in the '+profile+' vocabulary: ';
      const words=j.failures.filter(f=>f.startsWith(vocabulary)).map(f=>f.slice(vocabulary.length));
      if(words.length)outside[profile]=words;
      structure=j.failures.filter(f=>!f.startsWith(vocabulary));
      if(j.missing)Object.assign(fill,{pangram:j.pangram,missing:j.missing.join(''),strictRepeats:j.strictRepeats,advisoryRepeats:j.advisoryRepeats,
        answers:j.answers,weak:j.weak,averageQuality:j.averageQuality});
    }
    if(Object.keys(outside).length)fill.outside=outside;
    if(structure&&structure.length)fill.structure=structure;
    return fill;
  }

  // One cold search. The state comes from judgeRows and from the evaluator's own impossibility check.
  function search(layout,profile,seed) {
    const width=sizeOf(layout),height=layout.height||layout.size,budgetMs=budgetFor(width);
    const ctx=vm.createContext({});
    CLOCKS[clock].install(ctx);
    vm.runInContext(engineSource,ctx);
    const call=a=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(a)));
    const now=CLOCKS[clock].reader(ctx),wall0=Date.now(),cpu0=process.cpuUsage();
    const vocabulary={banned,advanced:true,...profileArgs(profile)};
    // The dictionary is loaded with the search's own profile, so the word list is built once.
    const loaded=call({...load,...vocabulary});
    if(!loaded.ok)throw Error('The engine could not load its data: '+loaded.error);
    const began=now();
    let s=call({op:'start',solver:2,revision:1,width,height,cells:cellsOf(layout),seed,...vocabulary,policy:policyFor(budgetMs)});
    const startMs=now()-began,limit=startMs+budgetMs+Math.max(5000,budgetMs*0.25);
    // A request the engine refuses is recorded and listed as a problem; the run goes on with the next search.
    if(s.ok===false)return {seed,budgetMs,state:'unfilled',engineState:'error',error:String(s.error),timedOut:false,startMs,firstFillMs:null,engineQualifiedMs:null,totalMs:startMs,steps:0,maxStepMs:0};
    let steps=0,maxStepMs=0,firstFillMs=null,engineQualifiedMs=null,peakRss=process.memoryUsage().rss;
    while(s.searching&&now()-began<limit){
      const t=now();
      s=call({op:'step',revision:1,budgetMs:20});
      const after=now();
      if(after-t>maxStepMs)maxStepMs=after-t;
      if(s.solution&&firstFillMs===null)firstFillMs=after-began;
      if(s.policy&&s.policy.qualifies&&engineQualifiedMs===null)engineQualifiedMs=after-began;
      if((++steps&63)===0)peakRss=Math.max(peakRss,process.memoryUsage().rss);
    }
    const timedOut=!!s.searching;
    if(timedOut)call({op:'cancel',revision:1});
    const totalMs=now()-began,cpu=process.cpuUsage(cpu0);
    const record={seed,budgetMs,state:'unfilled',engineState:s.state,policyState:s.policyState||null,reason:s.policyReason||null,
      engineQualifies:s.policy?!!s.policy.qualifies:null,timedOut,startMs,firstFillMs,engineQualifiedMs,totalMs,steps,maxStepMs,
      // Under the counted clock a record repeats exactly, so it holds no real-time measurement.
      ...(clock==='counted'?{}:{wallMs:Date.now()-wall0,cpuMs:Math.round((cpu.user+cpu.system)/1000),peakRssMb:Math.round(Math.max(peakRss,process.memoryUsage().rss)/1048576)})};
    if(s.solution){
      const fill=judgeRows(Array.from({length:height},(_,y)=>s.solution.slice(y*width,(y+1)*width).map(t=>t==='.'?'#':t)),layout);
      if(fill.valid[profile]){record.state=meetsBoth(fill)?'qualified':'filled';record.fill=fill;}
      // The engine's fill failed the independent check: it is not a fill, and it is reported.
      else record.rejected={rows:fill.rows,failures:(fill.structure||[]).concat((fill.outside&&fill.outside[profile]||[]).map(w=>'not in the '+profile+' vocabulary: '+w)).slice(0,8)};
    }else if(s.state==='impossible'){
      // What the engine says the reason is; the evaluator's own search decides whether it counts.
      record.impossibleBecause=(s.diagnostics||[]).slice(0,4).map(d=>({type:d.type,...(d.area?{area:true}:{}),...(d.required?{required:true}:{}),
        ...(d.cells?{cells:d.cells}:{}),...(d.number?{number:d.number,direction:d.direction}:{}),...(d.word?{word:d.word}:{})}));
      const checkBegan=Date.now();
      record.check=evaluator.checkImpossible(record,caseOf(layout),profile,true,checkMs);
      if(clock!=='counted')record.check.ms=Date.now()-checkBegan;
      if(record.check.status==='confirmed')record.state='impossible';
    }
    return record;
  }

  return {evaluator,judgeRows,search,clock,intensity,budget,checkMs,policy:policyFor(0),budgetFor,
    engineSha256:sha256(engineSource),referenceSha256:sha256(referenceSource),
    inputs:Object.fromEntries(Object.values(DATA_INPUTS).concat([EXCLUSIONS]).map(name=>['data/'+name,sha256(data(name))]))};
}

// The state of one layout under one profile, from that profile's own cold searches only.
export function decide(searches,profile) {
  let best=null;
  for(const x of searches)if(x.fill&&x.fill.valid[profile]&&(!best||betterFill(x.fill,best.fill)))best=x;
  if(best){
    const qualifies=meetsBoth(best.fill);
    return {state:qualifies?'qualified':'filled',best:best.seed,...(qualifies?{}:{misses:{...(best.fill.missing?{letters:best.fill.missing}:{}),
      ...(best.fill.strictRepeats.length?{repeats:best.fill.strictRepeats}:{})}})};
  }
  return {state:searches.some(x=>x.state==='impossible')?'impossible':'unfilled',best:null};
}
// Write the decision into a profile's record (misses is present only for the state filled).
const settle=(p,profile)=>{delete p.misses;return Object.assign(p,decide(p.searches,profile));};

// What needs a person's eye. invalid_fill and impossible_refuted mean an engine report was false;
// engine_refused means a search did not run (the layout stays unfilled for that seed).
export function problemsOf(layouts) {
  const out=[];
  for(const L of layouts)for(const [profile,p] of Object.entries(L.profiles)){
    for(const x of p.searches){
      if(x.error||x.engineState==='invalid_grid')out.push({kind:'engine_refused',id:L.id,profile,seed:x.seed,why:x.error||'invalid grid'});
      if(x.rejected)out.push({kind:'invalid_fill',id:L.id,profile,seed:x.seed,failures:x.rejected.failures});
      if(x.check&&x.check.status==='refuted')out.push({kind:'impossible_refuted',id:L.id,profile,seed:x.seed,how:x.check.how||x.check.why});
      if(x.check&&x.check.status==='unconfirmed')out.push({kind:'impossible_unconfirmed',id:L.id,profile,seed:x.seed,why:x.check.why});
      if(x.fill&&typeof x.engineQualifies==='boolean'&&x.engineQualifies!==(x.state==='qualified'))out.push({kind:'engine_report_differs',id:L.id,profile,seed:x.seed,
        engine:x.engineQualifies?'qualifies':'does not qualify',judged:x.state,missing:x.fill.missing,strictRepeats:x.fill.strictRepeats});
    }
    // A proof and a fill for the same layout and profile cannot both be right.
    if(p.searches.some(x=>x.state==='impossible')&&p.searches.some(x=>x.fill))out.push({kind:'proof_and_fill',id:L.id,profile});
  }
  return out;
}
const fatal=problems=>problems.filter(p=>['invalid_fill','impossible_refuted','proof_and_fill'].includes(p.kind));

function describe(auditor,extra) {
  return {tool:'engine/tools/gallery-audit.mjs',format:1,node:process.version,host:process.platform+' '+process.arch+' host computer (not a phone)',
    engineSha256:auditor.engineSha256,referenceSha256:auditor.referenceSha256,inputs:auditor.inputs,
    config:{solver:2,scoring:'advanced',pangram:'require',duplication:'require',rareLetters:'JKQVXZ',rareTarget:2,
      intensity:auditor.intensity,budgetMs:auditor.budget,clock:auditor.clock,checkMs:auditor.checkMs,engine:'fresh per search, empty grid'},...extra};
}
const sameRun=(a,b)=>JSON.stringify([a.engineSha256,a.referenceSha256,a.inputs,a.config,a.catalogSha256])===JSON.stringify([b.engineSha256,b.referenceSha256,b.inputs,b.config,b.catalogSha256]);
// The header is indented; every layout is one line, which keeps a full audit's records near 2 MB
// and makes a later run change only the lines of the layouts it searched.
export function recordsText(file) {
  const {layouts,...head}=file;
  return JSON.stringify(head,null,1).replace(/\n}$/,',\n "layouts":[\n'+layouts.map(L=>' '+JSON.stringify(L)).join(',\n')+'\n ]\n}\n');
}
// Written to a temporary file first, so a run killed while writing leaves the previous records whole.
function writeRecords(file,value) {
  fs.mkdirSync(path.dirname(path.resolve(file)),{recursive:true});
  const tmp=file+'.tmp';fs.writeFileSync(tmp,recordsText(value));fs.renameSync(tmp,file);
}

// Which layouts one run covers. sizes "15,21"; spread "15:12,21:4" (that many layouts of each
// size, evenly spaced through the catalog); ids "a,b"; shard "k/n" (every n-th of what is left,
// starting at the k-th, so the n shards together cover each layout once).
export function selectLayouts(catalog,{sizes=null,spread=null,ids=null,shard='0/1'}={}) {
  let layouts=catalog;
  if(sizes){const want=new Set(String(sizes).split(',').map(Number));layouts=layouts.filter(L=>want.has(sizeOf(L)));}
  if(spread){
    const picked=new Set();
    for(const part of spread.split(',')){
      const [size,n]=part.split(':').map(Number),list=layouts.filter(L=>sizeOf(L)===size);
      if(!(n>=1)||n>list.length)throw Error('--spread '+part+': the catalog has '+list.length+' layouts of that size.');
      for(let k=0;k<n;k++)picked.add(list[Math.floor(k*list.length/n)].id);
    }
    layouts=layouts.filter(L=>picked.has(L.id));
  }
  if(ids){
    const want=new Set(ids.split(','));
    for(const id of want)if(!catalog.some(L=>L.id===id))throw Error('No layout '+id+' in the catalog.');
    layouts=layouts.filter(L=>want.has(L.id));
  }
  const [k,n]=String(shard).split('/').map(Number);
  if(!Number.isInteger(k)||!Number.isInteger(n)||n<1||k<0||k>=n)throw Error('--shard must be k/n with 0 <= k < n.');
  return layouts.filter((_,i)=>i%n===k);
}

// Run the audit over `layouts` (catalog templates). Options: profiles, seeds, out (records file),
// resume, stopWhenQualified, minutes (wall limit), shard (label only; filter the layouts before
// calling), catalogSha256, log. Returns the records object.
export function runAudit(auditor,layouts,{profiles=AUDIT_PROFILES,seeds=[1],out=null,resume=false,stopWhenQualified=false,minutes=0,shard='0/1',catalogSha256=null,log=()=>{}}={}) {
  for(const p of profiles)profileArgs(p);
  const header=describe(auditor,{catalogSha256,shard});
  let file={...header,profiles:[],seeds:[],stopWhenQualified,layouts:[]};
  if(out&&fs.existsSync(out)){
    if(!resume)throw Error(out+' exists. Pass --resume to continue it, or remove it first.');
    const old=JSON.parse(fs.readFileSync(out,'utf8'));
    if(!sameRun(old,header)||old.shard!==shard)throw Error(out+' was made with another engine, other data or another configuration, so it cannot be continued. Start a new file.');
    file={...header,profiles:old.profiles,seeds:old.seeds,stopWhenQualified,layouts:old.layouts};
  }
  file.profiles=AUDIT_PROFILES.filter(p=>file.profiles.includes(p)||profiles.includes(p));
  file.seeds=Array.from(new Set(file.seeds.concat(seeds))).sort((a,b)=>a-b);
  const byId=new Map(file.layouts.map(L=>[L.id,L]));
  const began=Date.now();let longest=0,ran=0,stopped=false;
  const save=()=>{
    // Catalog order, whatever order the layouts were reached in.
    file.layouts=layouts.map(L=>byId.get(L.id)).filter(Boolean).concat(file.layouts.filter(L=>!layouts.some(x=>x.id===L.id)));
    let done=0,total=0;
    for(const L of layouts)for(const p of profiles){
      const have=byId.get(L.id)&&byId.get(L.id).profiles[p];
      for(const seed of seeds){total++;if(have&&(have.searches.some(x=>x.seed===seed)||(have.skipped||[]).includes(seed)))done++;}
    }
    file.progress={searches:done,of:total,complete:done===total};
    file.problems=problemsOf(file.layouts);
    if(out)writeRecords(out,file);
  };
  outer:for(const layout of layouts){
    let L=byId.get(layout.id);
    const geometry=fingerprint(layout.rows);
    if(L&&L.geometry!==geometry)throw Error('The records hold '+layout.id+' with other blocks.');
    if(!L){L={id:layout.id,size:sizeOf(layout),geometry,profiles:{}};byId.set(layout.id,L);}
    for(const profile of profiles){
      const p=L.profiles[profile]||(L.profiles[profile]={state:'unfilled',best:null,searches:[]});
      for(const seed of seeds){
        if(p.searches.some(x=>x.seed===seed)||(p.skipped||[]).includes(seed))continue;
        // A proof holds for every seed; with --stop-when-qualified so does a fill that meets both requirements.
        if(p.state==='impossible'||stopWhenQualified&&p.state==='qualified'){p.skipped=(p.skipped||[]).concat([seed]);continue;}
        const worst=Math.max(longest,(auditor.budgetFor(sizeOf(layout))+15000)*(auditor.clock==='cpu'?1.5:1))*1.2;
        if(minutes&&Date.now()-began+worst>minutes*60000){stopped=true;break outer;}
        const t=Date.now();
        const x=auditor.search(layout,profile,seed);
        longest=Math.max(longest,Date.now()-t);ran++;
        p.searches.push(x);p.searches.sort((a,b)=>a.seed-b.seed);
        settle(p,profile);
        save();
        log([layout.id,profile,'seed '+seed,x.state,...(x.fill?[x.fill.missing?'missing '+x.fill.missing:'',x.fill.strictRepeats.length?'repeats '+x.fill.strictRepeats.length:'',
          'weak '+x.fill.weak.length,'quality '+x.fill.averageQuality]:['engine '+x.engineState]),x.firstFillMs===null?'':'first '+x.firstFillMs,'total '+x.totalMs,
          x.rejected?'REJECTED '+x.rejected.failures[0]:'',x.check?'check '+x.check.status:''].filter(Boolean).join(' | '));
      }
    }
  }
  save();
  file.ran=ran;file.stopped=stopped;
  return file;
}

// ---- Reading records: merge, summarize, export.

// Records of one audit (its shards, and files that added profiles or seeds) as one list of layouts.
export function mergeRecords(files) {
  if(!files.length)throw Error('No records.');
  for(const f of files.slice(1))if(!sameRun({...f,shard:null},{...files[0],shard:null}))throw Error('The record files come from different engines, data or configurations and cannot be combined.');
  const byId=new Map();
  for(const f of files)for(const L of f.layouts){
    const have=byId.get(L.id);
    if(!have){byId.set(L.id,JSON.parse(JSON.stringify(L)));continue;}
    if(have.geometry!==L.geometry)throw Error('Two record files hold '+L.id+' with different blocks.');
    for(const [profile,p] of Object.entries(L.profiles)){
      const mine=have.profiles[profile]||(have.profiles[profile]={state:'unfilled',best:null,searches:[]});
      for(const x of p.searches)if(!mine.searches.some(y=>y.seed===x.seed))mine.searches.push(x);
      mine.searches.sort((a,b)=>a.seed-b.seed);
      for(const seed of p.skipped||[])if(!(mine.skipped||[]).includes(seed)&&!mine.searches.some(y=>y.seed===seed))mine.skipped=(mine.skipped||[]).concat([seed]).sort((a,b)=>a-b);
      settle(mine,profile);
    }
  }
  const first=files[0];
  return {...first,shard:files.map(f=>f.shard).join(' + '),profiles:AUDIT_PROFILES.filter(p=>files.some(f=>f.profiles.includes(p))),
    seeds:Array.from(new Set(files.flatMap(f=>f.seeds))).sort((a,b)=>a-b),layouts:Array.from(byId.values()),
    progress:{searches:files.reduce((n,f)=>n+f.progress.searches,0),of:files.reduce((n,f)=>n+f.progress.of,0),complete:files.every(f=>f.progress.complete)},
    problems:problemsOf(Array.from(byId.values()))};
}

const median=values=>{const a=values.filter(v=>v!==null&&v!==undefined).sort((x,y)=>x-y);return a.length?a[Math.floor(a.length/2)]:null;};
// Cold construction only: what the searches of each profile did, per grid size.
export function summarize(merged) {
  const rows=[];
  for(const profile of merged.profiles)for(const size of Array.from(new Set(merged.layouts.map(L=>L.size))).sort((a,b)=>a-b)){
    const list=merged.layouts.filter(L=>L.size===size&&L.profiles[profile]&&L.profiles[profile].searches.length);
    if(!list.length)continue;
    const count=state=>list.filter(L=>L.profiles[profile].state===state).length;
    const searches=list.flatMap(L=>L.profiles[profile].searches),fills=searches.filter(x=>x.fill);
    rows.push({profile,size,layouts:list.length,qualified:count('qualified'),filled:count('filled'),unfilled:count('unfilled'),impossible:count('impossible'),
      searches:searches.length,medianFirstFillMs:median(fills.map(x=>x.firstFillMs)),medianTotalMs:median(searches.map(x=>x.totalMs)),
      sumTotalMs:searches.reduce((n,x)=>n+x.totalMs,0),sumCpuMs:searches.reduce((n,x)=>n+(x.cpuMs||0),0),sumWallMs:searches.reduce((n,x)=>n+(x.wallMs||0),0),
      meanQuality:fills.length?Math.round(fills.reduce((n,x)=>n+x.fill.averageQuality,0)/fills.length*10)/10:null,
      weakPerFill:fills.length?Math.round(fills.reduce((n,x)=>n+x.fill.weak.length,0)/fills.length*10)/10:null,
      maxStepMs:Math.max(0,...searches.map(x=>x.maxStepMs)),peakRssMb:Math.max(0,...searches.map(x=>x.peakRssMb||0))});
  }
  return rows;
}
export function summaryText(merged) {
  const lines=summarize(merged).map(r=>[r.profile,r.size+' x '+r.size,'layouts '+r.layouts,'qualified '+r.qualified,'filled (misses a requirement) '+r.filled,'unfilled '+r.unfilled,
    'impossible '+r.impossible,'searches '+r.searches,'median first fill '+r.medianFirstFillMs+' ms','median search '+r.medianTotalMs+' ms',
    'search time '+Math.round(r.sumTotalMs/1000)+' s (cpu '+Math.round(r.sumCpuMs/1000)+' s, wall '+Math.round(r.sumWallMs/1000)+' s)','mean quality '+r.meanQuality,'weak per fill '+r.weakPerFill,
    'longest step '+r.maxStepMs+' ms','peak memory '+r.peakRssMb+' MB'].join(' | '));
  lines.push('clock '+merged.config.clock+' | intensity '+merged.config.intensity+' | allowance '+JSON.stringify(merged.config.budgetMs)+' | seeds '+merged.seeds.join(',')+
    ' | searches '+merged.progress.searches+' of '+merged.progress.of+(merged.progress.complete?'':' (INCOMPLETE)'));
  for(const p of merged.problems)lines.push('problem: '+JSON.stringify(p));
  return lines.join('\n');
}

const rowsAgree=(rows,manualRows)=>!manualRows||manualRows.every((row,y)=>row.split('').every((ch,x)=>!/[A-Z]/.test(ch)||rows[y][x]===ch));

// The compact file the app packages. For every layout of the catalog: a geometry fingerprint, one
// state letter per profile (q qualified, f filled, u unfilled, i impossible, - no information) and
// the checked starter fills, each with the profiles it is valid for. A fill found under one
// profile serves every profile whose words it stays inside (profiles are taken from the narrowest
// to the widest, and a wider one gets a fill of its own only when that fill meets a requirement
// the shared one misses). The catalog's own reference fill is judged the same way and kept when
// it is the best one (it is then referenced, not copied).
// For a layout that opens with demonstration letters (manualRows) the best fill that agrees with
// those letters is kept too; the app offers only a starter that agrees with them.
export function buildCompact(merged,catalog,auditor,{pilot=false,catalogSha256=null,date=new Date().toISOString().slice(0,10)}={}) {
  const records=new Map(merged.layouts.map(L=>[L.id,L]));
  const letter={qualified:'q',filled:'f',unfilled:'u',impossible:'i'};
  const layouts={},counts=Object.fromEntries(AUDIT_PROFILES.map(p=>[p,{q:0,f:0,u:0,i:0,'-':0}]));
  let starters=0,fromCatalog=0;
  for(const t of catalog){
    const record=records.get(t.id),geometry=fingerprint(t.rows);
    if(record&&record.geometry!==geometry)throw Error('The records hold '+t.id+' with other blocks than the catalog.');
    const candidates=[];
    if(record)for(const [profile,p] of Object.entries(record.profiles))for(const x of p.searches)if(x.fill)candidates.push({fill:x.fill,from:profile+'@'+x.seed});
    if(Array.isArray(t.referenceSolutionRows))candidates.push({fill:auditor.judgeRows(t.referenceSolutionRows,t),from:'catalog'});
    const usable=candidates.filter(c=>!c.fill.structure);
    let states='';const kept=[];
    for(const profile of AUDIT_PROFILES){
      // best decides the state (it is about the blocks alone); opens is the best fill that also
      // agrees with the layout's demonstration letters, kept as well so the app has a starter.
      let best=null,opens=null;
      for(const c of usable){
        if(!c.fill.valid[profile])continue;
        if(!best||betterFill(c.fill,best.fill))best=c;
        if(rowsAgree(c.fill.rows,t.manualRows)&&(!opens||betterFill(c.fill,opens.fill)))opens=c;
      }
      const cold=record&&record.profiles[profile]&&record.profiles[profile].searches.length?record.profiles[profile].state:null;
      const state=best?(meetsBoth(best.fill)?'q':'f'):cold==='impossible'?'i':cold==='unfilled'?'u':'-';
      states+=state;counts[profile][state]++;
      // One starter serves every profile it is valid for: a fill already kept for a narrower
      // profile is kept for this one too when it meets the same requirements as this profile's
      // best, so the file stays small and a wider word list still opens on the more familiar fill.
      const share=c=>{
        let shared=null;
        if(c)for(const k of kept)if(k.fill.valid[profile]&&meetsBoth(k.fill)===meetsBoth(c.fill)&&(rowsAgree(k.fill.rows,t.manualRows)||!rowsAgree(c.fill.rows,t.manualRows))
          &&(!shared||betterFill(k.fill,shared.fill)))shared=k;
        return shared||c;
      };
      for(const c of [share(best),share(opens)])if(c&&!kept.includes(c))kept.push(c);
    }
    kept.sort((a,b)=>betterFill(a.fill,b.fill)?-1:1);
    const fills=kept.map(c=>({valid:AUDIT_PROFILES.filter(p=>c.fill.valid[p]),from:c.from,...(c.from==='catalog'?{catalog:true}:{rows:c.fill.rows}),
      ...(meetsBoth(c.fill)?{qualifies:true}:{...(c.fill.missing?{missing:c.fill.missing}:{}),...(c.fill.strictRepeats.length?{repeats:c.fill.strictRepeats.length}:{})}),
      weak:c.fill.weak.length,quality:c.fill.averageQuality}));
    starters+=fills.length;fromCatalog+=fills.filter(f=>f.catalog).length;
    layouts[t.id]={g:geometry,s:states,...(fills.length?{fills}:{})};
  }
  return {format:'crossstudio-layout-audit',version:1,...(pilot?{pilot:true}:{}),generated:date,
    note:'States and checked starter fills per vocabulary profile, from engine/tools/gallery-audit.mjs. s holds one letter per entry of profiles: q a checked fill with all 26 letters and no strict repeat, f a checked fill that misses a requirement, u no fill within the allowance (not a statement about the layout), i proved impossible and confirmed independently, - no information. A starter is a warm start that the engine validates again when the layout is opened; loading one is never a cold solve. Host evidence, not a phone measurement.',
    tool:'engine/tools/gallery-audit.mjs',engineSha256:merged.engineSha256,catalogSha256,inputs:merged.inputs,
    search:{...merged.config,seeds:merged.seeds,profiles:merged.profiles,layouts:merged.layouts.length,complete:merged.progress.complete},
    profiles:AUDIT_PROFILES,counts,starters,startersFromCatalog:fromCatalog,layouts};
}
// One layout per line: small, and a later audit changes only the lines of the layouts it changed.
export function compactText(compact) {
  const {layouts,...head}=compact;
  const lines=Object.entries(layouts).map(([id,L])=>' '+JSON.stringify(id)+':'+JSON.stringify(L));
  return JSON.stringify(head,null,1).replace(/\n}$/,',\n "layouts":{\n'+lines.join(',\n')+'\n }\n}\n');
}

// Is a compact file still true? Compares the engine, data and catalog it was made from with the
// ones given, and judges every starter again. Returns the list of differences (empty: current).
export function verifyCompact(compact,catalog,auditor,catalogSha256) {
  const stale=[];
  if(compact.format!=='crossstudio-layout-audit'||compact.version!==1)return ['unknown format or version'];
  if(compact.engineSha256!==auditor.engineSha256)stale.push('made with another engine bundle ('+String(compact.engineSha256).slice(0,12)+', now '+auditor.engineSha256.slice(0,12)+')');
  for(const [name,hash] of Object.entries(auditor.inputs))if((compact.inputs||{})[name]!==hash)stale.push('data input changed: '+name);
  if(catalogSha256&&compact.catalogSha256!==catalogSha256)stale.push('the layout catalog changed');
  const byId=new Map(catalog.map(t=>[t.id,t]));
  for(const [id,L] of Object.entries(compact.layouts)){
    const t=byId.get(id);
    if(!t){stale.push(id+': not in the catalog');continue;}
    if(L.g!==fingerprint(t.rows)){stale.push(id+': the blocks changed');continue;}
    (L.fills||[]).forEach((f,k)=>{
      const rows=f.catalog?t.referenceSolutionRows:f.rows;
      if(!Array.isArray(rows)){stale.push(id+' fill '+k+': no rows');return;}
      const j=auditor.judgeRows(rows,t);
      const valid=AUDIT_PROFILES.filter(p=>j.valid[p]&&!j.structure);
      if(valid.join()!==f.valid.join())stale.push(id+' fill '+k+': valid for '+(valid.join(', ')||'no profile')+', recorded '+f.valid.join(', '));
      else if(meetsBoth(j)!==!!f.qualifies)stale.push(id+' fill '+k+': '+(meetsBoth(j)?'now meets':'no longer meets')+' both requirements');
    });
    AUDIT_PROFILES.forEach((p,k)=>{
      const best=(L.fills||[]).find(f=>f.valid.includes(p));
      const expect=best?(best.qualifies?'q':'f'):null;
      if(expect?L.s[k]!==expect:'qf'.includes(L.s[k]))stale.push(id+': state '+L.s[k]+' for '+p+' does not match its fills');
    });
  }
  return stale;
}

// ---- Command line. Runs when this file is the program (also through a symbolic link), not when it is imported.
const isProgram=()=>{try{return import.meta.url===pathToFileURL(fs.realpathSync(process.argv[1])).href;}catch{return false;}};
// A refusal (stale records, an unknown layout, a missing argument) is one line and exit code 1.
if(isProgram())try{main();}catch(error){console.error(process.env.GALLERY_AUDIT_DEBUG?error.stack:'gallery-audit: '+String(error&&error.message||error));process.exitCode=1;}
function main(){
  const argv=process.argv.slice(2);
  const opt=(name,fallback)=>{const i=argv.indexOf('--'+name);if(i<0)return fallback;const v=argv[i+1];argv.splice(i,2);return v;};
  const flag=name=>{const i=argv.indexOf('--'+name);if(i<0)return false;argv.splice(i,1);return true;};
  const read=file=>fs.readFileSync(path.resolve(root,file),'utf8');
  const enginePath=opt('engine','engine/dist/crossword-engine.js'),referencePath=opt('reference',enginePath),catalogPath=opt('catalog','fixtures/layout-catalog.json');
  const exportTo=opt('export',null),verifyFile=opt('verify',null),summaryOnly=flag('summary'),pilot=flag('pilot');
  const out=opt('out',null),resume=flag('resume'),stopWhenQualified=flag('stop-when-qualified');
  const profiles=opt('profiles',AUDIT_PROFILES.join(',')).split(',').filter(Boolean),seeds=opt('seeds','1').split(',').map(Number);
  const intensity=opt('intensity','quick'),clock=opt('clock','wall'),minutes=Number(opt('minutes','0')),checkMs=Number(opt('check-ms','60000'));
  const budget={15:Number(opt('budget15','15000')),21:Number(opt('budget21','40000'))};
  const shard=opt('shard','0/1'),ids=opt('ids',null),sizes=opt('sizes',null),spread=opt('spread',null);
  if(!['wall','cpu'].includes(clock))throw Error('--clock must be wall or cpu');
  // What is left are record files (--summary, --export). Anything else was not understood, and a
  // run with a mistyped option would silently use a default, so it is refused.
  const unknown=argv.filter(a=>a.startsWith('--')||!(summaryOnly||exportTo));
  if(unknown.length)throw Error('Unknown argument: '+unknown.join(' '));
  if(!seeds.length||seeds.some(n=>!Number.isInteger(n)))throw Error('--seeds must be whole numbers, for example 1,2');
  const catalogText=read(catalogPath),catalog=JSON.parse(catalogText).templates,catalogSha256=sha256(catalogText);
  const dataText=new Map();
  const data=name=>{if(!dataText.has(name))dataText.set(name,read('data/'+name));return dataText.get(name);};
  const auditor=()=>createAuditor({engineSource:read(enginePath),referenceSource:read(referencePath),data,clock,intensity,budget,checkMs});
  const load=files=>mergeRecords(files.map(f=>JSON.parse(fs.readFileSync(f,'utf8'))));
  if(summaryOnly){
    console.log(summaryText(load(argv)));
  }else if(verifyFile){
    const stale=verifyCompact(JSON.parse(fs.readFileSync(verifyFile,'utf8')),catalog,auditor(),catalogSha256);
    for(const line of stale)console.log('stale: '+line);
    console.log(stale.length?verifyFile+' is stale: '+stale.length+' difference(s). Run the audit again.':verifyFile+' matches the engine, the data and the catalog, and every starter still holds.');
    process.exitCode=stale.length?1:0;
  }else if(exportTo){
    const merged=load(argv);
    if(merged.catalogSha256&&merged.catalogSha256!==catalogSha256)throw Error('The records were made from another layout catalog.');
    const a=auditor();
    if(a.engineSha256!==merged.engineSha256||JSON.stringify(a.inputs)!==JSON.stringify(merged.inputs))throw Error('The engine bundle or the data changed since these records were made. The catalog fills would be judged by other rules than the recorded fills, so nothing is exported.');
    // Only a finished audit of every layout under every profile is exported as the real file.
    const covered=catalog.every(t=>{const L=merged.layouts.find(x=>x.id===t.id);return L&&AUDIT_PROFILES.every(p=>L.profiles[p]&&L.profiles[p].searches.length);});
    if(!pilot&&!(covered&&merged.progress.complete))throw Error('These records do not cover every layout under every profile. Finish the run, or pass --pilot to export a partial file marked as a pilot.');
    const compact=buildCompact(merged,catalog,a,{pilot,catalogSha256});
    const text=compactText(compact);
    JSON.parse(text);
    if(text.length>=500000)throw Error('The compact file would be '+text.length+' bytes; the app\'s file must stay under 500 KB.');
    fs.writeFileSync(exportTo,text);
    console.log(summaryText(merged));
    console.log('Wrote '+exportTo+': '+text.length+' bytes, '+Object.keys(compact.layouts).length+' layouts, '+compact.starters+' starter fills ('+compact.startersFromCatalog+' are the catalog\'s own), states '+JSON.stringify(compact.counts)+(pilot?' (PILOT)':''));
    if(fatal(merged.problems).length)process.exitCode=2;
  }else{
    if(!out)throw Error('--out records.json is required (or --export, --summary, --verify).');
    const layouts=selectLayouts(catalog,{sizes,spread,ids,shard});
    if(!layouts.length)throw Error('No layout matches.');
    const file=runAudit(auditor(),layouts,{profiles,seeds,out,resume,stopWhenQualified,minutes,shard,catalogSha256,log:line=>console.error(line)});
    console.log(summaryText(mergeRecords([file])));
    console.log(file.stopped?'Stopped at the time limit with '+file.progress.searches+' of '+file.progress.of+' searches done. Run the same command with --resume to continue.'
      :'Audit shard '+shard+' complete: '+file.progress.searches+' of '+file.progress.of+' searches in '+out+'.');
    if(fatal(file.problems).length){console.error('An engine report was false (see problems). The states above do not rely on it.');process.exitCode=2;}
  }
}
