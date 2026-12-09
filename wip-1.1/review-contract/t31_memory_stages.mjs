// Item 5. Retained memory after each stage of bringing the engine up, measured after a forced
// collection with the harness's own copies of the input files released first.
//   node --expose-gc t31_memory_stages.mjs
import vm from 'node:vm';
import {performance} from 'node:perf_hooks';
import {source,data,banned,catalog,cellsOf} from './lib.mjs';
const MB=v=>(v/1048576).toFixed(0);
const show=label=>{global.gc();global.gc();const m=process.memoryUsage();console.log(label.padEnd(64),'heapUsed',MB(m.heapUsed).padStart(4),'MB  external',MB(m.external).padStart(3),'MB  rss',MB(m.rss).padStart(4),'MB');};
show('process start');
const ctx=vm.createContext({});vm.runInContext(source,ctx);
const call=a=>{const json=JSON.stringify(a);const t=performance.now();const out=ctx.CrosswordEngine.command(json);const ms=performance.now()-t;const r=JSON.parse(out);if(r.ok===false)throw Error(r.error);return ms;};
show('bundle evaluated');
let ms=call({op:'loadDictionary',text:data('wordlist.txt'),familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt'),minScore:50,banned,familiarOnly:true});
show('loadDictionary as the 1.0 app does (Familiar), '+ms.toFixed(0)+' ms');
ms=call({op:'loadQuality',qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt'),familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt'),curatedRules:data('curated-rules.txt')});
show('+ loadQuality with the Curated rules, '+ms.toFixed(0)+' ms');
const c=catalog().find(x=>x.id==='original-21-4');
const args={op:'start',solver:2,revision:1,width:21,height:21,cells:cellsOf(c),seed:1,minScore:50,banned,profile:'curated',advanced:true,policy:{pangram:'require',duplication:'require',intensity:'quick'}};
ms=call(args);
show('+ first start, Curated + Advanced, 21x21 (profile built here), '+ms.toFixed(0)+' ms');
call({op:'cancel',revision:1});
show('  after cancel');
ms=call({...args,revision:2,profile:undefined,familiarOnly:true});call({op:'cancel',revision:2});
show('+ start under Familiar + Advanced, '+ms.toFixed(0)+' ms');
ms=call({...args,revision:3});
show('+ start under Curated again, '+ms.toFixed(0)+' ms');
let s={searching:true},steps=0,peak={heapUsed:0,external:0,rss:0,arrayBuffers:0};
const t0=performance.now();
while(s.searching&&performance.now()-t0<8000){s=JSON.parse(ctx.CrosswordEngine.command('{"op":"step","revision":3,"budgetMs":18}'));if((++steps&7)===0){const m=process.memoryUsage();for(const k in peak)if(m[k]>peak[k])peak[k]=m[k];}}
console.log('8 s of stepping on 21x21: peak without forcing collection: heapUsed',MB(peak.heapUsed),'MB external',MB(peak.external),'MB (arrayBuffers',MB(peak.arrayBuffers),'MB) rss',MB(peak.rss),'MB; state',s.state);
show('  after the run');
