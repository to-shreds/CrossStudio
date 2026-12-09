// Item 5. Single-call durations of `start` and `step` through the public API with the real
// dictionary. The app's loop is reproduced: `step` with budgetMs 18 until `searching` is false.
//   node t30_timing.mjs <15|21> <plain|timed> <budgetMs or 0 for the engine default> <id,id,...>
// plain = the shipped bundle; timed = the scratch copy with coarse timers (probe.mjs) to name the
// code responsible for slow calls. Durations are of CrosswordEngine.command(json) alone (the JSON
// string in, the JSON string out); the reply is parsed outside the timed span.
import fs from 'node:fs';
import vm from 'node:vm';
import {performance} from 'node:perf_hooks';
import {source,realLoad,banned,catalog,cellsOf} from './lib.mjs';
const [size,variant,budgetArg,idsArg]=process.argv.slice(2);
const timedRun=variant==='timed';
let src=source;
if(timedRun)src=(await import('./probe.mjs')).timed;
const mem=()=>{const m=process.memoryUsage();return {rss:m.rss,heapUsed:m.heapUsed,heapTotal:m.heapTotal,external:m.external,arrayBuffers:m.arrayBuffers};};
const MB=v=>Math.round(v/1048576);
const peak={rss:0,heapUsed:0,heapTotal:0,external:0,arrayBuffers:0};
const note=()=>{const m=mem();for(const k in peak)if(m[k]>peak[k])peak[k]=m[k];return m;};
const showMem=(label,m)=>console.log('MEM '+label.padEnd(34),'rss',MB(m.rss),'heapUsed',MB(m.heapUsed),'heapTotal',MB(m.heapTotal),'external',MB(m.external),'arrayBuffers',MB(m.arrayBuffers));
showMem('process start',note());
const ctx=vm.createContext({__clock:()=>performance.now()});
const t0=performance.now();vm.runInContext(src,ctx);
console.log('evaluate bundle',(performance.now()-t0).toFixed(1),'ms');
const command=timedRun?ctx.CrosswordEngineTimed.command:ctx.CrosswordEngine.command;
const take=()=>timedRun?ctx.__timing.take():null;
function timedCall(args){
  const json=JSON.stringify(args);
  const a=performance.now();const out=command(json);const ms=performance.now()-a;
  return {ms,bytes:out.length,reply:JSON.parse(out),parts:take()};
}
const top=(parts,n=7)=>parts?Object.entries(parts).filter(e=>e[1][0]>=1).sort((x,y)=>y[1][0]-x[1][0]).slice(0,n).map(([k,v])=>k+' '+v[0]+'ms'+(v[1]>1?' x'+v[1]:'')).join('; '):'';
// 1. Load exactly as a caller that knows its settings would: profile arguments in loadDictionary.
const load=realLoad();
const settings={minScore:50,banned,profile:'curated',advanced:true};
let r=timedCall({op:'loadDictionary',...load,...settings});
console.log('loadDictionary (Curated + Advanced profile built here)',r.ms.toFixed(0),'ms; eligible',r.reply.eligibleEntries,timedRun?'| '+top(r.parts,10):'');
showMem('after loadDictionary',note());
const ids=idsArg.split(',');
const cases=catalog().filter(c=>ids.includes(c.id));
const policy={pangram:'require',duplication:'require',intensity:'quick',...(Number(budgetArg)?{budgetMs:Number(budgetArg)}:{})};
const q=(a,p)=>a.length?a[Math.min(a.length-1,Math.floor(a.length*p))]:null;
const rows=[];let revision=0;
for(const c of cases){
  revision++;
  const startArgs={op:'start',solver:2,revision,width:c.size,height:c.size,cells:cellsOf(c),seed:1,...settings,policy};
  const began=performance.now();
  const st=timedCall(startArgs);
  if(st.reply.ok===false)throw Error(st.reply.error);
  console.log('\n'+c.id,'start',st.ms.toFixed(1),'ms reply',st.bytes,'bytes',timedRun?'| '+top(st.parts,10):'');
  const d=[],slow=[];let s=st.reply,steps=0,lastSerial=s.resultSerial,maxBytes=st.bytes,firstFill=null,byPhase={};const agg={};
  while(s.searching){
    const phaseBefore=s.phase;
    const x=timedCall({op:'step',revision,budgetMs:18});
    s=x.reply;steps++;d.push(x.ms);if(x.bytes>maxBytes)maxBytes=x.bytes;
    if(x.parts)for(const [k,v] of Object.entries(x.parts)){const e=agg[k]||(agg[k]=[0,0,0]);e[0]+=v[0];e[1]+=v[1];if(v[2]>e[2])e[2]=v[2];}
    const p=byPhase[phaseBefore]||(byPhase[phaseBefore]={n:0,over25:0,over60:0,max:0});p.n++;if(x.ms>25)p.over25++;if(x.ms>60)p.over60++;if(x.ms>p.max)p.max=x.ms;
    if(s.solution&&firstFill===null)firstFill=performance.now()-began;
    if(x.ms>40)slow.push({step:steps,ms:Math.round(x.ms*10)/10,phase:phaseBefore+'>'+s.phase,newFill:s.resultSerial!==lastSerial,at:Math.round(performance.now()-began),parts:top(x.parts)});
    lastSerial=s.resultSerial;
    if((steps&15)===0)note();
  }
  note();
  const sorted=d.slice().sort((a,b)=>a-b);
  const row={id:c.id,size:c.size,startMs:Math.round(st.ms*10)/10,steps,median:q(sorted,0.5),p95:q(sorted,0.95),p99:q(sorted,0.99),max:sorted[sorted.length-1],
    over25:d.filter(v=>v>25).length,over40:d.filter(v=>v>40).length,over60:d.filter(v=>v>60).length,over100:d.filter(v=>v>100).length,
    wallMs:Math.round(performance.now()-began),firstFillMs:firstFill===null?null:Math.round(firstFill),state:s.state,policyState:s.policyState,reason:s.policyReason,maxReplyBytes:maxBytes,finalReplyBytes:JSON.stringify(s).length};
  rows.push(row);
  console.log(' steps',steps,'median',row.median.toFixed(1),'p95',row.p95.toFixed(1),'p99',row.p99.toFixed(1),'max',row.max.toFixed(1),'| >25ms',row.over25,'>40ms',row.over40,'>60ms',row.over60,'>100ms',row.over100,
    '| wall',row.wallMs,'first fill',row.firstFillMs,'|',s.state,s.policyState,s.policyReason,'| reply bytes max',maxBytes);
  console.log(' by phase',JSON.stringify(Object.fromEntries(Object.entries(byPhase).map(([k,v])=>[k,{n:v.n,over25:v.over25,over60:v.over60,max:Math.round(v.max*10)/10}]))));
  console.log(' stats',JSON.stringify(s.policyStats));
  for(const x of slow.sort((a,b)=>b.ms-a.ms).slice(0,timedRun?8:5))console.log('  slow',JSON.stringify(x));
  if(timedRun)console.log(' totals over the run [total ms, calls, longest single call ms]:',Object.entries(agg).sort((x,y)=>y[1][0]-x[1][0]).map(([k,v])=>k+' '+JSON.stringify([Math.round(v[0]),v[1],Math.round(v[2]*10)/10])).join('; '));
  showMem('after '+c.id,mem());
}
showMem('PEAK over this process',peak);
if(global.gc){global.gc();showMem('after a forced collection',mem());}
// 2. Start latency when a setting changes (each is one synchronous call).
const c=cases[0];
const again=(label,extra)=>{revision++;const x=timedCall({op:'start',solver:2,revision,width:c.size,height:c.size,cells:cellsOf(c),seed:1,...settings,policy,...extra});
  console.log('start, '+label.padEnd(46),x.ms.toFixed(0).padStart(5),'ms',timedRun?'| '+top(x.parts,8):'');timedCall({op:'cancel',revision});};
again('same settings (no rebuild)',{});
again('one more banned word',{banned:[...banned,'OBOE']});
again('same ban list again (no rebuild)',{banned:[...banned,'OBOE']});
again('one Preferred rating',{ratings:{preferred:['QUIP'],discouraged:[]}});
again('switch to Familiar',{profile:undefined,familiarOnly:true});
again('back to Curated',{});
again('Curated without Advanced',{advanced:false});
fs.writeFileSync(`/home/user/work/review-contract/timing-${size}-${variant}.json`,JSON.stringify({rows,peak},null,1));
