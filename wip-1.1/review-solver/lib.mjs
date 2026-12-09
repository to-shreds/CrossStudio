// Shared helpers for the solver review. Everything here is written apart from the engine:
// slot derivation, brute-force enumeration and the fill checker do not call engine code.
import fs from 'node:fs';
import vm from 'node:vm';
export const REPO='/home/user/CrossStudio';
const bundleSource=fs.readFileSync(REPO+'/engine/dist/crossword-engine.js','utf8');
const fill2Source=fs.readFileSync(REPO+'/engine/src/fill2.js','utf8');

const scripts=new Map();
function scriptFor(source){let sc=scripts.get(source);if(!sc){sc=new vm.Script(source);scripts.set(source,sc);}return sc;}

// clock: null (real clock) or {rate} (each Date.now() call advances rate ms; the tests use 1/8).
export function loadEngine(words,load={},clock=null,source=bundleSource){
  const ctx=vm.createContext({});
  if(clock)vm.runInContext(`(()=>{const Real=Date;let calls=0;const rate=${Number(clock.rate)};const now=()=>Math.floor(calls++*rate);
    globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};
    globalThis.__clockCalls=()=>calls;})();`,ctx);
  // Any use of Math.random inside the engine is a determinism leak: count it.
  vm.runInContext(`(()=>{const r=Math.random;let n=0;Math.random=()=>{n++;return r();};globalThis.__randomCalls=()=>n;})();`,ctx);
  scriptFor(source).runInContext(ctx);
  const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));
  call.ctx=ctx;
  call.randomCalls=()=>vm.runInContext('__randomCalls()',ctx);
  if(words!==null){
    const loaded=call({op:'loadDictionary',text:words,...load});
    if(!loaded.ok)throw Error('loadDictionary: '+loaded.error);
    call.loaded=loaded;
  }
  return call;
}

export function runToEnd(call,revision,opts={}){
  const maxSteps=opts.maxSteps||2000000,budgetMs=opts.budgetMs||20;
  let s=call({op:'snapshot'}),steps=0;const states=[];let firstSolution=null;
  while(s.searching&&steps++<maxSteps){
    s=call({op:'step',revision,budgetMs});
    if(s.solution&&!firstSolution)firstSolution=s.solution;
    if(opts.onStep)opts.onStep(s);
  }
  s.stepsTaken=steps;s.firstSolution=firstSolution||s.solution;
  return s;
}

// A fresh vm context holding the Fill2 search core alone.
export function loadFill2(clock=null){
  const ctx=vm.createContext({});
  if(clock)vm.runInContext(`(()=>{const Real=Date;let calls=0;const rate=${Number(clock.rate)};const now=()=>Math.floor(calls++*rate);
    globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};})();`,ctx);
  vm.runInContext(fill2Source+'\nglobalThis.Fill2=Fill2;',ctx);
  return ctx.Fill2;
}

// Independent slot derivation: every maximal run of non-block squares, across then down per
// starting square, in the same order the engine numbers them.
export function slotsFor(width,height,cells){
  const slots=[];let number=0;
  for(let i=0;i<cells.length;i++){
    if(cells[i]==='.')continue;
    const x=i%width,y=(i-x)/width;
    const across=x===0||cells[i-1]==='.',down=y===0||cells[i-width]==='.';
    if(across||down)number++;
    for(const dir of [0,1]){
      if(!(dir===0?across:down))continue;
      const idx=[];let xx=x,yy=y;
      while(xx<width&&yy<height&&cells[yy*width+xx]!=='.'){idx.push(yy*width+xx);if(dir===0)xx++;else yy++;}
      const widths=idx.map(k=>cells[k]===' '?1:cells[k].length);
      const offsets=[];let n=0;for(const w of widths){offsets.push(n);n+=w;}
      slots.push({index:slots.length,number,direction:dir,cells:idx,widths,offsets,expandedLength:n,pattern:idx.map(k=>cells[k]).join('')});
    }
  }
  return slots;
}

export function seeded(seed){
  let n=seed|0;
  return ()=>{n=(n+0x6D2B79F5)|0;let t=Math.imul(n^(n>>>15),1|n);t^=t+Math.imul(t^(t>>>7),61|t);return((t^(t>>>14))>>>0)/4294967296;};
}

// Brute force. Enumerates every valid fill of the grid:
//   - locked squares (cells[i] not ' ' and not '.') keep their token;
//   - every answer that is not entirely locked is in `words` (a Set) or in `custom` (a Set);
//   - no two answers are the same string;
//   - every word of `required` is an answer; with requiredSlots (Map word -> Set of slot indexes,
//     optional) it must be in one of those slots or be an entirely locked answer.
// Method: squares in reading order, one letter at a time; the answer through a square in each
// direction is complete up to that square, so it is checked against the set of prefixes of the
// words that fit the answer's locked squares. onFill(solution, answers) returns true to stop.
// Returns {count, stopped, nodes, overflow}.
export function brute(width,height,cells,words,opts={}){
  const slots=opts.slots||slotsFor(width,height,cells);
  const custom=opts.custom||new Set(),required=opts.required||[],requiredSlots=opts.requiredSlots||null;
  const limitNodes=opts.limitNodes||Infinity;
  const pool=new Map();
  const add=w=>{if(!pool.has(w.length))pool.set(w.length,[]);pool.get(w.length).push(w);};
  for(const w of words)add(w);for(const w of custom)if(!words.has(w))add(w);
  const locked=slots.map(s=>s.cells.every(i=>cells[i]!==' '));
  const letters=new Set();
  for(const list of pool.values())for(const w of list)for(const ch of w)letters.add(ch);
  const alphabet=Array.from(letters).sort();
  // Per slot: the set of prefixes (cut at square boundaries) of the words that fit its locks.
  const prefixes=slots.map((s,a)=>{
    const set=new Set();
    const list=locked[a]?[s.cells.map(i=>cells[i]).join('')]:(pool.get(s.expandedLength)||[]).filter(w=>s.cells.every((i,p)=>cells[i]===' '||w.substr(s.offsets[p],s.widths[p])===cells[i]));
    for(const w of list)for(let p=0;p<s.cells.length;p++)set.add(w.slice(0,s.offsets[p]+s.widths[p]));
    return set;
  });
  const acrossOf=new Map(),downOf=new Map();
  for(const s of slots)s.cells.forEach((i,p)=>{(s.direction===0?acrossOf:downOf).set(i,[s.index,p]);});
  const order=[];for(let i=0;i<cells.length;i++)if(cells[i]!=='.')order.push(i);
  const grid=cells.slice();
  const partial=slots.map(()=>'');   // current prefix of each slot
  let count=0,stopped=false,nodes=0,overflow=false;
  const finish=()=>{
    const answers=slots.map(s=>s.cells.map(i=>grid[i]).join(''));
    if(new Set(answers).size!==answers.length)return;
    for(const r of required){
      let ok=false;
      for(let a=0;a<slots.length;a++)if(answers[a]===r&&(!requiredSlots||!requiredSlots.has(r)||requiredSlots.get(r).has(a)||locked[a]))ok=true;
      if(!ok)return;
    }
    count++;
    if(opts.onFill&&opts.onFill(grid.slice(),answers))stopped=true;
  };
  const rec=k=>{
    if(stopped||overflow)return;
    if(++nodes>limitNodes){overflow=true;return;}
    if(k===order.length){finish();return;}
    const i=order[k],A=acrossOf.get(i),D=downOf.get(i);
    const options=cells[i]===' '?alphabet:[cells[i]];
    for(const t of options){
      let pa=null,pd=null;
      if(A){pa=partial[A[0]]+t;if(!prefixes[A[0]].has(pa))continue;}
      if(D){pd=partial[D[0]]+t;if(!prefixes[D[0]].has(pd))continue;}
      const oldA=A?partial[A[0]]:null,oldD=D?partial[D[0]]:null;
      if(A)partial[A[0]]=pa;if(D)partial[D[0]]=pd;
      grid[i]=t;
      rec(k+1);
      if(A)partial[A[0]]=oldA;if(D)partial[D[0]]=oldD;
      grid[i]=cells[i];
      if(stopped||overflow)return;
    }
  };
  rec(0);
  return {count,stopped,nodes,overflow};
}

// Independent check of one fill against the request.
export function checkFill(solution,width,height,cells,words,opts={}){
  const failures=[];
  const custom=opts.custom||new Set(),required=opts.required||[];
  if(!Array.isArray(solution)||solution.length!==cells.length)return ['wrong-size'];
  for(let i=0;i<cells.length;i++){
    if(cells[i]==='.'){if(solution[i]!=='.')failures.push('block-changed:'+i);continue;}
    const want=cells[i]===' '?1:cells[i].length;
    if(typeof solution[i]!=='string'||!/^[A-Z]+$/.test(solution[i])||solution[i].length!==want)failures.push('token:'+i+':'+solution[i]);
    if(cells[i]!==' '&&solution[i]!==cells[i])failures.push('lock-changed:'+i+':'+cells[i]+'>'+solution[i]);
  }
  const slots=slotsFor(width,height,cells);
  const answers=slots.map(s=>s.cells.map(i=>solution[i]).join(''));
  const seen=new Set();
  answers.forEach((w,a)=>{
    if(seen.has(w))failures.push('duplicate:'+w);seen.add(w);
    const lockedAnswer=slots[a].cells.every(i=>cells[i]!==' ');
    if(!lockedAnswer&&!words.has(w)&&!custom.has(w))failures.push('ineligible:'+w);
  });
  for(const r of required)if(!seen.has(r))failures.push('required-missing:'+r);
  return failures;
}

export const show=(solution,width)=>{const rows=[];for(let i=0;i<solution.length;i+=width)rows.push(solution.slice(i,i+width).map(t=>t.length>1?'('+t+')':t===' '?'_':t).join(''));return rows.join('/');};
