// The gallery audit tool (engine/tools/gallery-audit.mjs) on two small layouts with a counted
// virtual clock, so every search repeats exactly. The word lists are synthetic and tiny, which
// makes the true answer for every layout and profile known in advance:
//
//   "five" (5 rows of 6, open) has exactly two fills in the whole word list: P, which uses all 26
//   letters, and N, which misses Y and Z. Clean holds both, Familiar holds only N, and Curated is
//   Familiar without the word ABCDEF, so it has no fill at all.
//   "even" (8 rows of 7, open) takes rows with an even number of Bs and columns with an odd
//   number. Seven odd columns make an odd total and eight even rows an even one, so no fill
//   exists, but neither the engine nor the evaluator's plain search can show that in the time
//   they are given here. Familiar and Curated hold none of its words.
//
// The checks of a fill in this file are written apart from the tool: letters are counted from the
// rows and words are looked up in the lists above.
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import {createHash} from 'node:crypto';
import {createAuditor,runAudit,decide,betterFill,fingerprint,selectLayouts,mergeRecords,recordsText,summarize,buildCompact,compactText,verifyCompact,AUDIT_PROFILES} from '../tools/gallery-audit.mjs';

const source=fs.readFileSync(new URL('../dist/crossword-engine.js',import.meta.url),'utf8');
const hash=text=>createHash('sha256').update(text).digest('hex');
const P=['ABCDEF','GHIJKL','MNOPQR','STUVWX','YZBDAC'];
const N=['ABCDEF','GHIJKL','MNOPQR','STUVWX','CAEBFD'];
const columns=rows=>rows[0].split('').map((_,x)=>rows.map(r=>r[x]).join(''));
const wordsOf=rows=>rows.concat(columns(rows));
const strings=(n,odd)=>{const out=[];for(let m=0;m<1<<n;m++){let bits=0,w='';for(let k=0;k<n;k++){const b=m>>k&1;bits+=b;w+=b?'B':'A';}if((bits&1)===(odd?1:0))out.push(w);}return out;};
const parity=strings(7,false).concat(strings(8,true));
const fileSet=(familiar=wordsOf(N),words=wordsOf(P).concat(wordsOf(N),parity))=>({
  'wordlist.txt':Array.from(new Set(words)).map(w=>w+';50').join('\n'),
  'quality-tokens.txt':'QUIZ;40\nSHOW;50','phrase-lemmas.txt':'QUIZ SHOW','score-corrections.txt':'',
  'familiar-tokens.txt':familiar.map(w=>w+';W').join('\n')+'\nQUIZSHOW;C','familiar-exceptions.txt':'',
  'curated-rules.txt':'[remove]\nABCDEF\n[restore]\nQUIZ','default-exclusions.txt':'# none\n'});
const files=fileSet();
const five={id:'five',width:6,height:5,size:6,rows:Array(5).fill('......')};
const even={id:'even',width:7,height:8,size:7,rows:Array(8).fill('.......')};
// checkMs bounds the evaluator's own impossibility search (real time); 300 ms is far more than the
// two real proofs here need and far less than the "even" layout would take.
const auditorOf=(extra={})=>createAuditor({engineSource:source,data:name=>files[name],clock:'counted',budget:{default:500},checkMs:300,...extra});
const lettersOf=rows=>new Set(rows.join('').replace(/#/g,''));
const scratch=()=>fs.mkdtempSync(path.join(os.tmpdir(),'gallery-audit-'));
const search=(file,id,profile,seed=1)=>file.layouts.find(L=>L.id===id).profiles[profile].searches.find(x=>x.seed===seed);
const profileOf=(file,id,profile)=>file.layouts.find(L=>L.id===id).profiles[profile];
// An engine whose reports are changed on the way out; the reference bundle stays the real one.
const doctored=change=>source+`\n;(()=>{const E=globalThis.CrosswordEngine,real=E.command.bind(E);
  E.command=json=>{const args=JSON.parse(json),r=JSON.parse(real(json));(${change})(r,args);return JSON.stringify(r);};})();`;

const auditor=auditorOf();
const straight=runAudit(auditor,[five,even],{seeds:[1]});

test('the four states, each decided by the independent judgment',()=>{
  const state=(id,profile)=>profileOf(straight,id,profile).state;
  // qualified: a checked fill with all 26 letters and no strict repeat.
  assert.equal(state('five','clean'),'qualified');
  const q=search(straight,'five','clean').fill;
  assert.deepEqual(q.rows,P);
  assert.equal(lettersOf(q.rows).size,26);
  assert.deepEqual(q.strictRepeats,[]);
  assert.equal(profileOf(straight,'five','clean').best,1);
  assert.equal('misses' in profileOf(straight,'five','clean'),false);
  // filled: a checked fill that misses a requirement, with what it misses.
  assert.equal(state('five','familiar'),'filled');
  const f=search(straight,'five','familiar').fill;
  assert.deepEqual(f.rows,N);
  assert.deepEqual(Array.from('ABCDEFGHIJKLMNOPQRSTUVWXYZ').filter(ch=>!lettersOf(f.rows).has(ch)).join(''),'YZ');
  assert.deepEqual(profileOf(straight,'five','familiar').misses,{letters:'YZ'});
  // Every fill is judged under every profile, so a starter knows the narrowest profile it serves.
  assert.deepEqual(f.valid,{familiar:true,curated:false,clean:true});
  assert.deepEqual(f.outside,{curated:['ABCDEF']});
  assert.deepEqual(q.valid,{familiar:false,curated:false,clean:true});
  // impossible: the engine reported a proof and the evaluator's own search confirmed it.
  for(const [id,profile] of [['five','curated'],['even','familiar'],['even','curated']]){
    assert.equal(state(id,profile),'impossible',id+' '+profile);
    const x=search(straight,id,profile);
    assert.equal(x.engineState,'impossible');assert.equal(x.check.status,'confirmed');assert.equal('fill' in x,false);
  }
  // unfilled: no fill within the allowance, and no claim about the layout.
  assert.equal(state('even','clean'),'unfilled');
  const u=search(straight,'even','clean');
  assert.equal('fill' in u,false);assert.equal(profileOf(straight,'even','clean').best,null);
  assert.notEqual(u.state,'impossible');
  assert.deepEqual(straight.problems,[]);
  assert.deepEqual(straight.progress,{searches:6,of:6,complete:true});
});

test('the records say what produced them: engine, every data input, allowance, seeds and clock',()=>{
  assert.equal(straight.engineSha256,hash(source));
  assert.equal(straight.referenceSha256,hash(source));
  assert.deepEqual(Object.keys(straight.inputs).sort(),Object.keys(files).map(n=>'data/'+n).sort());
  for(const [name,text] of Object.entries(files))assert.equal(straight.inputs['data/'+name],hash(text),name);
  assert.deepEqual(straight.config.budgetMs,{default:500});
  assert.equal(straight.config.clock,'counted');assert.equal(straight.config.intensity,'quick');assert.equal(straight.config.solver,2);
  assert.equal(straight.config.pangram,'require');assert.equal(straight.config.duplication,'require');
  assert.deepEqual(straight.seeds,[1]);assert.deepEqual(straight.profiles,AUDIT_PROFILES);
  for(const L of straight.layouts)for(const p of Object.values(L.profiles))for(const x of p.searches){
    assert.equal(x.budgetMs,500);assert.equal(x.seed,1);
    // Under the counted clock a record holds no real-time measurement, so it repeats exactly.
    assert.equal('wallMs' in x,false);
  }
  assert.equal(straight.layouts[0].geometry,fingerprint(five.rows));
  // The tool does not accept an engine without the 1.1 search, or an allowance the engine would raise.
  assert.throws(()=>auditorOf({engineSource:'globalThis.CrosswordEngine={};'}),/no 1\.1 search/);
  assert.throws(()=>auditorOf({budget:{default:100}}).budgetFor(6),/500 ms/);
  assert.throws(()=>runAudit(auditor,[five],{profiles:['broader']}),/Unknown profile/);
});

test('a run can be interrupted after any search and resumed, and ends with the same records',()=>{
  const dir=scratch(),out=path.join(dir,'records.json');
  let seen=0;
  // The records are written before each progress line, so stopping here is a kill between searches.
  assert.throws(()=>runAudit(auditor,[five,even],{seeds:[1],out,log:()=>{if(++seen===4)throw Error('killed');}}),/killed/);
  const partial=JSON.parse(fs.readFileSync(out,'utf8'));
  assert.deepEqual(partial.progress,{searches:4,of:6,complete:false});
  assert.throws(()=>runAudit(auditor,[five,even],{seeds:[1],out}),/exists/);
  let ran=0;
  const resumed=runAudit(auditor,[five,even],{seeds:[1],out,resume:true,log:()=>{ran++;}});
  assert.equal(ran,2);assert.equal(resumed.ran,2);
  assert.deepEqual(resumed.layouts,straight.layouts);
  assert.deepEqual(JSON.parse(fs.readFileSync(out,'utf8')).layouts,straight.layouts);
  // On disk: the header, then one line per layout; and what is read back is what was written.
  // (ran and stopped describe the call that returned them and are not part of the records.)
  const {ran:ranCount,stopped,...written}=resumed;
  assert.equal(fs.readFileSync(out,'utf8'),recordsText(written));
  assert.equal(fs.readFileSync(out,'utf8').split('\n').filter(line=>line.startsWith(' {"id":')).length,2);
  assert.deepEqual(JSON.parse(fs.readFileSync(out,'utf8')),written);
  assert.equal(fs.existsSync(out+'.tmp'),false);
  assert.deepEqual(resumed.progress,{searches:6,of:6,complete:true});
  // Nothing is searched twice, and a second seed is added to the same file.
  ran=0;
  const again=runAudit(auditor,[five,even],{seeds:[1],out,resume:true,log:()=>{ran++;}});
  assert.equal(ran,0);assert.deepEqual(again.layouts,straight.layouts);
  const more=runAudit(auditor,[five,even],{seeds:[1,2],out,resume:true,log:()=>{ran++;}});
  // A confirmed proof holds for every seed, so only the three profiles without one search again.
  assert.equal(ran,3);
  assert.deepEqual(more.seeds,[1,2]);
  assert.deepEqual(profileOf(more,'five','curated').skipped,[2]);assert.equal(profileOf(more,'five','curated').searches.length,1);
  assert.equal(profileOf(more,'five','clean').searches.length,2);
  assert.deepEqual(more.progress,{searches:12,of:12,complete:true});
  // Records made with another allowance, other data or another engine are never continued.
  assert.throws(()=>runAudit(auditorOf({budget:{default:600}}),[five,even],{seeds:[1],out,resume:true}),/cannot be continued/);
  const other=fileSet(wordsOf(N),wordsOf(P).concat(wordsOf(N)));
  assert.throws(()=>runAudit(auditorOf({data:name=>other[name]}),[five,even],{seeds:[1],out,resume:true}),/cannot be continued/);
  assert.throws(()=>runAudit(auditorOf({engineSource:source+'\n'}),[five,even],{seeds:[1],out,resume:true}),/cannot be continued/);
  assert.throws(()=>runAudit(auditor,[five,even],{seeds:[1],out,resume:true,shard:'0/2'}),/cannot be continued/);
  fs.rmSync(dir,{recursive:true});
});

test('with stop-when-qualified a layout that meets both requirements is not searched again',()=>{
  let ran=0;
  const file=runAudit(auditor,[five],{seeds:[1,2,3],profiles:['clean','familiar'],stopWhenQualified:true,log:()=>{ran++;}});
  assert.deepEqual(profileOf(file,'five','clean').skipped,[2,3]);
  assert.equal(profileOf(file,'five','familiar').searches.length,3);
  assert.equal(ran,4);assert.equal(file.progress.complete,true);
});

test('the best fill: one that meets both requirements, then fewest weak answers, then highest mean quality',()=>{
  const fill=(extra)=>({rows:['AB'],valid:{familiar:true,curated:true,clean:true},pangram:true,missing:'',strictRepeats:[],advisoryRepeats:0,answers:70,weak:[],averageQuality:60,...extra});
  const both=fill({weak:['X','Y','Z'],averageQuality:40}),clean=fill({pangram:false,missing:'Q',averageQuality:91});
  assert.equal(betterFill(both,clean),true);assert.equal(betterFill(clean,both),false);
  const repeats=fill({strictRepeats:['SET: TEASET ARTSET'],averageQuality:90});
  assert.equal(betterFill(both,repeats),true);assert.equal(betterFill(clean,repeats),true);
  // Only when all three are equal do the missing letters and then the repeats order two fills.
  assert.equal(betterFill(fill({pangram:false,missing:'Q'}),fill({pangram:false,missing:'QZ'})),true);
  assert.equal(betterFill(fill({strictRepeats:['A: AB AC']}),fill({strictRepeats:['A: AB AC','D: DE DF']})),true);
  assert.equal(betterFill(fill({weak:['X']}),fill({weak:['X','Y'],averageQuality:99})),true);
  assert.equal(betterFill(fill({averageQuality:61}),fill({averageQuality:60})),true);
  assert.equal(betterFill(fill({averageQuality:60}),fill({averageQuality:61})),false);
  // decide: the kept fill and the state, from one profile's own searches.
  const searches=[{seed:1,state:'filled',fill:clean},{seed:2,state:'filled',fill:repeats},{seed:3,state:'unfilled'}];
  assert.deepEqual(decide(searches,'curated'),{state:'filled',best:1,misses:{letters:'Q'}});
  assert.deepEqual(decide(searches.slice(1),'curated'),{state:'filled',best:2,misses:{repeats:['SET: TEASET ARTSET']}});
  assert.deepEqual(decide(searches.concat([{seed:4,state:'qualified',fill:both}]),'curated'),{state:'qualified',best:4});
  assert.deepEqual(decide(searches.slice(2),'curated'),{state:'unfilled',best:null});
  assert.deepEqual(decide([{seed:1,state:'impossible'}],'curated'),{state:'impossible',best:null});
  // A fill that is not valid for the profile asked about is not that profile's fill.
  assert.deepEqual(decide([{seed:1,state:'filled',fill:fill({valid:{familiar:false,curated:false,clean:true}})}],'curated'),{state:'unfilled',best:null});
});

test('an engine that claims its fill qualifies does not make it qualify',()=>{
  const boastful=doctored(`r=>{if(r.policy)r.policy.qualifies=true;if(r.policyState)r.policyState='qualified';}`);
  const file=runAudit(auditorOf({engineSource:boastful,referenceSource:source}),[five],{profiles:['familiar']});
  const x=search(file,'five','familiar');
  assert.equal(x.engineQualifies,true);assert.equal(x.policyState,'qualified');
  assert.equal(x.state,'filled');assert.equal(profileOf(file,'five','familiar').state,'filled');
  assert.deepEqual(profileOf(file,'five','familiar').misses,{letters:'YZ'});
  assert.deepEqual(file.problems.map(p=>p.kind),['engine_report_differs']);
  assert.equal(file.problems[0].engine,'qualifies');assert.equal(file.problems[0].judged,'filled');
  assert.notEqual(file.engineSha256,file.referenceSha256);
});

test('an engine that reports an impossible layout where a fill exists is refuted, and nothing is marked impossible',()=>{
  const defeatist=doctored(`(r,args)=>{if(args.op==='start'){r.state='impossible';r.searching=false;delete r.solution;r.diagnostics=[];}}`);
  const file=runAudit(auditorOf({engineSource:defeatist,referenceSource:source}),[five],{profiles:['clean'],seeds:[1,2]});
  const p=profileOf(file,'five','clean');
  assert.equal(p.state,'unfilled');
  // A refuted claim proves nothing, so the second seed is still searched.
  assert.equal(p.searches.length,2);
  for(const x of p.searches){assert.equal(x.engineState,'impossible');assert.equal(x.check.status,'refuted');assert.equal(x.state,'unfilled');}
  assert.deepEqual(file.problems.map(q=>q.kind),['impossible_refuted','impossible_refuted']);
});

test('an engine whose fill is not what it says is rejected: an invalid fill is never a fill',()=>{
  const forger=doctored(`r=>{if(Array.isArray(r.solution)){r.solution=r.solution.slice();r.solution[0]='Q';}}`);
  const file=runAudit(auditorOf({engineSource:forger,referenceSource:source}),[five],{profiles:['clean']});
  const x=search(file,'five','clean');
  assert.equal(x.engineState,'complete');assert.equal(x.engineQualifies,true);
  assert.equal(x.state,'unfilled');assert.equal('fill' in x,false);
  assert.equal(x.rejected.rows[0],'QBCDEF');
  assert.deepEqual(x.rejected.failures,['not in the clean vocabulary: QBCDEF','not in the clean vocabulary: QGMSY']);
  assert.equal(profileOf(file,'five','clean').state,'unfilled');
  assert.deepEqual(file.problems.map(p=>p.kind),['invalid_fill']);
});

test('an unconfirmed proof is listed and never counted: the state stays unfilled',()=>{
  // The claim names the first row as the dead area; that row can be lettered, so the evaluator can neither confirm nor refute it.
  const vague=doctored(`(r,args)=>{if(args.op==='start'){r.state='impossible';r.searching=false;delete r.solution;r.diagnostics=[{type:'exhaustive_contradiction',area:true,cells:[0,1,2,3,4,5]}];}}`);
  const file=runAudit(auditorOf({engineSource:vague,referenceSource:source}),[five],{profiles:['clean']});
  const x=search(file,'five','clean');
  assert.equal(x.check.status,'unconfirmed');assert.equal(x.state,'unfilled');
  assert.equal(profileOf(file,'five','clean').state,'unfilled');
  assert.deepEqual(file.problems.map(p=>p.kind),['impossible_unconfirmed']);
});

test('a request the engine refuses is recorded as a problem and the run goes on',()=>{
  const moody=doctored(`(r,args)=>{if(args.op==='start'&&args.width===6){for(const k of Object.keys(r))delete r[k];r.ok=false;r.error='not today';}}`);
  const file=runAudit(auditorOf({engineSource:moody,referenceSource:source}),[five,even],{profiles:['clean','familiar']});
  const x=search(file,'five','clean');
  assert.equal(x.state,'unfilled');assert.equal(x.engineState,'error');assert.equal(x.error,'not today');
  assert.equal(profileOf(file,'five','clean').state,'unfilled');
  // The next layout was still searched, and its states are the true ones.
  assert.equal(profileOf(file,'even','familiar').state,'impossible');assert.equal(profileOf(file,'even','clean').state,'unfilled');
  assert.deepEqual(file.problems.map(p=>[p.kind,p.id,p.profile]),[['engine_refused','five','clean'],['engine_refused','five','familiar']]);
  assert.deepEqual(file.progress,{searches:4,of:4,complete:true});
});

test('shards cover every layout once, and their records merge into the same result',()=>{
  const catalog=Array.from({length:23},(_,k)=>({id:'L'+k,size:k%3?15:21,rows:[]}));
  for(const n of [1,2,3,5]){
    const parts=Array.from({length:n},(_,k)=>selectLayouts(catalog,{shard:k+'/'+n}).map(L=>L.id));
    assert.deepEqual(parts.flat().sort(),catalog.map(L=>L.id).sort(),'shards of '+n);
    assert.equal(new Set(parts.flat()).size,catalog.length);
  }
  assert.deepEqual(selectLayouts(catalog,{sizes:'21'}).map(L=>L.id),catalog.filter(L=>L.size===21).map(L=>L.id));
  const spread=selectLayouts(catalog,{spread:'15:4,21:2'});
  assert.equal(spread.filter(L=>L.size===15).length,4);assert.equal(spread.filter(L=>L.size===21).length,2);
  assert.equal(spread[0].id,'L0');
  // Evenly spaced: the picks of one size are not neighbours in the catalog.
  const daily=catalog.filter(L=>L.size===15).map(L=>L.id),at=spread.filter(L=>L.size===15).map(L=>daily.indexOf(L.id));
  assert.deepEqual(at,[0,3,7,11]);
  assert.deepEqual(selectLayouts(catalog,{ids:'L4,L2'}).map(L=>L.id),['L2','L4']);
  assert.throws(()=>selectLayouts(catalog,{ids:'nope'}),/No layout nope/);
  assert.throws(()=>selectLayouts(catalog,{shard:'2/2'}),/shard/);
  assert.throws(()=>selectLayouts(catalog,{spread:'15:99'}),/spread/);
  // Two shards of the real run, merged, equal the run in one piece.
  const all=[five,even];
  const a=runAudit(auditor,selectLayouts(all,{shard:'0/2'}),{seeds:[1],shard:'0/2'}),b=runAudit(auditor,selectLayouts(all,{shard:'1/2'}),{seeds:[1],shard:'1/2'});
  assert.deepEqual(a.layouts.map(L=>L.id),['five']);assert.deepEqual(b.layouts.map(L=>L.id),['even']);
  const merged=mergeRecords([a,b]);
  assert.deepEqual(merged.layouts,straight.layouts);
  assert.deepEqual(merged.progress,{searches:6,of:6,complete:true});
  assert.throws(()=>mergeRecords([a,runAudit(auditorOf({budget:{default:600}}),[even],{profiles:['familiar']})]),/cannot be combined/);
  const rows=summarize(merged);
  const row=(profile,size)=>rows.find(r=>r.profile===profile&&r.size===size);
  assert.deepEqual([row('clean',6).qualified,row('familiar',6).filled,row('curated',6).impossible,row('clean',7).unfilled,row('familiar',7).impossible],[1,1,1,1,1]);
});

test('the compact file for the app: states and starters per profile, small, and checkable later',()=>{
  // The catalog has two layouts that were searched and two that were not: "twin" carries its own
  // reference fill (N), "bare" carries nothing.
  const catalog=[{...five,referenceSolutionRows:N},even,{...five,id:'twin',referenceSolutionRows:N},{...five,id:'bare'}];
  const compact=buildCompact(mergeRecords([straight]),catalog,auditor,{pilot:true,catalogSha256:'c0',date:'2026-12-09'});
  assert.equal(compact.format,'crossstudio-layout-audit');assert.equal(compact.version,1);assert.equal(compact.pilot,true);
  assert.deepEqual(compact.profiles,['familiar','curated','clean']);
  assert.equal(compact.engineSha256,hash(source));assert.equal(compact.inputs['data/wordlist.txt'],hash(files['wordlist.txt']));
  assert.deepEqual(compact.search.budgetMs,{default:500});assert.deepEqual(compact.search.seeds,[1]);assert.equal(compact.search.clock,'counted');
  assert.deepEqual(Object.keys(compact.layouts),['five','even','twin','bare']);
  // five: Familiar has a fill that misses letters, Curated is proved impossible, Clean meets both.
  assert.equal(compact.layouts.five.s,'fiq');
  assert.deepEqual(compact.layouts.five.fills,[
    {valid:['clean'],from:'clean@1',rows:P,qualifies:true,weak:11,quality:25.9},
    {valid:['familiar','clean'],from:'familiar@1',rows:N,missing:'YZ',weak:11,quality:27.3}]);
  // even: impossible under two profiles, unfilled (nothing known) under Clean; no starter.
  assert.deepEqual(compact.layouts.even,{g:fingerprint(even.rows),s:'iiu'});
  // twin was never searched: its own reference fill is judged like any other and referenced, not copied.
  assert.equal(compact.layouts.twin.s,'f-f');
  assert.deepEqual(compact.layouts.twin.fills,[{valid:['familiar','clean'],from:'catalog',catalog:true,missing:'YZ',weak:11,quality:27.3}]);
  assert.deepEqual(compact.layouts.bare,{g:fingerprint(five.rows),s:'---'});
  assert.deepEqual(compact.counts,{familiar:{q:0,f:2,u:0,i:1,'-':1},curated:{q:0,f:0,u:0,i:2,'-':2},clean:{q:1,f:1,u:1,i:0,'-':1}});
  assert.equal(compact.starters,3);assert.equal(compact.startersFromCatalog,1);
  // The text is JSON with one layout per line.
  const text=compactText(compact);
  assert.deepEqual(JSON.parse(text),compact);
  assert.equal(text.split('\n').filter(line=>line.startsWith(' "five":')||line.startsWith(' "even":')||line.startsWith(' "twin":')||line.startsWith(' "bare":')).length,4);
  // Still true for the same engine, data and catalog.
  assert.deepEqual(verifyCompact(compact,catalog,auditor,'c0'),[]);
  // Stale: another engine bundle, a changed data input (the word YZBDAC is gone, so P no longer holds), a changed catalog.
  assert.match(verifyCompact(compact,catalog,auditorOf({engineSource:source+'\n'}),'c0').join('\n'),/another engine bundle/);
  const fewer=fileSet(wordsOf(N),wordsOf(P).concat(wordsOf(N),parity).filter(w=>w!=='YZBDAC'));
  const stale=verifyCompact(compact,catalog,auditorOf({data:name=>fewer[name]}),'c0');
  assert.deepEqual(stale,['data input changed: data/wordlist.txt','five fill 0: valid for no profile, recorded clean']);
  assert.deepEqual(verifyCompact(compact,catalog,auditor,'c1'),['the layout catalog changed']);
  const moved=catalog.map(t=>t.id==='twin'?{...t,rows:['#.....','......','......','......','.....#'],referenceSolutionRows:N}:t);
  assert.deepEqual(verifyCompact(compact,moved,auditor,'c0'),['twin: the blocks changed']);
  // A state that its fills do not support, and a format this tool does not know, are both reported.
  const edited=JSON.parse(text);edited.layouts.twin.s='q-f';
  assert.deepEqual(verifyCompact(edited,catalog,auditor,'c0'),['twin: state q for familiar does not match its fills']);
  assert.deepEqual(verifyCompact({...compact,version:2},catalog,auditor,'c0'),['unknown format or version']);
});

test('one starter serves every profile it is valid for; a wider profile gets its own only when it meets more',()=>{
  // Hand-made records, so the fills and their judgments are exactly what the case needs.
  const judged=(rows,valid,extra={})=>({rows,valid:{familiar:valid.includes('familiar'),curated:valid.includes('curated'),clean:valid.includes('clean')},
    pangram:true,missing:'',strictRepeats:[],advisoryRepeats:0,answers:11,weak:[],averageQuality:60,...extra});
  const narrow=judged(N,['familiar','curated','clean'],{weak:['ABCDEF','GHIJKL']}),wide=judged(P,['clean'],{averageQuality:70});
  const recordsOf=(a,b)=>({...straight,profiles:['familiar','clean'],layouts:[{id:'five',size:6,geometry:fingerprint(five.rows),profiles:{
    familiar:{state:'qualified',best:1,searches:[{seed:1,state:'qualified',fill:a}]},clean:{state:'qualified',best:1,searches:[{seed:1,state:'qualified',fill:b}]}}}]});
  // Both meet both requirements. Clean's own fill has fewer weak answers, yet the shared fill is the one kept.
  let compact=buildCompact(recordsOf(narrow,wide),[five],auditor);
  assert.equal(compact.layouts.five.s,'qqq');
  assert.deepEqual(compact.layouts.five.fills,[{valid:['familiar','curated','clean'],from:'familiar@1',rows:N,qualifies:true,weak:2,quality:60}]);
  // The shared fill misses a letter and Clean's own fill does not: Clean keeps its own, and its state is the better one.
  compact=buildCompact(recordsOf({...narrow,pangram:false,missing:'Q'},wide),[five],auditor);
  assert.equal(compact.layouts.five.s,'ffq');
  assert.deepEqual(compact.layouts.five.fills.map(f=>[f.from,f.valid.join(),f.qualifies===true,f.missing||'']),[['clean@1','clean',true,''],['familiar@1','familiar,curated,clean',false,'Q']]);
  // The other way round: the wider profile's own fill is the lesser one, so the shared fill serves it.
  compact=buildCompact(recordsOf(narrow,{...wide,pangram:false,missing:'Z'}),[five],auditor);
  assert.equal(compact.layouts.five.s,'qqq');assert.equal(compact.layouts.five.fills.length,1);
});

test('a layout that opens with demonstration letters keeps a starter that agrees with them',()=>{
  // Here Familiar holds P instead of N, so P is the best fill of every profile it serves; the
  // layout's own reference fill N is best for none, and is kept only because it is the one that
  // agrees with the letters the layout opens with.
  const other=fileSet(wordsOf(P)),otherAuditor=auditorOf({data:name=>other[name]});
  const demo={...five,id:'demo',manualRows:['......','......','......','......','CAEBFD'],referenceSolutionRows:N};
  const plain={...five,id:'plain',referenceSolutionRows:N};
  const records=mergeRecords([runAudit(otherAuditor,[demo,plain],{profiles:['clean']})]);
  const compact=buildCompact(records,[demo,plain],otherAuditor,{catalogSha256:'c0'});
  assert.equal(compact.layouts.demo.s,'q-q');
  assert.deepEqual(compact.layouts.demo.fills.map(f=>[f.valid.join(),f.from,f.catalog===true]),[['familiar,clean','clean@1',false],['clean','catalog',true]]);
  // Without demonstration letters the lesser fill is not kept.
  assert.deepEqual(compact.layouts.plain.fills.map(f=>f.from),['clean@1']);
  assert.equal('pilot' in compact,false);
  assert.deepEqual(verifyCompact(compact,[demo,plain],otherAuditor,'c0'),[]);
});
