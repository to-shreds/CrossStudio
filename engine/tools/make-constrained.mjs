// Builds fixtures/bench-1.1/constrained.json: the benchmark cases that are not cold empty grids.
//
// Every case is derived deterministically (fixed random seed) from committed inputs only:
//   - gallery layouts (fixtures/bench-1.1/catalog.json),
//   - fills that the published 1.0.0 engine produced for those layouts
//     (tests/evidence/1.1/baseline/base-default-familiar-*.json), used as "what a constructor
//     already had in the grid", so no case leans on a fill the 1.1 solver made,
//   - Familiar answers drawn from the pinned dictionary (through the engine's `eligibility` op;
//     Clean answers for lengths the Familiar list barely covers),
//   - the two rebus fixtures of fixtures/phase2.
//
// Kinds (engine/tools/bench.mjs explains how each reaches an engine):
//   locked    rows hold fixed letters: placed theme answers or explicit locks. Hard for every engine.
//   typed     `typed` rows hold ordinary unlocked answers. The 1.0 app fixed them; in 1.1 an
//             explicit fill may replace them (they are passed as an expendable starting point).
//   edited    like typed, but nearly the whole grid is present and one region was cleared.
//   required  `required` lists words that must appear somewhere; the grid is empty. 1.0 has no
//             such request, so 1.0 engines record these cases as unsupported.
//   conflict  locked answers that cannot all stand (a crossing answer has no candidate). The
//             right outcome is a prompt, proven "impossible", never a fill and never a timeout.
// "known" cases come from a real fill, so a completion is known to exist; "drawn" cases use
// answers drawn at random and may be impossible, which is itself a representative situation.
//
// Usage: node engine/tools/make-constrained.mjs   (needs engine/dist/crossword-engine.js)
import fs from 'node:fs';
import vm from 'node:vm';
import path from 'node:path';
const root=path.resolve(import.meta.dirname,'../..');
const read=file=>fs.readFileSync(path.resolve(root,file),'utf8');
const json=file=>JSON.parse(read(file));

function mulberry(seed){let a=seed>>>0;return()=>{a=(a+0x6D2B79F5)>>>0;let t=a;t=Math.imul(t^(t>>>15),t|1);t^=t+Math.imul(t^(t>>>7),t|61);return((t^(t>>>14))>>>0)/4294967296;};}
const rng=mulberry(20261209);
const pick=list=>list[Math.floor(rng()*list.length)];
const shuffle=list=>{const a=list.slice();for(let i=a.length-1;i>0;i--){const j=Math.floor(rng()*(i+1));[a[i],a[j]]=[a[j],a[i]];}return a;};

const catalog=json('fixtures/bench-1.1/catalog.json').cases;
const fills=new Map();
for(const k of [0,1,2])for(const r of json(`tests/evidence/1.1/baseline/base-default-familiar-${k}.json`).results)
  if(r.solution&&r.solution.every(row=>row.every(t=>t.length===1)))fills.set(r.id,r.solution.map(row=>row.join('')));

// Familiar answers by length, from the pinned dictionary.
const ctx=vm.createContext({});vm.runInContext(read('engine/dist/crossword-engine.js'),ctx);
const call=a=>{const r=JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(a)));if(r.ok===false)throw Error(r.error);return r;};
const data=n=>read('data/'+n);
const banned=data('default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
call({op:'loadDictionary',text:data('wordlist.txt'),qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt'),
  familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt'),curatedRules:data('curated-rules.txt')});
const listed=data('wordlist.txt').split(/\r?\n/).map(l=>l.split(';')).filter(p=>p.length===2&&Number(p[1])>=50).map(p=>p[0].trim().toUpperCase()).filter(w=>/^[A-Z]+$/.test(w));
const verdicts=call({op:'eligibility',words:listed,banned,familiarOnly:true,minScore:50}).words;
const byLength=new Map(),cleanByLength=new Map();
const add=(map,w)=>{if(!map.has(w.length))map.set(w.length,[]);map.get(w.length).push(w);};
for(const v of verdicts)if(v.eligible)add(byLength,v.word);
for(const v of call({op:'eligibility',words:listed,banned,minScore:50}).words)if(v.eligible)add(cleanByLength,v.word);
// Lengths of 16 and more have no or almost no Familiar answer; a drawn theme answer of such a
// length comes from the Clean list, as a constructor's own long theme phrase would.
for(const [len,words] of cleanByLength)if(!byLength.has(len)||byLength.get(len).length<10)byLength.set(len,words);

function slotsOf(rows){
  const n=rows.length,w=rows[0].length,out=[];
  for(let y=0;y<n;y++)for(let x=0;x<w;x++){
    if(rows[y][x]==='#')continue;
    if(x===0||rows[y][x-1]==='#'){let e=x;while(e<w&&rows[y][e]!=='#')e++;if(e-x>=3)out.push({dir:'A',cells:Array.from({length:e-x},(_,k)=>[y,x+k])});}
    if(y===0||rows[y-1][x]==='#'){let e=y;while(e<n&&rows[e][x]!=='#')e++;if(e-y>=3)out.push({dir:'D',cells:Array.from({length:e-y},(_,k)=>[y+k,x])});}
  }
  return out;
}
const blank=rows=>rows.map(r=>r.split(''));
const join=grid=>grid.map(r=>r.join(''));
const put=(grid,slot,word)=>slot.cells.forEach(([y,x],k)=>{grid[y][x]=word[k];});
const wordAt=(fill,slot)=>slot.cells.map(([y,x])=>fill[y][x]).join('');
const touches=(a,b)=>a.cells.some(([y,x])=>b.cells.some(([v,u])=>Math.abs(y-v)+Math.abs(x-u)<=1));
const base=c=>({size:c.size,width:c.width,height:c.height,layout:c.id});

// sunday-manual-practice is original-21-4 with two sample entries already fixed, so it would repeat that layout.
const daily=catalog.filter(c=>c.size===15),sunday=catalog.filter(c=>c.size===21&&c.id!=='sunday-manual-practice');
const withFill=list=>list.filter(c=>fills.has(c.id));
const cases=[];
const used=new Set();
const take=(list,count,test=()=>true)=>{const out=[];for(const c of shuffle(list)){if(out.length===count)break;if(used.has(c.id)||!test(c))continue;used.add(c.id);out.push(c);}if(out.length<count)throw Error('Not enough layouts for a case family');return out;};

// 1. Locked theme answers taken from a real fill: every Across answer of nine or more letters.
const longAcross=c=>slotsOf(c.rows).filter(s=>s.dir==='A'&&s.cells.length>=9);
for(const [list,count,tag] of [[withFill(daily),6,'15'],[withFill(sunday),3,'21']]){
  take(list,count,c=>longAcross(c).length>=2&&longAcross(c).length<=6).forEach((c,k)=>{
    const grid=blank(c.rows),fill=fills.get(c.id),locked=[];
    for(const s of longAcross(c)){const w=wordAt(fill,s);put(grid,s,w);locked.push(w);}
    cases.push({id:`locked-known-${tag}-${k+1}`,...base(c),kind:'locked',source:'known',rows:join(grid),locked});
  });
}
// 2. Locked theme answers drawn at random: every Across slot of ten or more letters. A draw is
// kept only if every answer crossing two or more locked squares still has at least one Clean
// candidate, because a constructor sees a dead crossing at once and would not keep that set.
// Whether the whole grid can then be filled is unknown. The first dead draw met is kept as the
// one "conflict" case: locks that cannot all stand, which an engine should report, not time out on.
const rails=c=>slotsOf(c.rows).filter(s=>s.dir==='A'&&s.cells.length>=10);
const matches=(len,pattern)=>(cleanByLength.get(len)||[]).some(w=>pattern.every((ch,k)=>ch===null||w[k]===ch));
function deadCrossing(c,grid){
  for(const s of slotsOf(c.rows)){
    const pattern=s.cells.map(([y,x])=>/[A-Z]/.test(grid[y][x])?grid[y][x]:null);
    const fixed=pattern.filter(Boolean).length;
    if(fixed>=2&&fixed<pattern.length&&!matches(pattern.length,pattern))return true;
  }
  return false;
}
let conflict=null;
for(const [list,count,tag] of [[daily,6,'15'],[sunday,3,'21']]){
  let made=0;
  for(const c of shuffle(list)){
    if(made===count)break;
    if(used.has(c.id)||rails(c).length<2||rails(c).length>5||!rails(c).every(s=>byLength.has(s.cells.length)))continue;
    let grid,locked,draws=0;
    do{
      grid=blank(c.rows);locked=[];draws++;
      for(const s of rails(c)){let w;do w=pick(byLength.get(s.cells.length));while(locked.includes(w));put(grid,s,w);locked.push(w);}
      if(deadCrossing(c,grid)&&!conflict&&tag==='15')conflict={id:'locked-conflict-15-1',...base(c),kind:'conflict',source:'drawn',rows:join(grid),locked};
    }while(deadCrossing(c,grid)&&draws<400);
    if(deadCrossing(c,grid))continue;   // no live theme set found for this layout; try another layout
    used.add(c.id);made++;
    cases.push({id:`locked-drawn-${tag}-${made}`,...base(c),kind:'locked',source:'drawn',draws,rows:join(grid),locked});
  }
  if(made<count)throw Error('Not enough layouts with a live drawn theme set');
}
if(conflict)cases.push(conflict);
// 3. Typed, unlocked answers taken from a real fill: four answers of five to eight letters that do not touch.
function scattered(c,count,min,max){
  const chosen=[];
  for(const s of shuffle(slotsOf(c.rows).filter(s=>s.cells.length>=min&&s.cells.length<=max))){
    if(chosen.length===count)break;
    if(chosen.filter(t=>t.dir===s.dir).length>=Math.ceil(count/2))continue;
    if(chosen.some(t=>touches(s,t)))continue;
    chosen.push(s);
  }
  return chosen.length===count?chosen:null;
}
for(const [list,count,tag] of [[withFill(daily),6,'15'],[withFill(sunday),2,'21']]){
  take(list,count).forEach((c,k)=>{
    const slots=scattered(c,4,5,8);if(!slots)throw Error('No scattered slots in '+c.id);
    const grid=blank(c.rows),fill=fills.get(c.id),typed=[];
    for(const s of slots){const w=wordAt(fill,s);put(grid,s,w);typed.push(w);}
    cases.push({id:`typed-known-${tag}-${k+1}`,...base(c),kind:'typed',source:'known',rows:c.rows,typed:join(grid),typedAnswers:typed});
  });
}
// 4. Typed, unlocked answers drawn at random: three answers of six to eight letters. May be impossible to keep.
take(daily,4).forEach((c,k)=>{
  const slots=scattered(c,3,6,8);if(!slots)throw Error('No scattered slots in '+c.id);
  const grid=blank(c.rows),typed=[];
  for(const s of slots){let w;do w=pick(byLength.get(s.cells.length));while(typed.includes(w));put(grid,s,w);typed.push(w);}
  cases.push({id:`typed-drawn-15-${k+1}`,...base(c),kind:'typed',source:'drawn',rows:c.rows,typed:join(grid),typedAnswers:typed});
});
// 5. Edited: a real fill with one square region cleared (a corner or the centre).
for(const [list,count,tag,span] of [[withFill(daily),4,'15',6],[withFill(sunday),2,'21',8]]){
  take(list,count).forEach((c,k)=>{
    const n=c.size,grid=fills.get(c.id).map(r=>r.split(''));
    const [y0,x0]=[[0,0],[0,n-span],[n-span,0],[n-span,n-span],[Math.floor((n-span)/2),Math.floor((n-span)/2)]][(k*2+1)%5];
    let cleared=0;
    for(let y=y0;y<y0+span;y++)for(let x=x0;x<x0+span;x++)if(grid[y][x]!=='#'){grid[y][x]='.';cleared++;}
    cases.push({id:`edited-${tag}-${k+1}`,...base(c),kind:'edited',source:'known',rows:c.rows,typed:join(grid),clearedSquares:cleared,clearedFrom:[y0,x0],clearedSpan:span});
  });
}
// 6. Required words on an empty grid. Lengths are ones the layout has at least two slots for.
function requiredFor(c,count,custom){
  const histogram=new Map();for(const s of slotsOf(c.rows))histogram.set(s.cells.length,(histogram.get(s.cells.length)||0)+1);
  const lengths=Array.from(histogram).filter(([len,k])=>len>=6&&len<=11&&k>=2&&byLength.has(len)).map(([len])=>len);
  if(lengths.length<2)return null;
  const words=[],spent=new Map();
  if(custom){if(!histogram.has(custom.length))return null;words.push(custom);spent.set(custom.length,1);}
  let guard=0;
  while(words.length<count&&guard++<500){
    const len=pick(lengths);if((spent.get(len)||0)>=histogram.get(len)-1)continue;
    const w=pick(byLength.get(len));if(words.includes(w))continue;
    words.push(w);spent.set(len,(spent.get(len)||0)+1);
  }
  return words.length===count?words:null;
}
[[daily,[2,3,3,4,4,5],'15'],[sunday,[3,4,6],'21']].forEach(([list,counts,tag])=>counts.forEach((count,k)=>{
  const custom=tag==='15'&&k===2?'GRIDSMITH':null;
  let words=null;
  const [c]=take(list,1,x=>!!(words=requiredFor(x,count,custom)));
  cases.push({id:`required-${tag}-${k+1}`,...base(c),kind:'required',rows:c.rows,required:words,...(custom?{customRequired:[custom]}:{})});
}));
// 6b. Required words taken from a real fill, so a fill holding all of them is known to exist.
for(const [list,count,tag,want] of [[withFill(daily),4,'15',4],[withFill(sunday),2,'21',5]]){
  take(list,count).forEach((c,k)=>{
    const fill=fills.get(c.id),words=[];
    for(const s of shuffle(slotsOf(c.rows).filter(s=>s.cells.length>=6&&s.cells.length<=11))){if(words.length===want)break;const w=wordAt(fill,s);if(!words.includes(w))words.push(w);}
    cases.push({id:`required-known-${tag}-${k+1}`,...base(c),kind:'required',source:'known',rows:c.rows,required:words});
  });
}
// 7. Rebus: one locked multi-letter square on each size.
for(const name of ['rebus-15','rebus-21']){
  const f=json(`fixtures/phase2/${name}.json`);
  cases.push({id:`locked-${name}`,size:f.width,width:f.width,height:f.height,layout:f.id,kind:'locked',source:'rebus',cells:f.cells,rebusCell:f.rebusCell,rebusToken:f.rebusToken});
}

fs.writeFileSync(path.resolve(root,'fixtures/bench-1.1/constrained.json'),JSON.stringify({name:'constrained',
  description:'Benchmark cases that are not cold empty grids: locked theme answers, ordinary typed answers, edited fills, required words and rebus squares. Built by engine/tools/make-constrained.mjs from committed inputs with a fixed random seed.',
  cases},null,1)+'\n');
const tally={};for(const c of cases)tally[c.kind+' '+c.size]=(tally[c.kind+' '+c.size]||0)+1;
console.log(cases.length+' cases',JSON.stringify(tally));
