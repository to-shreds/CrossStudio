// Real dictionary, 15x15: odd `required` items become literal answers; profile switches leak.
import {engine,run,show,catalog,cellsOf,banned,answers} from './lib.mjs';
const cat=catalog();const L=cat.find(c=>c.id==='open-15-4');
const call=engine();
const policy={pangram:'off',duplication:'off',intensity:'quick',budgetMs:8000};
const words=s=>answers(s.solution,15,15).map(a=>a.word);
const lens={};for(const a of answers(cellsOf(L).map(c=>c===' '?'A':c),15,15))lens[a.word.length]=(lens[a.word.length]||0)+1;
show('slot lengths of open-15-4',lens);
for(const [label,required] of [['[null]',[null]],['[{word:null}]',[{word:null}]],['[true]',[true]],['[{}] (12 letters: OBJECTOBJECT)',[{}]],['["CAFÉS"]',['CAFÉS']],['["naïve"]',['naïve']]]){
  const t=Date.now();
  const first=call({op:'start',solver:2,revision:1,width:15,height:15,cells:cellsOf(L),banned,profile:'curated',advanced:true,seed:1,required,policy});
  const s=first.searching?run(call,1):first;
  const w=s.solution?words(s):[];
  show('required '+label,{state:s.state,valid:s.validation&&s.validation.valid,requiredWords:s.validation&&s.validation.requiredWords,requiredExceptions:s.validation&&s.validation.requiredExceptions,
    holds:['NULL','TRUE','OBJECTOBJECT','CAFS','CAFES','NAVE','NAIVE'].filter(x=>w.includes(x)),diag:s.diagnostics.map(d=>d.type+':'+(d.word||'')),ms:Date.now()-t});
}
