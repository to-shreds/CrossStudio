import {loadFill2,slotsFor,seeded,show} from './lib.mjs';
const Fill2=loadFill2();
const W=6,H=3,cells=Array(18).fill(' ');
const list=['BOXTOP;100','TOPHAT;50','MMMMMM;100','NUCLEI;100','BMT','OMO','XMP','TMH','OMA','PMT','TMN','OMU','PMC','HML','AME','TMI'].map(w=>w.includes(';')?w:w+';100');
const lex=new Fill2.Lexicon(list.map(l=>{const [w,s]=l.split(';');return [w,Number(s)];}));
const slots=slotsFor(W,H,cells);
const fam={BOXTOP:['BOXTOP','BOX','TOP'],TOPHAT:['TOPHAT','TOP','HAT']};
const keysOf=w=>fam[w]||[w];
for(const complete of [false,true]){
  const s=new Fill2.FillSearch(lex,W,H,cells,slots,{random:seeded(1),keysOf,allowed:new Set(),complete,proofEvery:complete?0:3,phase:2});
  // trace assigns
  const origAssign=s.assign.bind(s);
  s.assign=(a,id)=>{const ok=origAssign(a,id);console.log('  assign slot',a,s.data[a].words[id],'->',ok,'restarts',s.restarts,'complete',s.complete);return ok;};
  const origNext=s.nextCandidate.bind(s);
  s.nextCandidate=f=>{const id=origNext(f);console.log('  nextCandidate slot',f.slot,'order',f.order.map(i=>s.data[f.slot].words[i]).join(','),'->',id<0?'none':s.data[f.slot].words[id],'activeKeys',Array.from(s.activeKeys.keys()).join(','));return id;};
  let guard=0;while(!s.completed&&guard++<1000)s.step(20);
  console.log('complete option',complete,'=> solution',s.solution&&show(s.solution,W),'proof',s.proof,'restarts',s.restarts);
}
