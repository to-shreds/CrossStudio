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
  // The one way to place both was refuted by the quick solver pass, which costs no fill attempt.
  assert.deepEqual([s.proof.type,s.diagnostics[0].arrangements,s.tried.arrangements,s.tried.refuted,s.tried.attempts,s.layouts[0].arrangementsComplete],['every_arrangement_impossible',1,1,1,0,true]);
  assert.deepEqual(s.attemptLog.map(a=>[a.kind,a.outcome]),[['pinned','refuted']]);
  // Four six-letter words for three six-letter answers.
  s=plan(call,{revision:4,width:6,height:3,cells:blankA,words:['BOXTOP','ZACKED','TEASET','NUMBER']});
  assert.deepEqual([s.state,s.diagnostics[0].type,s.diagnostics[0].length,s.diagnostics[0].count,s.diagnostics[0].answers,s.tried.attempts],['impossible','required_too_many_for_length',6,4,3,0]);
  // Three that share a fill, in any order of typing.
  s=plan(call,{revision:5,width:6,height:3,cells:blankA,words:['NUMBER','TEASET','BOXTOP']});
  assert.equal(s.state,'complete');assert.equal(s.results.length,1);
  checkResults(s,{width:6,height:3,cells:blankA,words:['NUMBER','TEASET','BOXTOP'],vocabulary:wordsA});
  assert.deepEqual(s.results[0].pairing.pairs,[[0,1]]);assert.deepEqual(s.results[0].pairing.selfSymmetric,[2]);
});

// ---- Fixture B: mixed lengths, pairing, spread, directions, pins, intersections, order.
const baseB={width:7,height:7,cells:cellsB};
const slotB=(direction,first)=>slotsB.find(s=>s.direction===direction&&s.cells[0]===first);

test('symmetric placement on the 7 x 7 grid: exact pairs every word, prefer pairs what it can, unpairable lengths are proved before any search', () => {
  const call=engine(list(wordsB));
  // Two 7-letter rows are each other's image; the 5-letter middle row is its own image.
  let words=['SEEALSO','HEREIAM','RAGAS'];
  let s=plan(call,{revision:1,...baseB,words,symmetric:'exact',maxResults:4});
  let expected=compareB(s,words,{exact:true});
  assert.ok(expected.length>0);
  for(const r of s.results){
    assert.deepEqual(r.pairing.unpaired,[]);assert.equal(r.pairing.pairedWords,3);assert.equal(r.pairing.symmetry,'rotate180');assert.equal(r.pairing.gridSymmetric,true);
    assert.deepEqual(r.pairing.selfSymmetric,[2]);assert.deepEqual(r.pairing.pairs,[[0,1]]);
    assert.deepEqual([r.placements[0].pairedWith,r.placements[1].pairedWith,r.placements[2].pairedWith,r.placements[2].selfSymmetric],[1,0,null,true]);
  }
  assert.deepEqual(s.layouts[0].symmetry.all.includes('rotate180'),true);
  // One 7-letter word has no partner and no 7-letter answer is its own image: proved with no search.
  words=['SEEALSO','RAGAS'];
  s=plan(call,{revision:2,...baseB,words,symmetric:'exact'});
  assert.equal(expectB(words,{exact:true}).length,0,'brute force agrees');
  assert.deepEqual([s.state,s.reason,s.results.length,s.tried.attempts,s.tried.refuted],['impossible','proof',0,0,0]);
  assert.deepEqual(s.diagnostics.map(d=>[d.type,d.symmetry,d.lengths,d.relax]),[['symmetry_unpairable','rotate180',[{length:7,count:1,words:['SEEALSO']}],{constraint:'symmetric',to:'prefer'}]]);
  assert.match(s.diagnostics[0].message,/No partner for: 7 squares \(SEEALSO\)/);
  assert.deepEqual(s.relaxations.map(x=>[x.constraint,x.to,x.determined,x.baseline,x.arrangements>0]),[['symmetric','prefer',true,0,true]]);
  assert.equal(s.proof.type,'symmetry_unpairable');
  // The check alone says the same, without starting a search.
  const checked=call({op:'requiredCheck',...baseB,words,symmetric:'exact'});
  assert.deepEqual([checked.state,checked.diagnostics[0].type],['impossible','symmetry_unpairable']);
  assert.equal(call({op:'requiredCheck',...baseB,words,symmetric:'prefer'}).state,'ready');
  // Prefer tolerates the unpaired word and still pairs what it can: the first result has the most
  // paired words of any fill brute force knows.
  s=plan(call,{revision:3,...baseB,words,symmetric:'prefer'});
  expected=compareB(s,words);
  assert.ok(expected.length>0);
  let most=Math.max(...expected.map(f=>pairedCount(placed(f.answers,slotsB,words),7,7)));
  assert.equal(s.results[0].pairing.pairedWords,most);
  assert.deepEqual(s.results[0].pairing.unpaired,[0]);
  words=['SEEALSO','HEREIAM','ASS','SLO'];
  s=plan(call,{revision:4,...baseB,words,symmetric:'prefer',maxResults:5});
  expected=compareB(s,words);
  most=Math.max(...expected.map(f=>pairedCount(placed(f.answers,slotsB,words),7,7)));
  assert.equal(most,4);assert.equal(s.results[0].pairing.pairedWords,4);
  for(let k=1;k<s.results.length;k++)assert.ok(s.results[k-1].score>=s.results[k].score,'ranked by score');
  // An odd count is fine when the odd word can take a self-image answer: three 3-letter words.
  words=['ASS','SLO','AGE'];
  s=plan(call,{revision:5,...baseB,words,symmetric:'exact'});
  expected=compareB(s,words,{exact:true});
  assert.ok(expected.length>0);
  assert.deepEqual(s.results[0].pairing.selfSymmetric,[2]);
  // Another symmetry of the grid can be asked for. Under a left-right mirror each 7-letter row is
  // its own image, so the lone 7-letter word that a half-turn could not pair (above) is exact here.
  words=['SEEALSO','RAGAS'];
  // (The block at row 1, column 3 has no block at row 3, column 1, so the grid has no diagonal symmetry.)
  assert.deepEqual(s.layouts[0].symmetry.all,['rotate180','mirrorLeftRight','mirrorTopBottom']);
  s=plan(call,{revision:6,...baseB,words,symmetric:'exact',symmetryKind:'mirrorLeftRight'});
  const mirror=i=>Math.floor(i/7)*7+(6-i%7);
  const pairedLR=at=>at.every(x=>{const image=x.cells.map(mirror);return sameCells(image,x.cells)||at.some(o=>o!==x&&sameCells(image,o.cells));});
  const exactLR=allB().filter(f=>{const at=placed(f.answers,slotsB,words);return !!at&&pairedLR(at);}).map(f=>f.solution.join('|'));
  assert.ok(exactLR.length>0,'brute force knows fills that are exact under the mirror');
  assert.equal(s.state,'complete',JSON.stringify(s.diagnostics));
  for(const r of s.results){
    assert.ok(exactLR.includes(r.solution.join('|')),'brute force knows this fill');
    assert.deepEqual(checkFill(r.solution,7,7,cellsB,wordsB,{required:words}),[]);
    assert.deepEqual([r.pairing.symmetry,r.pairing.gridSymmetric,r.pairing.unpaired,r.pairing.selfSymmetric],['mirrorLeftRight',true,[],[0,1]]);
  }
  assert.match(call({op:'requiredStart',revision:7,...baseB,words,symmetryKind:'spiral'}).error,/for symmetryKind/);
  // A grid with no symmetry of its own (6 x 5 with one corner block) is still judged by half-turn,
  // and says that the grid itself is not symmetric. One more block in the middle row of the 7 x 7
  // grid leaves only the top-bottom mirror, and that is then the symmetry used.
  const corner=new Array(30).fill(' ');corner[29]='.';
  const odd=call({op:'requiredCheck',width:6,height:5,cells:corner,words:['RAGAS']});
  assert.deepEqual([odd.state,odd.layouts[0].symmetry],['ready',{kind:'rotate180',grid:false,all:[]}]);
  const lop=cellsB.slice();lop[3*7+1]='.';
  assert.deepEqual(call({op:'requiredCheck',width:7,height:7,cells:lop,words:['ASS']}).layouts[0].symmetry,{kind:'mirrorTopBottom',grid:true,all:['mirrorTopBottom']});
});

test('spread, directions, pins, intersections, order and the revealer on the 7 x 7 grid, against brute force', () => {
  const call=engine(list(wordsB));
  const row=y=>slotB(0,y*7+(y===3?1:0)),col=x=>slotB(1,x);
  // Spread out ranks the checked fills; it refuses nothing. These two words share three placements.
  let words=['ASS','TAS'];
  let s=plan(call,{revision:1,...baseB,words,spread:'prefer',maxResults:6});
  let expected=compareB(s,words);
  assert.ok(s.results.length>=2,'several placements');
  for(let k=1;k<s.results.length;k++)assert.ok(s.results[k-1].score>=s.results[k].score);
  const scores=expected.map(f=>spreadOf(placed(f.answers,slotsB,words),7,7,cellsB).score);
  assert.equal(s.results[0].spread.score,Math.max(...scores),'the widest placement brute force knows comes first');
  assert.ok(Math.min(...scores)<Math.max(...scores),'the fixture has closer placements to rank below it');
  // A direction for the whole list.
  words=['SEEALSO','HEREIAM','RAGAS'];
  s=plan(call,{revision:2,...baseB,words,direction:'across'});
  compareB(s,words,{direction:0});
  for(const r of s.results)assert.ok(r.placements.every(p=>p.direction===0));
  s=plan(call,{revision:3,...baseB,words:['SEEALSO'],direction:'down'});
  expected=compareB(s,['SEEALSO'],{direction:1});
  if(!expected.length)assert.ok(s.relaxations.some(x=>x.constraint==='direction'&&x.to==='either'),'the screen can suggest either direction: '+JSON.stringify(s.relaxations));
  // A direction for one word.
  words=['STEREOS','SEEALSO'];
  s=plan(call,{revision:4,...baseB,words:[{word:'STEREOS',direction:'down'},{word:'SEEALSO',direction:'Across'}]});
  expected=compareB(s,words,{where:at=>at[0].direction===1&&at[1].direction===0});
  assert.ok(expected.length>0);
  for(const r of s.results)assert.deepEqual(r.placements.map(p=>p.direction),[1,0]);
  // Pins: a row, an answer by number and direction, a region, a column.
  s=plan(call,{revision:5,...baseB,words:[{word:'SEEALSO',pin:{row:4}}]});
  compareB(s,['SEEALSO'],{where:at=>at[0]===row(4)});
  s=plan(call,{revision:6,...baseB,words:[{word:'SEEALSO',pin:{number:row(2).number,direction:'across'}}]});
  expected=compareB(s,['SEEALSO'],{where:at=>at[0]===row(2)});
  assert.ok(expected.length>0);assert.deepEqual(s.results[0].placements[0].cells,row(2).cells);
  s=plan(call,{revision:7,...baseB,words:[{word:'SEEALSO',pin:{region:{top:0,left:0,bottom:2,right:6}}},{word:'MAO',pin:{column:[5,6]}}]});
  expected=compareB(s,['SEEALSO','MAO'],{where:at=>at[0]===row(2)&&at[1].cells.every(i=>i%7>=5)});
  assert.ok(expected.length>0);
  s=plan(call,{revision:8,...baseB,words:[{word:'RAGAS',pin:{row:[0,1,2]}}]});
  assert.deepEqual([s.state,s.diagnostics[0].type,s.diagnostics[0].because,s.diagnostics[0].relax.constraint],['impossible','required_no_slot','pin','pins']);
  assert.deepEqual(s.relaxations.map(x=>[x.constraint,x.determined]),[['pins',true]]);
  // Required words that may not cross each other.
  words=['SEEALSO','STEREOS'];
  s=plan(call,{revision:9,...baseB,words,avoidIntersections:true});
  expected=compareB(s,words,{avoid:true});
  for(const r of s.results)assert.equal(r.intersections,0);
  s=plan(call,{revision:10,...baseB,words});
  assert.ok(compareB(s,words).length>0);
  assert.ok(s.results.every(r=>r.intersections===1)||expected.length>0,'without the rule the two words cross');
  words=['SEEALSO','HEREIAM','ASS'];
  s=plan(call,{revision:11,...baseB,words,avoidIntersections:true});
  assert.ok(compareB(s,words,{avoid:true}).length>0);
  for(const r of s.results)assert.equal(r.intersections,0);
  // The order typed is the order in the grid (by first square, reading order).
  words=['HEREIAM','SEEALSO'];
  s=plan(call,{revision:12,...baseB,words,preserveOrder:true});
  expected=compareB(s,words,{order:true});
  if(!expected.length)assert.ok(s.relaxations.some(x=>x.constraint==='preserveOrder'),JSON.stringify(s.relaxations));
  words=['ASS','SEEALSO','RAGAS','HEREIAM','SLO'];
  s=plan(call,{revision:13,...baseB,words,preserveOrder:true});
  assert.ok(compareB(s,words,{order:true}).length>0);
  for(const r of s.results)for(let k=1;k<r.placements.length;k++)assert.ok(r.placements[k-1].cells[0]<=r.placements[k].cells[0]);
  // The revealer in the middle, or after every other required word.
  words=['SEEALSO','RAGAS'];
  s=plan(call,{revision:14,...baseB,words:['SEEALSO',{word:'RAGAS',revealer:true}],revealerPosition:'center'});
  assert.ok(compareB(s,words,{where:at=>at[1]===row(3)}).length>0);
  assert.equal(s.results[0].placements[1].revealer,true);
  words=['SEEALSO','SLO'];
  s=plan(call,{revision:15,...baseB,words:['SEEALSO',{word:'SLO',revealer:true}],revealerPosition:'last'});
  assert.ok(compareB(s,words,{where:at=>slotKey(at[1])>slotKey(at[0])}).length>0);
  s=plan(call,{revision:16,...baseB,words:[{word:'ASS',revealer:true},'SEEALSO'],revealerPosition:'bottomRight'});
  compareB(s,['ASS','SEEALSO'],{where:at=>Math.min(...at[0].cells.map(i=>Math.floor(i/7)))>=4&&Math.max(...at[0].cells.map(i=>i%7))>=4});
  // Two revealers, an unknown control value and a missing revision are refused.
  assert.deepEqual(call({op:'requiredCheck',...baseB,words:[{word:'ASS',revealer:true},{word:'SLO',revealer:true}]}).diagnostics.map(d=>d.type),['required_revealers']);
  assert.match(call({op:'requiredStart',revision:17,...baseB,words:['ASS'],symmetric:'mirror'}).error,/Choose off, prefer, exact for symmetric/);
  assert.match(call({op:'requiredStart',...baseB,words:['ASS']}).error,/revision/);
});

test('custom answers, rebus squares, existing locks and unlocked letters on small grids', () => {
  // A required word outside the vocabulary is allowed as that one answer.
  const without=new Set(wordsB);without.delete('RAGAS');
  let call=engine(list(without));
  const checked=call({op:'requiredCheck',...baseB,words:['RAGAS','SEEALSO']});
  assert.deepEqual(checked.entries.map(e=>[e.word,e.inVocabulary,e.custom]),[['RAGAS',false,true],['SEEALSO',true,false]]);
  let s=plan(call,{revision:1,...baseB,words:['RAGAS','SEEALSO']});
  assert.equal(s.state,'complete');
  checkResults(s,{...baseB,words:['RAGAS','SEEALSO'],vocabulary:without,custom:['RAGAS']});
  assert.equal(s.results[0].placements[0].custom,true);assert.equal(s.results[0].validation.requiredExceptions,1);
  const customFills=[];brute(7,7,cellsB,without,{custom:new Set(['RAGAS']),required:['RAGAS','SEEALSO'],onFill:f=>{customFills.push(f.join('|'));return false;}});
  for(const r of s.results)assert.ok(customFills.includes(r.solution.join('|')),'brute force knows this fill');
  // A rebus: [EA] is one square, so the answer has five squares and the crossing answer holds both letters.
  const rebusWords=new Set(['TEASET','ABCDE','FGHIJ','TAF','EABG','SCH','EDI','TEJ']);
  call=engine(list(rebusWords));
  const blank=new Array(15).fill(' ');
  const record=call({op:'requiredCheck',width:5,height:3,cells:blank,words:['t[ea]set']}).entries[0];
  assert.deepEqual([record.word,record.tokens,record.length,record.letters,record.rebus,record.homes],['TEASET',['T','EA','S','E','T'],5,6,true,3]);
  s=plan(call,{revision:2,width:5,height:3,cells:blank,words:['t[ea]set']});
  assert.equal(s.state,'complete',JSON.stringify(s.diagnostics));
  assert.equal(s.results.length,1);
  const r=s.results[0];
  assert.deepEqual(r.solution,['T','EA','S','E','T','A','B','C','D','E','F','G','H','I','J']);
  assert.deepEqual(r.placements[0].cellTokens,['T','EA','S','E','T']);assert.deepEqual(r.placements[0].cells,[0,1,2,3,4]);
  assert.equal(r.cells[1],'EA','the rebus square is written into the result cells');
  assert.deepEqual(checkFill(r.solution,5,3,r.cells,rebusWords,{required:['TEASET']}),[]);
  // The same answer without brackets has six squares and no home in a five-wide grid.
  s=plan(call,{revision:3,width:5,height:3,cells:blank,words:['teaset']});
  assert.deepEqual([s.state,s.diagnostics[0].type],['invalid_input','required_invalid']);
  assert.equal(s.diagnostics[0].code,'too_long');
  // A rebus square already locked in the grid is used as it stands.
  const lockedRebus=blank.slice();lockedRebus[1]='EA';
  s=plan(call,{revision:4,width:5,height:3,cells:lockedRebus,words:['TEASET']});
  assert.equal(s.state,'complete');assert.deepEqual(s.results[0].placements[0].cellTokens,['T','EA','S','E','T']);
  // Locks are kept, and letters that are merely shown (hints) bind nothing: the planner reads only cells.
  call=engine(list(wordsB));
  const locks=cellsB.slice();locks[0]='A';locks[48]='O';locks[24]='G';
  const shown=fillsB[1].split('/').join('').split('').map(c=>c==='#'?'.':c);
  s=plan(call,{revision:5,...baseB,cells:locks,hints:shown,warmSolution:shown,words:['SEEALSO','HEREIAM']});
  assert.equal(s.state,'complete');
  checkResults(s,{...baseB,cells:locks,words:['SEEALSO','HEREIAM'],vocabulary:wordsB});
  for(const x of s.results){
    assert.deepEqual([x.solution[0],x.solution[48],x.solution[24]],['A','O','G']);
    assert.notEqual(x.solution.join(''),shown.join(''),'the shown letters were free to change');
    assert.deepEqual(x.cells,locks);
  }
  const lockedFills=allB().filter(f=>f.solution[0]==='A'&&f.solution[48]==='O'&&f.solution[24]==='G'&&f.answers.includes('SEEALSO')&&f.answers.includes('HEREIAM')).map(f=>f.solution.join('|'));
  for(const x of s.results)assert.ok(lockedFills.includes(x.solution.join('|')));
  // A lock that no fill with the required word can keep: proved.
  const clash=cellsB.slice();clash[14]='Z';
  s=plan(call,{revision:6,...baseB,cells:clash,words:['SEEALSO']});
  assert.equal(allB().filter(f=>f.solution[14]==='Z'&&f.answers.includes('SEEALSO')).length,0);
  assert.equal(s.state,'impossible');
  // A grid with a two-letter answer is refused as a grid, not searched.
  const short=cellsB.slice();short[2]='.';short[46]='.';
  s=call({op:'requiredStart',revision:7,...baseB,cells:short,words:['SEEALSO']});
  assert.deepEqual([s.state,s.searching,s.diagnostics[0].type],['invalid_grid',false,'short_entries']);
});

test('stale revisions, cancel, the list bound, determinism and step length', () => {
  const call=engine(list(wordsB));
  const args={revision:7,...baseB,words:['ASS','TAS'],symmetric:'prefer',spread:'prefer',maxResults:4};
  let s=call({op:'requiredStart',...args});
  assert.deepEqual([s.ok,s.state,s.searching,s.mode,s.revision,s.maxWords],[true,'searching',true,'required',7,40]);
  // A step for another revision changes nothing.
  const stale=call({op:'requiredStep',revision:6,budgetMs:20});
  assert.deepEqual([stale.stale,stale.state,stale.tried.attempts,stale.results.length],[true,'searching',0,0]);
  assert.equal(call({op:'requiredCancel',revision:6}).stale,true);
  assert.equal(call({op:'requiredSnapshot'}).state,'searching');
  s=call({op:'requiredStep',revision:7,budgetMs:5});
  // (Changed on purpose: a solver start now gets a step of its own, so the first short step may
  // end before any fill attempt exists. The test steps on until one has begun, and says so, which
  // is stricter than before: the cancel below then always interrupts a search with a fill attempt.)
  for(let k=0;k<50&&s.searching&&s.tried.attempts===0;k++)s=call({op:'requiredStep',revision:7,budgetMs:1});
  assert.deepEqual([s.searching,s.tried.attempts>0],[true,true],'a fill attempt has begun and the search is still running');
  // Cancel at any time; nothing runs afterwards.
  const cancelled=call({op:'requiredCancel',revision:7});
  assert.deepEqual([cancelled.state,cancelled.searching,cancelled.reason],['cancelled',false,'cancelled']);
  const after=call({op:'requiredStep',revision:7,budgetMs:20});
  assert.deepEqual([after.state,after.searching,after.tried],['cancelled',false,cancelled.tried]);
  assert.equal(call({op:'snapshot'}).searching,false,'no fill is left running');
  // The plain cancel op reaches the planner too, and another search ends it.
  call({op:'requiredStart',...args,revision:8});
  assert.equal(call({op:'cancel',revision:8}).state,'cancelled');
  call({op:'requiredStart',...args,revision:9});
  call({op:'requiredStep',revision:9,budgetMs:20});
  assert.equal(call({op:'start',solver:2,revision:10,width:7,height:7,cells:cellsB}).state,'searching');
  assert.match(call({op:'requiredStep',revision:9,budgetMs:20}).error,/No required-word search is active/);
  assert.equal(call({op:'snapshot'}).revision,10,'the fill that replaced it is untouched');
  // The same request in two fresh engines gives the same answer, step for step.
  const finish=()=>{const c=engine(list(wordsB));return plan(c,args);};
  const a=finish(),b=finish();
  assert.deepEqual(a,b);
  assert.equal(a.state,'complete');assert.ok(a.results.length>=2);
  assert.ok(a.worstStepMs<=60,'each step returns within a small multiple of its 20 ms budget on the counted clock: '+a.worstStepMs);
  // Another seed may place the words elsewhere, and is again repeatable.
  const other=plan(engine(list(wordsB)),{...args,seed:5});
  assert.equal(other.state,'complete');
  // The bound: a list over maxWords is refused with the bound stated; forty entries are read.
  const many=Array.from({length:41},(_,k)=>'W'+String.fromCharCode(65+k%26)+String.fromCharCode(65+Math.floor(k/26))+'XYZ');
  let big=call({op:'requiredCheck',...baseB,words:many});
  assert.deepEqual([big.state,big.diagnostics[0].type,big.diagnostics[0].maxWords,big.diagnostics[0].count],['invalid_input','required_too_many',40,41]);
  big=call({op:'requiredCheck',...baseB,words:many.slice(0,40)});
  assert.equal(big.entries.length,40);assert.equal(big.diagnostics.some(d=>d.type==='required_too_many'),false);
});

// ---- The shipped word list, on gallery layouts and on generated ones. The counted clock makes
// each of these searches repeat exactly, so the allowances below are counted milliseconds (one
// counted millisecond is several milliseconds of work).
test('the 1.1.0 shipped word list: gallery layouts, generated layouts, forty words, and an allowance that runs out', () => {
  // The list as shipped, read here apart from the engine: an answer of a result must be a line of
  // the word list or of the score corrections, or a required word.
  const shipped=new Set();
  for(const file of ['wordlist.txt','score-corrections.txt'])for(const line of data(file).split(/\r?\n/)){
    if(line.startsWith('#'))continue;
    const w=line.split(';')[0].toUpperCase().replace(/[^A-Z]/g,'');if(w)shipped.add(w);
  }
  const banned=data('default-exclusions.txt').split(/\r?\n/).map(s=>s.trim()).filter(s=>s&&!s.startsWith('#'));
  const call=engine(data('wordlist.txt'),{qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt'),
    familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt'),curatedRules:fs.readFileSync(new URL('../../tests/fixtures/vocabulary-1.1.0/curated-rules.txt',import.meta.url),'utf8')});
  const curated={profile:'curated',advanced:true,banned,minScore:50},familiar={familiarOnly:true,advanced:true,banned,minScore:50};
  const both={pangram:'require',duplication:'require'};
  const rowsOf=id=>catalog.find(l=>l.id===id).rows;
  // Every result, checked from the rows of its grid and the request alone.
  const checkReal=(s,rowsFor,words,vocabulary)=>{
    const fillsSeen=new Set();
    for(const r of s.results){
      const rows=rowsFor(r),width=rows[0].length,height=rows.length,cells=gridOf(rows),slots=slotsFor(width,height,cells);
      assert.deepEqual([r.width,r.height],[width,height]);
      assert.deepEqual(checkFill(r.solution,width,height,cells,shipped,{custom:new Set(words),required:words}),[],'a valid fill of the shipped list holding every required word');
      const answers=answersOf(r.solution,slots),at=placed(answers,slots,words);
      assert.ok(at,'every required word is an answer');
      assert.equal(r.placements.length,words.length,'no word was dropped');
      r.placements.forEach((p,k)=>assert.deepEqual([p.word,p.number,p.direction,p.cells],[words[k],at[k].number,at[k].direction,at[k].cells],'the placement reported is where the word stands'));
      // The engine's own reading of the vocabulary, for every answer that is not a required word.
      const others=answers.filter(a=>!words.includes(a));
      assert.deepEqual(call({op:'eligibility',words:others,...vocabulary}).words.filter(w=>!w.eligible).map(w=>w.word),[],'every other answer is in the selected vocabulary');
      assert.equal(r.verified,true);assert.equal(r.validation.valid,true);
      assert.equal(r.qualifies,r.policy?r.policy.qualifies:true);assert.equal(r.provisional,!r.qualifies);assert.equal(r.unmet.length>0,!r.qualifies,'a provisional fill names what it lacks');
      if(r.pairing.symmetry==='rotate180')assert.equal(r.pairing.pairedWords,pairedCount(at,width,height));
      const spread=spreadOf(at,width,height,cells);
      for(const key of Object.keys(spread))assert.equal(r.spread[key],spread[key],'spread '+key);
      const key=r.layoutId+':'+r.solution.join('');
      assert.equal(fillsSeen.has(key),false,'results are different fills');fillsSeen.add(key);
    }
  };

  // Mixed lengths (8, 8, 7, 6, 6) from a recorded fill of a gallery layout, with both preferences on.
  const five=['TOKENING','STEPONTO','MEDICAL','RAMONE','REREAD'];
  const open=rowsOf('open-15-2');
  let s=plan(call,{revision:1,width:15,height:15,cells:gridOf(open),...curated,policy:both,seed:1,words:five,maxResults:2,budgetMs:4000,perAttemptMs:1500,symmetric:'prefer',spread:'prefer'});
  assert.equal(s.state,'complete',JSON.stringify(s.diagnostics));
  assert.ok(s.results.length>=1);
  checkReal(s,()=>open,five,curated);
  assert.equal(s.results[0].qualifies,true,'the first result meets both requirements');
  assert.equal(s.qualifying,s.results.filter(r=>r.qualifies).length);
  assert.deepEqual(s.results[0].policy.pangram.missing,[]);
  assert.ok(s.worstStepMs<=60,'each step returns within a small multiple of its budget on the counted clock: '+s.worstStepMs);

  // The same words offered three gallery layouts: one has no eight-letter answer and is proved
  // out before any search; results come from the others, each on the layout it names.
  const ids=['theme-rails-15-2','open-15-2','original-15-5'];
  s=plan(call,{revision:2,layouts:ids.map(id=>({id,name:id,width:15,height:15,rows:rowsOf(id)})),...curated,policy:both,seed:1,words:five,maxResults:2,budgetMs:4000,perAttemptMs:600});
  assert.equal(s.state,'complete',JSON.stringify(s.diagnostics));
  assert.equal(s.scope,'layouts');
  const rails=s.layouts.find(l=>l.id==='theme-rails-15-2');
  assert.deepEqual([rails.proven,rails.attempts,rails.diagnostics[0].type,rails.diagnostics[0].because],[true,0,'required_no_slot','length']);
  assert.ok(s.results.length>=1);
  for(const r of s.results)assert.ok(r.layoutId==='open-15-2'||r.layoutId==='original-15-5');
  checkReal(s,r=>rowsOf(r.layoutId),five,curated);

  // Generated layouts: each is built around the words, each result names its rows, and two
  // results are not variations of one layout (the same word squares with few blocks changed).
  const three=['TOKENING','STEPONTO','MEDICAL'];
  s=plan(call,{revision:3,scope:'generate',width:15,height:15,...curated,policy:{pangram:'off',duplication:'require'},seed:1,words:three,maxResults:2,budgetMs:6000,perAttemptMs:1500});
  assert.equal(s.state,'complete',JSON.stringify(s.diagnostics));
  assert.ok(s.results.length>=1);
  for(const r of s.results){
    assert.equal(r.generated,true);assert.equal(r.kind,'plan');
    assert.deepEqual([r.rows.length,r.rows.every(row=>/^[#.]{15}$/.test(row))],[15,true]);
    const summary=s.layouts.find(l=>l.id===r.layoutId);
    assert.deepEqual([summary.generated,summary.rows,summary.outcome],[true,r.rows,'filled']);
  }
  checkReal(s,r=>r.rows,three,curated);
  assert.ok(s.generation.layouts>=s.results.length&&s.generation.tries>=s.generation.layouts);
  for(let a=0;a<s.results.length;a++)for(let b=a+1;b<s.results.length;b++){
    const x=s.results[a],y=s.results[b];
    assert.notEqual(x.layoutId,y.layoutId);
    const squares=r=>r.placements.flatMap(p=>p.cells).sort((p,q)=>p-q).join(',');
    let blocks=0;for(let i=0;i<225;i++)if((x.solution[i]==='.')!==(y.solution[i]==='.'))blocks++;
    assert.ok(blocks>0,'two results are two layouts');
    assert.ok(squares(x)!==squares(y)||blocks>=9,'not a variation of an earlier layout');
  }
  assert.match(call({op:'requiredStart',revision:4,scope:'generate',width:7,height:7,...curated,words:three}).error,/15 × 15 or 21 × 21/);

  // An allowance that runs out is not a proof. These five words have no fill on this layout that
  // the solver can find or refute within one short attempt: the answer says that no fill was
  // found and that this proves nothing. (Should a later solver settle the case this quickly,
  // choose another case here; do not loosen the assertions.)
  const hard=JSON.parse(fs.readFileSync(new URL('../../fixtures/bench-1.1/constrained.json',import.meta.url),'utf8')).cases.find(c=>c.id==='required-15-6');
  const hardCells=gridOf(hard.rows);
  s=plan(call,{revision:5,width:15,height:15,cells:hardCells,...curated,policy:both,seed:1,words:hard.required,maxResults:1,maxAttempts:1,perAttemptMs:100});
  assert.deepEqual([s.state,s.reason,s.results.length,s.qualifying,s.proof],['budget_exhausted','attempts',0,0,null]);
  assert.deepEqual([s.diagnostics[0].type,s.diagnostics[0].attempts,s.diagnostics[0].unresolved],['budget_exhausted',1,1]);
  assert.match(s.diagnostics[0].message,/This does not prove that none exists\./);
  // The same words under exact symmetry cannot be paired (three of six letters, one of eight, one
  // of seven): that is a proof, made before any search, and it names the limit that stood in the way.
  s=plan(call,{revision:6,width:15,height:15,cells:hardCells,...curated,policy:both,seed:1,words:hard.required,maxResults:1,symmetric:'exact'});
  assert.deepEqual([s.state,s.reason,s.results.length,s.tried.attempts],['impossible','proof',0,0]);
  assert.deepEqual(s.proof,{type:'symmetry_unpairable',layouts:1});
  assert.deepEqual(s.diagnostics[0].lengths.map(l=>[l.length,l.count]).sort((a,b)=>a[0]-b[0]),[[6,3],[7,1],[8,1]]);
  assert.deepEqual(s.diagnostics[0].relax,{constraint:'symmetric',to:'prefer'});
  assert.deepEqual(s.relaxations.map(r=>[r.constraint,r.to,r.determined,r.baseline,r.arrangements>0]),[['symmetric','prefer',true,0,true]]);

  // A list at the bound: forty answers of a recorded fill of this layout (made with the Familiar
  // vocabulary, so a fill holding all forty exists). Every one of the forty is placed.
  const forty=('TOKENING STEPONTO NICEJOB MEDICAL QUIETER SIMILAR STRONG STATES THRIVE REREAD FROZEN THEBAR CRAVEN ARRIVE NOTONE GEARED RAMONE BLADES BAREST LAUREN '
    +'BATTEN ROMANO DAMIEN SHARDS ALTAIR REUSED LEANED SAXONS GREED OFFER FAKES TOTEM DOMES SEDAN NOSES MAJOR MARTY HOPED LEGAL CENTS').split(' ');
  assert.equal(forty.length,40);
  s=plan(call,{revision:7,width:15,height:15,cells:gridOf(open),...familiar,policy:{pangram:'off',duplication:'require'},seed:1,words:forty,maxResults:1,budgetMs:6000,perAttemptMs:3000});
  assert.equal(s.state,'complete',JSON.stringify(s.diagnostics));
  assert.deepEqual([s.entries.length,s.maxWords,s.results.length,s.results[0].placements.length],[40,40,1,40]);
  checkReal(s,()=>open,forty,familiar);
  assert.equal(s.results[0].validation.requiredWords,40);
  assert.ok(s.worstStepMs<=60,'a list at the bound keeps each step short: '+s.worstStepMs);
});

test('the 1.1.1 Curated starter places forty distinct required answers with a checked pangram',()=>{
  const t=catalog.find(l=>l.id==='open-15-2');
  const a=JSON.parse(fs.readFileSync(new URL('../../fixtures/layout-audit.json',import.meta.url),'utf8'));
  const f=a.layouts[t.id].fills.find(x=>x.valid.includes('curated')&&x.qualifies);
  const witness=(f.rows||t.referenceSolutionRows).join('').replaceAll('#','.').split('');
  const cells=gridOf(t.rows),slots=slotsFor(15,15,cells),words=[...new Set(answersOf(witness,slots))].slice(0,40);
  const banned=data('default-exclusions.txt').split(/\r?\n/).filter(w=>/^[A-Z]+$/.test(w));
  const call=engine(data('wordlist.txt'),{qualityTokens:data('quality-tokens.txt'),phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt'),
    familiarTokens:data('familiar-tokens.txt'),familiarExceptions:data('familiar-exceptions.txt'),curatedRules:data('curated-rules.txt')});
  const vocabulary={profile:'curated',advanced:true,banned};
  const r=plan(call,{revision:11,width:15,height:15,cells:witness.map((t,i)=>t!=='.'&&i%9===0?' ':t),hints:witness,...vocabulary,words,policy:{pangram:'require',duplication:'require'},maxResults:1,budgetMs:6000});
  assert.equal(words.length,40);assert.equal(r.state,'complete',JSON.stringify(r.diagnostics));
  const first=r.results[0],answers=answersOf(first.solution,slots);
  assert.equal(first.validation.valid,true);assert.equal(first.qualifies,true);
  assert.ok(words.every(w=>answers.includes(w)));assert.equal(first.placements.length,40);
  assert.deepEqual(call({op:'eligibility',words:answers,...vocabulary}).words.filter(w=>!w.eligible),[]);
});
