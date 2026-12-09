// Required Words (CrossStudio 1.1): the one normalization of a required list, the limits that hold
// against locked copies, and the planner (requiredCheck, requiredStart, requiredStep,
// requiredSnapshot, requiredCancel). Small synthetic grids are compared with brute force
// (support/brute.mjs, which calls no engine code); every fill is checked here apart from the
// engine. A counted virtual clock makes each search repeat exactly.
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
import {brute,checkFill,slotsFor} from './support/brute.mjs';
const source=fs.readFileSync(new URL('../dist/crossword-engine.js',import.meta.url),'utf8');
const data=name=>fs.readFileSync(new URL('../../data/'+name,import.meta.url),'utf8');
const catalog=JSON.parse(fs.readFileSync(new URL('../../fixtures/layout-catalog.json',import.meta.url),'utf8')).templates;

function engine(words,load={},virtual=true) {
  const ctx=vm.createContext({});
  // Counted clock: every Date.now() call advances time, so time-sliced searches repeat exactly.
  if(virtual)vm.runInContext(`(()=>{const Real=Date;let calls=0;const now=()=>Math.floor(calls++/8);
    globalThis.Date=class extends Real{constructor(...a){a.length?super(...a):super(now());}static now(){return now();}};})();`,ctx);
  vm.runInContext(source,ctx);
  const call=args=>JSON.parse(ctx.CrosswordEngine.command(JSON.stringify(args)));
  const loaded=call({op:'loadDictionary',text:words,...load});
  assert.equal(loaded.ok,true,loaded.error);
  return call;
}
// Run a required-word search to its end. Records the longest single step on the engine's clock.
function plan(call,args,maxSteps=400000) {
  let s=call({op:'requiredStart',...args});
  assert.equal(s.ok,true,s.error);
  let steps=0,worst=0,last=s.elapsedMs;
  while(s.searching&&steps++<maxSteps){
    s=call({op:'requiredStep',revision:args.revision,budgetMs:20});
    worst=Math.max(worst,s.elapsedMs-last);last=s.elapsedMs;
  }
  assert.equal(s.searching,false,'the search ended');
  s.steps=steps;s.worstStepMs=worst;
  return s;
}
const list=set=>Array.from(set).map(w=>w+';60').join('\n');
const gridOf=rows=>rows.flatMap(r=>r.split('').map(c=>c==='#'?'.':c==='.'?' ':c));
const answersOf=(solution,slots)=>slots.map(s=>s.cells.map(i=>solution[i]).join(''));

// ---- Fixture A: a 3 x 6 grid with three six-letter rows (the fill2 tests' words).
const rowsToWords=rows=>{const cols=[];for(let c=0;c<6;c++)cols.push(rows.map(r=>r[c]).join(''));return rows.concat(cols);};
const fillA=['TEASET','ARTSET','QWERTY'],fillB=['MOPHEX','LUBING','ZACKED'],fillC=['TEASET','BOXTOP','NUMBER'];
const wordsA=new Set([...rowsToWords(fillA),...rowsToWords(fillB),...rowsToWords(fillC)]);
const blankA=new Array(18).fill(' ');

// ---- Fixture B: a 7 x 7 grid with answers of 3, 5 and 7 letters. The middle row (5 letters) and
// the middle column (3 letters) are their own images under a half-turn; the two 7-letter rows are
// each other's image, as are the 7-letter columns in pairs. The words are the answers of ten fills
// made once from the shipped wordlist, so the list is small enough for brute force.
const rowsB=['...#...','...#...','.......','#.....#','.......','...#...','...#...'];
const fillsB=['ASS#EWE/ATT#CAL/SEEALSO/#RAGAS#/HEREIAM/EON#RIA/ESS#SLO','ACS#ORS/AAA#YOU/STRASSE/#SORTS#/SENSEIS/TAG#RNA/SRS#SIP',
  'ABS#CHA/SET#OOP/SAMARRA/#DARNS#/PERSEID/TAY#RED/SRS#SST','ATS#TAB/SET#RIA/SEEDERS/#PANAM#/PERATIO/REN#ELF/ESS#DEA',
  'APS#PTS/TAT#AWE/STARTON/#SPATS#/SILTIER/REE#NAB/OSS#GMS','AAS#SOO/RNA#PUR/STRIATE/#BOOTS#/TENSION/MAG#ALE/SRS#LEE',
  'ASS#BOO/MTA#AKA/SALINAS/#MANDY#/IMADEIT/REM#ANI/ERS#UGG','ACS#ABA/AAA#NES/STRANDS/#AGREE#/ONESALL/EIN#LIA/RAT#SAN',
  'ABS#AMO/AAA#TAB/SCREENS/#ADDED#/ALISTER/RAN#ELO/EOE#RAT','ASS#BAH/TET#ESO/STAREAT/#START#/BOONIES/OUR#TAS/STS#AMA'];
const cellsB=gridOf(rowsB),slotsB=slotsFor(7,7,cellsB);
const wordsB=new Set(fillsB.flatMap(f=>answersOf(f.split('/').join('').split('').map(c=>c==='#'?'.':c),slotsB)));
// Every fill of fixture B, by brute force, once.
let everyB=null;
function allB() {
  if(everyB)return everyB;
  everyB=[];
  const r=brute(7,7,cellsB,wordsB,{onFill:(solution,answers)=>{everyB.push({solution,answers});return false;},limitNodes:5e7});
  assert.equal(r.overflow,false,'brute force enumerated fixture B');
  return everyB;
}

// ---- Independent readings of a placement, written apart from the engine.
const imageCell=(i,w,h)=>(h-1-Math.floor(i/w))*w+(w-1-i%w);          // half-turn
const sameCells=(a,b)=>a.length===b.length&&a.slice().sort((x,y)=>x-y).join(',')===b.slice().sort((x,y)=>x-y).join(',');
const slotKey=s=>s.cells[0]*2+s.direction;
// Where each word stands in a fill (the slot whose answer is the word), or null.
function placed(answers,slots,words) {
  const out=words.map(w=>{const a=answers.indexOf(w);return a<0?null:slots[a];});
  return out.includes(null)?null:out;
}
// The planner's hard rules, checked on the slots the words stand in.
function obeys(at,rule,width,height) {
  if(rule.direction!==undefined&&at.some(s=>s.direction!==rule.direction))return false;
  if(rule.avoid){const seen=new Set();for(const s of at)for(const i of s.cells){if(seen.has(i))return false;seen.add(i);}}
  if(rule.order)for(let k=1;k<at.length;k++)if(slotKey(at[k-1])>=slotKey(at[k]))return false;
  if(rule.exact)for(const s of at){
    const image=s.cells.map(i=>imageCell(i,width,height));
    if(!sameCells(image,s.cells)&&!at.some(o=>o!==s&&sameCells(image,o.cells)))return false;
  }
  if(rule.where&&!rule.where(at))return false;
  return true;
}
function pairedCount(at,width,height) {
  let n=0;
  for(const s of at){const image=s.cells.map(i=>imageCell(i,width,height));if(sameCells(image,s.cells)||at.some(o=>o!==s&&sameCells(image,o.cells)))n++;}
  return n;
}
// The documented spread metric, computed here from the placement alone.
function spreadOf(at,width,height,cells) {
  const D=Math.hypot(width-1,height-1),clamp=v=>Math.max(0,Math.min(1,v)),round=v=>Math.round(v*1000)/1000;
  const req=at.flatMap(s=>s.cells);let total=0,open=0;
  for(let i=0;i<cells.length;i++){
    if(cells[i]==='.')continue;open++;
    let best=Infinity;for(const j of req)best=Math.min(best,Math.hypot(i%width-j%width,Math.floor(i/width)-Math.floor(j/width)));
    total+=best;
  }
  const coverage=clamp(1-total/open/(D/4));
  const mid=s=>[s.cells.reduce((a,i)=>a+i%width,0)/s.cells.length,s.cells.reduce((a,i)=>a+Math.floor(i/width),0)/s.cells.length];
  let least=Infinity;
  for(let a=0;a<at.length;a++)for(let b=a+1;b<at.length;b++){const p=mid(at[a]),q=mid(at[b]);least=Math.min(least,Math.hypot(p[0]-q[0],p[1]-q[1]));}
  const dispersion=at.length>1?clamp(least/(D/3)):1;
  const mx=(width-1)/2,my=(height-1)/2,quads=new Set();
  for(const i of req){const x=i%width,y=Math.floor(i/width);for(const l of x<mx?['L']:x>mx?['R']:['L','R'])for(const t of y<my?['T']:y>my?['B']:['T','B'])quads.add(l+t);}
  const cx=req.reduce((a,i)=>a+i%width,0)/req.length,cy=req.reduce((a,i)=>a+Math.floor(i/width),0)/req.length;
  const balance=clamp(1-Math.hypot(cx-mx,cy-my)/(D/4));
  return {score:round(0.40*coverage+0.25*dispersion+0.20*quads.size/4+0.15*balance),coverage:round(coverage),dispersion:round(dispersion),quadrants:quads.size,balance:round(balance)};
}
// Every result of a search, checked from the request alone: a valid fill (brute.mjs checkFill), the
// locks kept, every required word a whole answer where the result says it is, the pairing and
// spread it reports recomputed here.
function checkResults(s,req) {
  const {width,height,cells,words,vocabulary}=req,custom=new Set(req.custom||[]),slots=slotsFor(width,height,cells);
  const seen=new Set();
  for(const r of s.results){
    assert.equal(r.verified,true);
    assert.deepEqual(checkFill(r.solution,width,height,cells,vocabulary,{custom,required:words}),[],'a valid fill holding every required word');
    assert.equal(r.validation.valid,true);
    const answers=answersOf(r.solution,slots),at=placed(answers,slots,words);
    assert.ok(at,'every required word is an answer');
    r.placements.forEach((p,k)=>{
      assert.equal(p.word,words[k]);
      assert.deepEqual([p.number,p.direction,p.cells],[at[k].number,at[k].direction,at[k].cells],'the placement reported is where the word stands');
      const image=at[k].cells.map(i=>imageCell(i,width,height)),self=sameCells(image,at[k].cells);
      assert.equal(p.selfSymmetric,self);
      assert.equal(p.paired,self||at.some(o=>o!==at[k]&&sameCells(image,o.cells)));
    });
    assert.equal(r.pairing.pairedWords,pairedCount(at,width,height));
    const spread=spreadOf(at,width,height,cells);
    for(const key of Object.keys(spread))assert.equal(r.spread[key],spread[key],'spread '+key);
    const key=r.solution.join('|');
    assert.equal(seen.has(key),false,'results are different fills');seen.add(key);
    assert.equal(r.qualifies,true);assert.equal(r.provisional,false);assert.deepEqual(r.unmet,[]);
  }
}
// Brute force against the planner on fixture B: the fills that hold every word under the rule.
function expectB(words,rule={}) {
  return allB().filter(f=>{const at=placed(f.answers,slotsB,words);return !!at&&obeys(at,rule,7,7);});
}
function compareB(s,words,rule={},extra={}) {
  const expected=expectB(words,rule),keys=new Set(expected.map(f=>f.solution.join('|')));
  if(expected.length){
    assert.equal(s.state,'complete',JSON.stringify(s.diagnostics));
    checkResults(s,{width:7,height:7,cells:cellsB,words,vocabulary:wordsB,...extra});
    for(const r of s.results)assert.ok(keys.has(r.solution.join('|')),'brute force knows this fill');
    assert.ok(s.results.length>=Math.min(1,expected.length));
  }else{
    assert.equal(s.state,'impossible','brute force finds no fill, so the planner must prove it: '+JSON.stringify(s.diagnostics));
    assert.equal(s.results.length,0);
    assert.ok(s.diagnostics.length>0&&s.proof);
  }
  return expected;
}

test('one normalization (C2): every entry gives a record and nothing is mangled or dropped', () => {
  const call=engine(list(wordsA));
  const r=call({op:'requiredCheck',width:6,height:3,cells:blankA,words:[null,true,12,{},['TEASET'],'CAF\u00C9S','tea-set',"it's a [STAR] war",'AB','TEASET','Tea Set',
    {word:'BOXTOP',direction:'ACROSS'},{word:'NUMBER',direction:'sideways'},'R2D2','ABCDEFGH','','[AB','A[]B','x]y',{word:'QWERTY',direction:1},{answer:'ARTSET',direction:'Either'}]});
  assert.equal(r.ok,true);assert.equal(r.state,'invalid_input');assert.equal(r.valid,false);
  assert.equal(r.entries.length,21,'one record per entry');
  const brief=r.entries.map(e=>[e.text,e.word,e.tokens&&e.tokens.join('|'),e.length,e.direction,e.valid,e.problems.map(p=>p.code).join(',')]);
  assert.deepEqual(brief,[
    [null,null,null,0,null,false,'not_text'],[null,null,null,0,null,false,'not_text'],[null,null,null,0,null,false,'not_text'],
    [null,null,null,0,null,false,'not_text'],[null,null,null,0,null,false,'not_text'],
    ['CAF\u00C9S','CAFES','C|A|F|E|S',5,null,true,''],
    ['tea-set','TEASET','T|E|A|S|E|T',6,null,true,''],
    ["it's a [STAR] war",'ITSASTARWAR','I|T|S|A|STAR|W|A|R',8,null,false,'too_long'],
    ['AB','AB','A|B',2,null,false,'too_short'],
    ['TEASET','TEASET','T|E|A|S|E|T',6,null,false,'duplicate'],
    ['Tea Set','TEASET','T|E|A|S|E|T',6,null,false,'duplicate'],
    ['BOXTOP','BOXTOP','B|O|X|T|O|P',6,0,true,''],
    ['NUMBER','NUMBER','N|U|M|B|E|R',6,null,false,'bad_direction'],
    ['R2D2',null,null,0,null,false,'bad_characters'],
    ['ABCDEFGH','ABCDEFGH','A|B|C|D|E|F|G|H',8,null,false,'too_long'],
    ['',null,null,0,null,false,'empty'],['[AB',null,null,0,null,false,'bad_rebus'],['A[]B',null,null,0,null,false,'bad_rebus'],['x]y',null,null,0,null,false,'bad_rebus'],
    ['QWERTY','QWERTY','Q|W|E|R|T|Y',6,1,true,''],['ARTSET','ARTSET','A|R|T|S|E|T',6,null,true,'']]);
  assert.deepEqual(r.entries.slice(0,5).map(e=>e.problems[0].given),['null','boolean','number','object without a word','list']);
  assert.deepEqual(r.entries[9].problems[0].duplicateOf,6);
  assert.deepEqual(r.entries[13].problems[0].characters,['2']);
  assert.match(r.entries[13].problems[0].message,/Entry 14 \("R2D2"\)/);
  // Whether each word is in the selected vocabulary.
  assert.deepEqual(r.entries.filter(e=>e.valid).map(e=>[e.word,e.inVocabulary,e.custom]),[['CAFES',false,true],['TEASET',true,false],['BOXTOP',true,false],['QWERTY',true,false],['ARTSET',true,false]]);
  assert.equal(/NULL|TRUE|OBJECTOBJECT|UNDEFINED/.test(JSON.stringify(r.entries.map(e=>e.word))),false);
  // One diagnostic per problem, each naming its entry.
  assert.deepEqual(r.diagnostics.map(d=>[d.type,d.index,d.code]),r.entries.flatMap(e=>e.problems.map(p=>['required_invalid',e.index,p.code])));
  // A bare string or object where a list is expected is a list of one; nothing is an empty list.
  const one=call({op:'requiredCheck',width:6,height:3,cells:blankA,words:'box top'});
  assert.deepEqual([one.state,one.entries.length,one.entries[0].word,one.entries[0].homes],['ready',1,'BOXTOP',3]);
  const obj=call({op:'requiredCheck',width:6,height:3,cells:blankA,required:{word:'boxtop',direction:'Down'}});
  assert.deepEqual([obj.state,obj.entries[0].direction,obj.diagnostics[0].type,obj.diagnostics[0].because],['impossible',1,'required_no_slot','direction']);
  const none=call({op:'requiredCheck',width:6,height:3,cells:blankA});
  assert.deepEqual([none.state,none.diagnostics[0].type],['invalid_input','required_empty']);
  // Accents fold to the base letter, ligatures expand, and typographic punctuation goes.
  const folded=call({op:'requiredCheck',width:21,height:3,cells:new Array(63).fill(' '),words:['\u00C0 la carte','\u0152uvre','Stra\u00DFe','D\u00E9j\u00E0 vu','na\u00EFve\u2014t\u00E9','\u00C6on\u2019s','Z\u00FCrich\u2026','Sm\u00F8rg\u00E5sbord','Pi\u00F1ata','e\u0301clair']});
  assert.deepEqual(folded.entries.map(e=>e.word),['ALACARTE','OEUVRE','STRASSE','DEJAVU','NAIVETE','AEONS','ZURICH','SMORGASBORD','PINATA','ECLAIR']);
  assert.ok(folded.entries.every(e=>e.valid));
  assert.equal(folded.maxWords,40);assert.equal(typeof folded.maxWordsReason,'string');
});

test('start reads required words the same way (C2): malformed entries are errors, directions are words or numbers', () => {
  const call=engine(list(wordsA));
  const base={op:'start',solver:2,width:6,height:3,cells:blankA};
  for(const [bad,expect] of [[[null],/Entry 1 is not text/],[[true],/Entry 1 is not text/],[[{}],/Entry 1 is not text/],[['TEASET',7],/Entry 2 is not text/],
    [['R2D2'],/characters an answer cannot hold: 2/],[['TEASET','tea set'],/TEASET is listed more than once/],[[{word:'TEASET',direction:'sideways'}],/direction that is not Across, Down or Either/],
    [[''],/has no letters/],[[{word:'TEASET',slots:'0'}],/answer list that cannot be read/]]){
    const r=call({...base,revision:1,required:bad});
    assert.equal(r.ok,false,JSON.stringify(bad));assert.equal(r.state,'error');assert.match(r.error,expect);
  }
  // The refused request left nothing behind.
  assert.equal(call({op:'snapshot'}).state,'idle');
  // direction as "across" used to give required_no_slot.
  for(const direction of ['across','Across','ACROSS',0,'0',undefined,null,'either']){
    const r=call({...base,revision:2,required:[{word:'BOXTOP',direction}]});
    assert.equal(r.ok,true,r.error);assert.deepEqual([r.state,r.diagnostics],['searching',[]],String(direction));
    let s=r;while(s.searching)s=call({op:'step',revision:2,budgetMs:20});
    assert.deepEqual(s.solution.join(''),fillC.join(''));
  }
  for(const direction of ['down','DOWN',1,'1']){
    const r=call({...base,revision:3,required:[{word:'BOXTOP',direction}]});
    assert.deepEqual([r.state,r.searching,r.diagnostics.map(d=>[d.type,d.word,d.because])],['impossible',false,[['required_no_slot','BOXTOP','direction']]]);
    assert.match(r.diagnostics[0].message,/BOXTOP has no Down answer of 6 letters/);
  }
  // A bare string is a list of one; an accented word is folded, not cut.
  let s=call({...base,revision:4,required:'box-top'});
  while(s.searching)s=call({op:'step',revision:4,budgetMs:20});
  assert.equal(s.solution.join(''),fillC.join(''));
  const long=call({...base,revision:5,required:['T\u00E9aset','ABCDEFG','AB']});
  assert.deepEqual(long.diagnostics.map(d=>[d.type,d.word,d.because]),[['required_no_slot','ABCDEFG','length'],['required_no_slot','AB','length']]);
  // A request without "solver":2 does not read the list at all, as before.
  const legacy=call({op:'start',width:6,height:3,cells:blankA,revision:6,required:[null,7]});
  assert.equal(legacy.ok,true);
});

test('limits hold against locked copies (C3): a word counts only in an answer its limits allow', () => {
  const call=engine(list(wordsA));
  const slots=slotsFor(6,3,blankA),row=y=>slots.find(s=>s.direction===0&&s.cells[0]===y*6).index;
  const base={op:'start',solver:2,width:6,height:3};
  // TEASET fully locked in row 0 while its limits allow only row 1.
  const lockedRow=blankA.slice();'TEASET'.split('').forEach((ch,x)=>{lockedRow[x]=ch;});
  let r=call({...base,revision:1,cells:lockedRow,required:[{word:'TEASET',slots:[row(1)]}]});
  assert.deepEqual([r.state,r.searching,r.solution],['impossible',false,null]);
  assert.deepEqual(r.diagnostics.map(d=>[d.type,d.word,d.number,d.direction,d.forced]),[['required_locked_elsewhere','TEASET',1,0,undefined]]);
  assert.match(r.diagnostics[0].message,/TEASET is locked at 1 Across, where its limits do not allow it/);
  // The same word asked for Down only: there is no Down answer of six letters, and the copy does not count.
  r=call({...base,revision:2,cells:lockedRow,required:[{word:'TEASET',direction:'down'}]});
  assert.deepEqual([r.state,r.diagnostics[0].type],['impossible','required_locked_elsewhere']);
  // Locked inside its limits, the copy is the word's place.
  r=call({...base,revision:3,cells:lockedRow,required:[{word:'TEASET',slots:[row(0),row(1)]}]});
  while(r.searching)r=call({op:'step',revision:3,budgetMs:20});
  assert.equal(r.state,'complete');assert.equal(r.solution.slice(0,6).join(''),'TEASET');assert.equal(r.validation.valid,true);
  // Five locked letters leave row 0 no word but TEASET, which is limited to row 1: no valid fill.
  const partly=blankA.slice();'TEASE'.split('').forEach((ch,x)=>{partly[x]=ch;});
  r=call({...base,revision:4,cells:partly,required:[{word:'TEASET',slots:[row(1)]}]});
  assert.deepEqual([r.state,r.diagnostics.map(d=>[d.type,d.word,d.forced])],['impossible',[['required_locked_elsewhere','TEASET',true]]]);
  assert.equal(brute(6,3,partly,wordsA,{required:['TEASET'],requiredSlots:new Map([['TEASET',new Set([row(1)])]])}).count,0,'brute force agrees');
  // With nothing locked the word is not forced anywhere: the limit is searched and proved to have no fill.
  const one=blankA.slice();
  r=call({...base,revision:5,cells:one,required:[{word:'TEASET',slots:[row(1)]}]});
  assert.equal(r.state,'searching');
  while(r.searching)r=call({op:'step',revision:5,budgetMs:20});
  assert.equal(r.state,'impossible');
  assert.equal(brute(6,3,one,wordsA,{required:['TEASET'],requiredSlots:new Map([['TEASET',new Set([row(1)])]])}).count,0,'brute force agrees');
  // The independent check refuses a fill that holds the word only outside its limits.
  const checked=call({op:'validate',solution:fillA.join('').split('')});
  assert.equal(checked.valid,false);assert.ok(checked.failures.includes('required-misplaced:TEASET'),JSON.stringify(checked.failures));
  // Without limits the same fill is valid.
  r=call({...base,revision:6,cells:one,required:['TEASET']});
  while(r.searching)r=call({op:'step',revision:6,budgetMs:20});
  assert.equal(r.state,'complete');
  assert.equal(call({op:'validate',solution:fillA.join('').split('')}).valid,true);
  // The planner says the same about a locked copy: it is the word's place, or the request is refused.
  let s=plan(call,{revision:7,width:6,height:3,cells:lockedRow,words:['TEASET']});
  assert.equal(s.state,'complete');
  assert.ok(s.results.length>=2,'both fills that keep the locked row');
  for(const x of s.results)assert.deepEqual([x.placements[0].number,x.placements[0].direction,x.solution.slice(0,6).join('')],[1,0,'TEASET']);
  s=plan(call,{revision:8,width:6,height:3,cells:lockedRow,words:[{word:'TEASET',pin:{row:1}}]});
  assert.deepEqual([s.state,s.results.length,s.diagnostics[0].type,s.diagnostics[0].relax.constraint,s.tried.attempts],['impossible',0,'required_locked_elsewhere','pins',0]);
  assert.deepEqual(s.relaxations.map(x=>[x.constraint,x.determined]),[['pins',true]]);
});

test('planner on the 3 x 6 grid: every fill found is checked, alternatives differ, impossibility is a proof', () => {
  const call=engine(list(wordsA));
  const every=[];brute(6,3,blankA,wordsA,{onFill:(solution,answers)=>{every.push({solution,answers});return false;}});
  const holding=words=>every.filter(f=>words.every(w=>f.answers.includes(w)));
  // BOXTOP stands in one fill only.
  let s=plan(call,{revision:1,width:6,height:3,cells:blankA,words:['BOXTOP']});
  assert.equal(s.state,'complete');assert.equal(s.mode,'required');assert.equal(s.scope,'current');
  checkResults(s,{width:6,height:3,cells:blankA,words:['BOXTOP'],vocabulary:wordsA});
  assert.equal(s.results.length,holding(['BOXTOP']).length);
  assert.deepEqual(s.results[0].placements.map(p=>[p.index,p.word,p.text,p.number,p.direction,p.cellTokens.join(''),p.selfSymmetric,p.paired,p.pairedWith]),[[0,'BOXTOP','BOXTOP',7,0,'BOXTOP',true,true,null]]);
  assert.equal(s.reason,'all_tried');
  // TEASET stands in the same place in two different fills: both are returned as alternatives.
  s=plan(call,{revision:2,width:6,height:3,cells:blankA,words:['tea set'],maxResults:4});
  assert.equal(s.state,'complete');
  checkResults(s,{width:6,height:3,cells:blankA,words:['TEASET'],vocabulary:wordsA});
  assert.equal(s.results.length,holding(['TEASET']).length);assert.ok(s.results.length>=2);
  assert.equal(s.results[0].placements[0].text,'tea set');
  // Two words that share no fill: proved impossible, with nothing returned.
  s=plan(call,{revision:3,width:6,height:3,cells:blankA,words:['BOXTOP','ZACKED']});
  assert.equal(holding(['BOXTOP','ZACKED']).length,0);
  assert.deepEqual([s.state,s.results.length,s.reason],['impossible',0,'proof']);
  assert.ok(s.proof&&s.diagnostics.length);
  // Four six-letter words for three six-letter answers.
  s=plan(call,{revision:4,width:6,height:3,cells:blankA,words:['BOXTOP','ZACKED','TEASET','NUMBER']});
  assert.deepEqual([s.state,s.diagnostics[0].type,s.diagnostics[0].length,s.diagnostics[0].count,s.diagnostics[0].answers,s.tried.attempts],['impossible','required_too_many_for_length',6,4,3,0]);
  // Three that share a fill, in any order of typing.
  s=plan(call,{revision:5,width:6,height:3,cells:blankA,words:['NUMBER','TEASET','BOXTOP']});
  assert.equal(s.state,'complete');assert.equal(s.results.length,1);
  checkResults(s,{width:6,height:3,cells:blankA,words:['NUMBER','TEASET','BOXTOP'],vocabulary:wordsA});
  assert.deepEqual(s.results[0].pairing.pairs,[[0,1]]);assert.deepEqual(s.results[0].pairing.selfSymmetric,[2]);
});
