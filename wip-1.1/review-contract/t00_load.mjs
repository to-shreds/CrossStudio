import {engine,realLoad,banned,show,source} from './lib.mjs';
import fs from 'node:fs';
// Is the bundle the same as the sources (so src line numbers apply)?
for(const f of ['adapter.js','policy.js','fillrun.js','fill2.js','witness.js']){
  const s=fs.readFileSync('/home/user/CrossStudio/engine/src/'+f,'utf8');
  console.log(f,'in bundle verbatim:',source.includes(s));
}
let t=Date.now();const load=realLoad();show('read files ms',Date.now()-t);
t=Date.now();const call=engine(load);show('loadDictionary ms',Date.now()-t);show('loaded',call.loaded);
for(const extra of [{},{familiarOnly:true},{profile:'curated'},{profile:'curated',advanced:true},{minScore:40}]){
  t=Date.now();const r=call({op:'eligibility',words:[],banned,...extra});show(JSON.stringify(extra)+' size',r.eligibleEntries+' in '+(Date.now()-t)+' ms');
}
show('spec words curated',call({op:'eligibility',words:['CORA','INA','LILI','YASIR','YAZIR','OBOE','EON','QUIP','VEX','ZITI','JINX','EPEE'],banned,profile:'curated'}).words.map(w=>w.word+':'+w.eligible).join(' '));
show('mem MB',Math.round(process.memoryUsage().rss/1048576));
