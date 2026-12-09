// Required Words (CrossStudio 1.1). One reading of a required-word list for every entry point
// (start and the planner), and a planner that puts every word into a grid and returns several
// checked fills. A required word is never dropped, replaced or relaxed: a list that cannot be met
// is reported, with the reason when one can be proved. The contract is in engine/API.md under
// "Required Words".

// The planner's real bound on a list. Each word needs an answer of its own, the arrangement search
// is bounded by nodes and time (not by the number of words), and 40 keeps one step short on a
// 21 x 21 grid. A length with more words than answers is diagnosed separately.
const REQUIRED_MAX_WORDS=40;
const REQUIRED_MAX_WORDS_REASON='Each required word needs an answer of its own. The search over placements is bounded by time, not by the size of the list; 40 keeps every step short on a 21 x 21 grid.';
// A required-word search ends when any of these begins.
const REQUIRED_ENDED_BY=new Set(['loadDictionary','start','themeStart','repairStart','improveStart']);
let requiredPlanner=null;

// Accented letters fold to their base letter. The table is explicit because the engine may run
// without Unicode normalization data.
const REQUIRED_FOLD=(()=>{
  const map=new Map();
  const add=(to,chars)=>{for(const c of chars){map.set(c,to);const low=c.toLowerCase();if(low!==c&&low.length===1)map.set(low,to);}};
  add('A','\u00C0\u00C1\u00C2\u00C3\u00C4\u00C5\u0100\u0102\u0104');add('C','\u00C7\u0106\u0108\u010A\u010C');add('D','\u010E\u0110\u00D0');
  add('E','\u00C8\u00C9\u00CA\u00CB\u0112\u0114\u0116\u0118\u011A');add('G','\u011C\u011E\u0120\u0122');add('H','\u0124\u0126');
  add('I','\u00CC\u00CD\u00CE\u00CF\u0128\u012A\u012C\u012E\u0130');add('J','\u0134');add('K','\u0136');add('L','\u0139\u013B\u013D\u013F\u0141');
  add('N','\u00D1\u0143\u0145\u0147');add('O','\u00D2\u00D3\u00D4\u00D5\u00D6\u00D8\u014C\u014E\u0150');add('R','\u0154\u0156\u0158');
  add('S','\u015A\u015C\u015E\u0160');add('T','\u0162\u0164\u0166');add('U','\u00D9\u00DA\u00DB\u00DC\u0168\u016A\u016C\u016E\u0170\u0172');
  add('W','\u0174');add('Y','\u00DD\u0176\u0178');add('Z','\u0179\u017B\u017D');
  add('AE','\u00C6');add('OE','\u0152');add('TH','\u00DE');add('IJ','\u0132');
  map.set('\u00DF','SS');map.set('\u1E9E','SS');map.set('\u0131','I');
  return map;
})();
// Removed without comment: white space, ordinary punctuation, combining marks and invisible marks.
const REQUIRED_SKIP=/[\s!"#%&'()*,\-.\/:;?@\\_`{}\u00A1\u00A7\u00AB\u00AD\u00B4\u00B6\u00B7\u00BB\u00BF\u02B9-\u02BC\u0300-\u036F\u200B-\u200F\u2010-\u2027\u2030-\u205E\u2060\uFEFF]/;

// One entry's text as squares. Letters fold to A to Z, spaces and punctuation go, and a bracketed
// group is one square holding all its letters (a rebus). Anything else cannot be an answer letter.
function requiredTokens(text) {
  const tokens=[],bad=[];let group=null;
  for(const ch of String(text)){
    if(ch==='['){if(group!==null)return {problem:'bad_rebus',detail:'nested'};group='';continue;}
    if(ch===']'){
      if(group===null)return {problem:'bad_rebus',detail:'unopened'};
      if(!group.length)return {problem:'bad_rebus',detail:'empty'};
      if(group.length>12)return {problem:'bad_rebus',detail:'long'};
      tokens.push(group);group=null;continue;
    }
    let letters;
    if(ch>='A'&&ch<='Z')letters=ch;
    else if(ch>='a'&&ch<='z')letters=ch.toUpperCase();
    else if(REQUIRED_FOLD.has(ch))letters=REQUIRED_FOLD.get(ch);
    else if(REQUIRED_SKIP.test(ch))continue;
    else{if(!bad.includes(ch))bad.push(ch);continue;}
    if(group!==null)group+=letters;else for(const c of letters)tokens.push(c);
  }
  if(bad.length)return {problem:'bad_characters',characters:bad.slice(0,8)};
  if(group!==null)return {problem:'bad_rebus',detail:'unclosed'};
  return {tokens};
}

// 0 Across, 1 Down, null either; undefined when the value is none of them.
function requiredDirection(value) {
  if(value===undefined||value===null)return null;
  if(value===0||value===1)return value;
  if(typeof value==='string'){
    const v=value.trim().toLowerCase();
    if(v==='across'||v==='0')return 0;
    if(v==='down'||v==='1')return 1;
    if(v==='either')return null;
  }
  return undefined;
}

// A pin limits where one word may go. {number, direction} names one answer; row and column (one
// zero-based index or a list) and region ({top,left,bottom,right}, inclusive, or a list of cell
// indexes) keep every square of the word inside. null for no pin, undefined when it cannot be read.
function requiredPin(value) {
  if(value===undefined||value===null)return null;
  if(typeof value!=='object'||Array.isArray(value))return undefined;
  const pin={};
  const ints=v=>{const list=Array.isArray(v)?v:[v];return list.length&&list.every(n=>Number.isInteger(n)&&n>=0)?list.slice():null;};
  if(value.number!==undefined){
    if(!Number.isInteger(value.number)||value.number<1)return undefined;
    const d=requiredDirection(value.direction);if(d===undefined)return undefined;
    pin.number=value.number;pin.direction=d;
  }
  if(value.row!==undefined){pin.rows=ints(value.row);if(!pin.rows)return undefined;}
  if(value.column!==undefined){pin.columns=ints(value.column);if(!pin.columns)return undefined;}
  if(value.region!==undefined){
    const r=value.region;
    if(Array.isArray(r)){pin.cells=ints(r);if(!pin.cells)return undefined;}
    else if(r&&typeof r==='object'&&[r.top,r.left,r.bottom,r.right].every(n=>Number.isInteger(n)&&n>=0)&&r.bottom>=r.top&&r.right>=r.left)pin.box=[r.top,r.left,r.bottom,r.right];
    else return undefined;
  }
  return Object.keys(pin).length?pin:undefined;
}

function requiredPinAllows(pin,slot,width) {
  if(!pin)return true;
  if(pin.number!==undefined&&(slot.number!==pin.number||pin.direction!==null&&slot.direction!==pin.direction))return false;
  if(pin.rows&&!slot.cells.every(i=>pin.rows.includes(Math.floor(i/width))))return false;
  if(pin.columns&&!slot.cells.every(i=>pin.columns.includes(i%width)))return false;
  if(pin.cells&&!slot.cells.every(i=>pin.cells.includes(i)))return false;
  if(pin.box&&!slot.cells.every(i=>{const y=Math.floor(i/width),x=i%width;return y>=pin.box[0]&&x>=pin.box[1]&&y<=pin.box[2]&&x<=pin.box[3];}))return false;
  return true;
}

// The one reading of a required-word list (defect C2). input is a list, or one string or object
// (a list of one), or nothing (an empty list). Every entry gives a record; nothing is dropped.
// A record: index, text (as typed), word (A to Z letters), tokens (one per square), length (in
// squares), rebus, direction (0, 1 or null), revealer, slots (answer indexes, start only), pin,
// valid, problems [{code, message, ...}]. opts.maxSquares is the longest answer the grid can hold
// (its longer side, or more letters where locked rebus squares widen an answer).
function normalizeRequired(input,opts={}) {
  const list=Array.isArray(input)?input:input===undefined||input===null?[]:[input];
  const most=Number(opts.maxSquares)||21,first=new Map();
  return list.map((item,index)=>{
    const e={index,text:null,word:null,tokens:null,length:0,rebus:false,direction:null,revealer:false,slots:null,pin:null,pinGiven:null,valid:false,problems:[]};
    const problem=(code,message,extra)=>e.problems.push({code,message,...extra});
    const object=item!==null&&typeof item==='object'&&!Array.isArray(item);
    const text=typeof item==='string'?item:object&&typeof item.word==='string'?item.word:object&&typeof item.answer==='string'?item.answer:null;
    const where='Entry '+(index+1);
    if(text===null){
      problem('not_text',where+' is not text.',{given:item===null?'null':Array.isArray(item)?'list':object?'object without a word':typeof item});
      return e;
    }
    e.text=text;
    const shown=where+' ('+JSON.stringify(text.length>40?text.slice(0,40)+'...':text)+')';
    const parsed=requiredTokens(text);
    if(parsed.problem==='bad_characters')problem('bad_characters',shown+' has characters an answer cannot hold: '+parsed.characters.join(' ')+'.',{characters:parsed.characters});
    else if(parsed.problem==='bad_rebus')problem('bad_rebus',shown+(parsed.detail==='empty'?' has an empty rebus square.':parsed.detail==='long'?' has a rebus square of more than 12 letters.':' has square brackets that do not pair up.'),{detail:parsed.detail});
    else if(!parsed.tokens.length)problem('empty',shown+' has no letters.');
    else{
      e.tokens=parsed.tokens;e.word=e.tokens.join('');e.length=e.tokens.length;e.rebus=e.tokens.some(t=>t.length>1);
      if(e.length<3)problem('too_short',e.word+' needs at least three squares.',{length:e.length});
      else if(e.length>most)problem('too_long',e.word+' is longer than the grid: '+e.length+' squares, and the longest answer has '+most+'.',{length:e.length,maxSquares:most});
      if(first.has(e.word))problem('duplicate',e.word+' is listed more than once.',{duplicateOf:first.get(e.word)});
      else first.set(e.word,index);
    }
    if(object){
      const name=e.word||shown;
      const direction=requiredDirection(item.direction);
      if(direction===undefined)problem('bad_direction',name+' has a direction that is not Across, Down or Either.');
      else e.direction=direction;
      if(item.slots!==undefined&&item.slots!==null){
        const numbers=Array.isArray(item.slots)?item.slots.map(Number):null;
        if(!numbers||numbers.some(n=>!Number.isInteger(n)||n<0))problem('bad_slots',name+' has an answer list that cannot be read.');
        else e.slots=numbers;
      }
      const pin=requiredPin(item.pin);
      if(pin===undefined)problem('bad_pin',name+' has a pin that cannot be read.');
      else if(pin){e.pin=pin;e.pinGiven=item.pin;}
      e.revealer=item.revealer===true;
    }
    e.valid=e.problems.length===0;
    return e;
  });
}

// Whether each word is in the selected vocabulary (call after ensureProfile).
function requiredVocabulary(entries) {
  for(const e of entries){
    if(!e.word)continue;
    e.inVocabulary=eligible.has(e.word);e.inDictionary=allWords.has(e.word)||corrections.has(e.word);e.custom=!e.inVocabulary;
  }
  return entries;
}

function requiredRecord(e,extra) {
  return {index:e.index,text:e.text,word:e.word,tokens:e.tokens,length:e.length,letters:e.word?e.word.length:0,rebus:e.rebus,
    direction:e.direction,revealer:e.revealer,...(e.pin?{pin:e.pinGiven}:{}),...(e.slots?{slots:e.slots.slice()}:{}),
    inVocabulary:!!e.inVocabulary,inDictionary:!!e.inDictionary,custom:!!(e.word&&e.custom),valid:e.valid,problems:e.problems,...extra};
}

// The required list of a start request. A malformed entry is an error that names it; an answer of
// the wrong size is left for the grid check, which reports it as a proof.
function requiredForStart(input,width,height) {
  const entries=normalizeRequired(input,{maxSquares:252});
  for(const e of entries){
    const p=e.problems.find(x=>x.code!=='too_short'&&x.code!=='too_long');
    if(p)throw Error('Required words: '+p.message);
  }
  return entries;
}

// The word's tokens square by square in one answer, or null when it cannot stand there: wrong
// size, or a locked square disagrees. writeRebus lets a rebus square be written into an open
// square (the planner does that; a plain fill cannot).
function requiredFit(entry,slot,cells,writeRebus) {
  if(entry.rebus){
    if(slot.cells.length!==entry.tokens.length)return null;
    for(let p=0;p<entry.tokens.length;p++){
      const c=cells[slot.cells[p]],t=entry.tokens[p];
      if(c===' '){if(t.length>1&&!writeRebus)return null;}else if(c!==t)return null;
    }
    return entry.tokens;
  }
  if(slot.expandedLength!==entry.word.length)return null;
  const tokens=[];
  for(let p=0;p<slot.cells.length;p++){
    const c=cells[slot.cells[p]],part=entry.word.slice(slot.offsets[p],slot.offsets[p]+slot.widths[p]);
    if(c!==' '&&c!==part)return null;
    tokens.push(part);
  }
  return tokens;
}

// Where one word may go in a grid {width, cells, slots}: the answers of its size that its
// direction, answer list and pin allow and whose locked letters agree with it. `because` names the
// first limit that left none. A locked copy of the word decides the matter (defect C3): inside
// the limits it is the only home, outside them the request has no valid fill, since no fill holds
// the same answer twice. The same holds when the locks leave an excluded answer no other word.
// options: direction (0, 1 or null: a default for words without their own), writeRebus,
// allow(entry, slot) (a further position rule), plan (the only answer index allowed), entries
// (the whole list, to recognise other custom words).
function requiredHomes(entry,grid,options={}) {
  const {width,cells,slots}=grid,write=options.writeRebus===true;
  const direction=entry.direction!==null?entry.direction:options.direction===undefined?null:options.direction;
  const out={homes:[],tokens:new Map(),because:null,direction,locked:null,lockedElsewhere:null,forcedElsewhere:null};
  const sized=slots.filter(s=>entry.rebus?s.cells.length===entry.tokens.length:s.expandedLength===entry.word.length);
  const steps=[['direction',s=>direction===null||s.direction===direction],['slots',s=>!entry.slots||entry.slots.includes(s.index)],
    ['pin',s=>requiredPinAllows(entry.pin,s,width)],['revealer',s=>!options.allow||options.allow(entry,s)],['plan',s=>options.plan===undefined||options.plan===s.index]];
  let pool=sized;
  if(!pool.length)out.because='length';
  for(const [name,test] of steps){
    if(!pool.length)break;
    pool=pool.filter(test);
    if(!pool.length)out.because=name;
  }
  const allowed=new Set(pool.map(s=>s.index));
  for(const s of pool){const t=requiredFit(entry,s,cells,write);if(t){out.homes.push(s.index);out.tokens.set(s.index,t);}}
  if(pool.length&&!out.homes.length)out.because='letters';
  const copy=slots.find(s=>!s.pattern.includes(' ')&&s.pattern===entry.word);
  if(copy){
    if(out.homes.includes(copy.index)){out.homes=[copy.index];out.locked=copy.index;}
    else out.lockedElsewhere=copy.index;
    return out;
  }
  for(const s of sized){
    if(allowed.has(s.index)||!s.pattern.includes(' ')||!requiredFit(entry,s,cells,false))continue;
    const others=WordDB.numMatches(s.expandedLength,WordDB.matchingBitmap(s.pattern))-(eligible.has(entry.word)?1:0);
    if(others>0)continue;
    if((options.entries||[]).some(o=>o.index!==entry.index&&o.word&&!eligible.has(o.word)&&requiredFit(o,s,cells,false)))continue;
    out.forcedElsewhere=s.index;break;
  }
  return out;
}

// The diagnostic for a word with no allowed home, or null when it has one.
function requiredHomeDiagnostic(entry,found,grid) {
  const name=s=>s.number+(s.direction===0?' Across':' Down');
  const at=found.lockedElsewhere!==null?found.lockedElsewhere:found.forcedElsewhere;
  if(at!==null){
    const s=grid.slots[at],locked=found.lockedElsewhere!==null;
    return {type:'required_locked_elsewhere',word:entry.word,number:s.number,direction:s.direction,cells:s.cells.slice(),...(locked?{}:{forced:true}),
      message:locked?entry.word+' is locked at '+name(s)+', where its limits do not allow it.'
        :entry.word+' is the only word that fits '+name(s)+', where its limits do not allow it.'};
  }
  if(found.homes.length)return null;
  const size=entry.length+(entry.rebus?' squares':' letters'),why=found.because;
  const direction=found.direction===0?'Across ':found.direction===1?'Down ':'';
  const message=why==='length'?entry.word+' has no answer of '+size+' to go in.'
    :why==='direction'?entry.word+' has no '+direction+'answer of '+size+' to go in.'
    :why==='slots'||why==='pin'?entry.word+' has no answer of '+size+' where it is pinned.'
    :why==='revealer'?entry.word+' has no answer of '+size+' in the revealer position.'
    :why==='plan'?entry.word+' is not where the layout was built to hold it.'
    :entry.word+' does not fit the locked letters of any answer it may use.';
  return {type:'required_no_slot',message,word:entry.word,because:why};
}

// The symmetries a block pattern has. Answer positions pair under the first that holds; a grid
// with none is paired by half-turn wherever an answer's image is itself an answer.
const REQUIRED_SYMMETRIES=['rotate180','mirrorLeftRight','mirrorTopBottom','diagonal','antidiagonal'];
function requiredImageCell(kind,i,width,height) {
  const x=i%width,y=Math.floor(i/width);
  switch(kind){
    case 'rotate180':return (height-1-y)*width+(width-1-x);
    case 'mirrorLeftRight':return y*width+(width-1-x);
    case 'mirrorTopBottom':return (height-1-y)*width+x;
    case 'diagonal':return x*width+y;
    default:return (width-1-x)*width+(height-1-y);
  }
}
function requiredSymmetry(width,height,cells,slots,asked) {
  const square=kind=>width===height||kind!=='diagonal'&&kind!=='antidiagonal';
  const all=REQUIRED_SYMMETRIES.filter(kind=>square(kind)&&cells.every((c,i)=>(c==='.')===(cells[requiredImageCell(kind,i,width,height)]==='.')));
  const kind=asked&&asked!=='auto'?asked:all[0]||'rotate180';
  const key=list=>list.slice().sort((a,b)=>a-b).join(',');
  const byCells=new Map(slots.map(s=>[key(s.cells),s.index]));
  const image=slots.map(s=>{if(!square(kind))return -1;const k=key(s.cells.map(i=>requiredImageCell(kind,i,width,height)));return byCells.has(k)?byCells.get(k):-1;});
  return {kind,grid:all.includes(kind),all,image};
}

class RequiredPlanner {
  constructor(args,checkOnly=false) {
    if(!allWords.size)throw Error('Load the dictionary first.');
    const minScore=args.minScore===undefined?50:Number(args.minScore);
    if(!Number.isFinite(minScore)||minScore<0||minScore>100)throw Error('Invalid minimum score.');
    this.args=args;this.revision=checkOnly?0:Number(args.revision);this.started=Date.now();this.ended=0;
    if(!Number.isSafeInteger(this.revision)||this.revision<0)throw Error('A nonnegative revision is required.');
    const choice=(name,value,options,fallback)=>{
      if(value===undefined||value===null)return fallback;
      if(!options.includes(value))throw Error('Choose '+options.join(', ')+' for '+name+'.');
      return value;
    };
    const level=v=>v===true?'prefer':v===false?'off':v;
    const c=this.controls={
      symmetric:choice('symmetric',level(args.symmetric),['off','prefer','exact'],'off'),
      spread:choice('spread',level(args.spread),['off','prefer'],'off'),
      direction:choice('direction',args.direction===0?'across':args.direction===1?'down':typeof args.direction==='string'?args.direction.toLowerCase():args.direction,['either','across','down'],'either'),
      avoidIntersections:args.avoidIntersections===true,preserveOrder:args.preserveOrder===true,
      revealerPosition:choice('revealerPosition',args.revealerPosition,['any','center','bottomRight','either','last'],'any'),
      symmetryKind:choice('symmetryKind',args.symmetryKind,['auto'].concat(REQUIRED_SYMMETRIES),'auto')};
    this.scope=choice('scope',args.scope,['current','layouts','generate'],args.generate===true?'generate':Array.isArray(args.layouts)?'layouts':'current');
    this.maxResults=Math.max(1,Math.min(8,Number(args.maxResults)||3));
    this.policy=args.policy?normalizePolicy(args.policy):null;
    if(this.policy&&this.policy.duplication!=='off'&&!qualityModel)throw Error('Repeated-word checks need the word-quality inputs, which have not been loaded.');
    // A check must not change the session's profile (a running fill keeps its own); a search selects it.
    if(checkOnly)useProfile(profileFor(minScore,args.banned||[],profileGate(args),args.advanced===true,args.ratings||null));
    else ensureProfile(minScore,args.banned||[],profileGate(args),args.advanced===true,args.ratings||null);
    this.state='searching';this.reason=null;this.proof=null;this.results=[];this.diagnostics=[];this.relaxations=[];this.log=[];this.serial=0;
    this.tried={attempts:0,pinned:0,free:0,refuted:0,filled:0,provenImpossible:0,unresolved:0,discarded:0,duplicates:0,arrangements:0,nodes:0};
    this.active=null;this.worker=null;this.generator=null;this.sliceBegan=0;this.sliceEnd=0;
    const size=Number(args.width||args.size);
    if(this.scope==='generate'){
      if(![15,21].includes(size))throw Error('Generated layouts must be 15 × 15 or 21 × 21.');
      this.layouts=[];
    }else if(this.scope==='layouts'){
      if(!Array.isArray(args.layouts)||!args.layouts.length||args.layouts.length>400)throw Error('Choose at least one layout, up to 400 at a time.');
      this.layouts=args.layouts.map((source,index)=>this.makeLayout(source,index));
    }else this.layouts=[this.makeLayout({id:'current',name:'Current grid',width:args.width,height:args.height,cells:args.cells},0)];
    // The longest answer any of the grids can hold; a locked rebus square widens its answers.
    const maxSquares=this.scope==='generate'?size:Math.max(...this.layouts.map(l=>Math.max(l.width,l.height,...l.slots.map(s=>s.expandedLength))));
    this.entries=requiredVocabulary(normalizeRequired(args.words!==undefined?args.words:args.required,{maxSquares}));
    this.words=this.entries;
    const problems=[];
    if(!this.entries.length)problems.push({type:'required_empty',message:'Enter at least one required word.'});
    if(this.entries.length>REQUIRED_MAX_WORDS)problems.push({type:'required_too_many',count:this.entries.length,maxWords:REQUIRED_MAX_WORDS,
      message:'A list holds at most '+REQUIRED_MAX_WORDS+' required words. This one has '+this.entries.length+'.'});
    const revealers=this.entries.filter(e=>e.revealer);
    if(revealers.length>1)problems.push({type:'required_revealers',indexes:revealers.map(e=>e.index),message:'Mark only one word as the revealer.'});
    for(const e of this.entries)for(const p of e.problems)problems.push({type:'required_invalid',index:e.index,text:e.text,word:e.word,...p});
    if(problems.length){this.state='invalid_input';this.reason='invalid_input';this.diagnostics=problems;this.ended=Date.now();return;}
    const usable=this.layouts.filter(l=>!l.invalid);
    if(this.scope!=='generate'&&!usable.length){
      this.state='invalid_grid';this.reason='invalid_grid';this.diagnostics=this.layouts[0].invalid;this.ended=Date.now();return;
    }
    this.rules={exact:c.symmetric==='exact',avoid:c.avoidIntersections,order:c.preserveOrder,last:c.revealerPosition==='last'&&revealers.length===1};
    this.rebus=this.words.some(e=>e.rebus);
    // Without rules between the words the solver may choose the homes itself (a free attempt).
    this.freeAllowed=!this.rebus&&!this.rules.exact&&!this.rules.avoid&&!this.rules.order&&!this.rules.last;
    this.plain=c.symmetric==='off'&&c.spread==='off';
    for(const layout of usable){layout.placed=this.place(layout,c);if(layout.placed.diagnostics.length)this.prove(layout);}
    if(checkOnly)return;
    this.seed=Number(args.seed)||1;this.random=seededRandom(this.seed*7919+29);
    const large=this.scope==='generate'?size>15:this.layouts.some(l=>l.width*l.height>300);
    this.budgetMs=Math.max(200,Math.min(600000,Number(args.budgetMs)||(large?90000:45000)));
    this.perAttemptMs=Math.max(100,Math.min(60000,Number(args.perAttemptMs)||(large?12000:5000)));
    this.maxAttempts=Math.max(1,Math.min(2000,Number(args.maxAttempts)||60));
    this.feasibleMs=large?300:120;
    if(this.scope==='generate'){
      this.unfillable=0;this.similarRejected=0;
      this.generator=new ThemeLayoutGenerator({...args,width:size,requireThemeSymmetry:c.symmetric==='exact',generateDirection:c.direction,
        revealerPosition:c.revealerPosition==='center'||c.revealerPosition==='bottomRight'?c.revealerPosition:'either'},
        this.words.map((e,k)=>({answer:e.word,tokens:e.rebus?e.tokens:null,length:e.length,revealer:e.revealer,index:k})),seededRandom(this.seed*7919+13),
        pattern=>WordDB.numMatches(pattern.length,WordDB.matchingBitmap(pattern)));
    }
    // The solver's word list for this vocabulary is built here, once, so that no step pays for it.
    lexiconForProfile();
    this.worker=this.work();
  }

  makeLayout(source,index) {
    const width=Number(source.width||source.size),height=Number(source.height||source.size||width);
    if(!Number.isInteger(width)||!Number.isInteger(height)||width<3||height<3||width>21||height>21)throw Error('Grid dimensions must be between 3 and 21.');
    let cells=source.cells;
    if(!cells&&Array.isArray(source.rows))cells=source.rows.flatMap(row=>String(row).split('').map(ch=>ch==='#'?'.':ch==='.'?' ':ch));
    cells=normalizeCells(cells,width,height);
    const slots=slotsFor(width,height,cells),short=slots.filter(s=>s.cells.length<3),whole=connected(width,height,cells);
    const invalid=[];
    if(short.length)invalid.push({type:'short_entries',message:'Every Across and Down answer needs at least three squares.',cells:Array.from(new Set(short.flatMap(s=>s.cells)))});
    if(!whole)invalid.push({type:'disconnected',message:'The open squares must form one connected grid.'});
    const layout={id:String(source.id||'layout-'+index),name:String(source.name||source.id||'Layout '+(index+1)),width,height,cells,slots,
      invalid:invalid.length?invalid:null,generated:source.generated===true,rows:Array.isArray(source.rows)?source.rows.slice():null,
      placed:null,proven:false,finished:false,scored:false,complete:false,queue:[],kept:[],attempts:0,results:0,pinnedFailed:0,impossible:0,unresolved:0,freeTried:false,refills:0,refillMisses:0,outcome:null,
      open:[],centers:slots.map(s=>{let x=0,y=0;for(const i of s.cells){x+=i%width;y+=Math.floor(i/width);}return [x/s.cells.length,y/s.cells.length];}),dist:new Map(),planOf:null};
    if(invalid.length)layout.outcome='invalid: '+invalid[0].message;
    for(let i=0;i<cells.length;i++)if(cells[i]!=='.')layout.open.push(i);
    if(Array.isArray(source.plan)){
      layout.planOf=new Map();
      for(const item of source.plan){const s=slots.find(x=>x.cells.join(',')===item.cells.join(','));layout.planOf.set(item.index,s?s.index:-1);}
    }
    return layout;
  }

  // A revealer's position: center is the middle row (Across) or the middle column across the
  // middle square (Down); bottomRight starts in the lower 35% and reaches the right 35%.
  revealerAllows(e,s,layout,position) {
    if(!e.revealer||position==='any'||position==='last')return true;
    const midRow=(layout.height-1)/2,midCol=(layout.width-1)/2;
    const rows=s.cells.map(i=>Math.floor(i/layout.width)),cols=s.cells.map(i=>i%layout.width);
    const center=s.direction===0?rows[0]===midRow:cols[0]===midCol&&rows[0]<=midRow&&rows[rows.length-1]>=midRow;
    const bottomRight=Math.min(...rows)>=Math.floor(layout.height*.65)&&Math.max(...cols)>=Math.floor(layout.width*.65);
    return position==='center'?center:position==='bottomRight'?bottomRight:center||bottomRight;
  }

  // Homes for every word under the given controls, with whatever can be proved before any search.
  place(layout,c) {
    const words=this.words,direction=c.direction==='across'?0:c.direction==='down'?1:null,diagnostics=[];
    const sym=requiredSymmetry(layout.width,layout.height,layout.cells,layout.slots,c.symmetryKind);
    const homes=[],tokens=[];
    words.forEach((e,k)=>{
      const view=c.dropDirections?{...e,direction:null}:c.dropPins?{...e,pin:null,slots:null}:e;
      const found=requiredHomes(view,layout,{direction,writeRebus:true,entries:words,allow:(entry,s)=>this.revealerAllows(entry,s,layout,c.revealerPosition),
        ...(layout.planOf?{plan:layout.planOf.get(k)}:{})});
      homes.push(found.homes);tokens.push(found.tokens);
      const d=requiredHomeDiagnostic(view,found,layout);
      if(d){
        if(d.because==='direction')d.relax={constraint:e.direction!==null?'wordDirection':'direction',to:'either'};
        if(d.because==='pin'||d.because==='slots'||d.type==='required_locked_elsewhere'&&(e.pin||e.slots))d.relax={constraint:'pins',to:'none'};
        if(d.because==='revealer')d.relax={constraint:'revealerPosition',to:'any'};
        if(d.type==='required_locked_elsewhere'&&!d.relax)d.relax={constraint:e.direction!==null?'wordDirection':'direction',to:'either'};
        diagnostics.push(d);
      }
    });
    if(diagnostics.length)return {sym,homes,tokens,diagnostics};
    // Words of one size need that many different answers.
    const groups=new Map();
    words.forEach((e,k)=>{if(!groups.has(e.length))groups.set(e.length,[]);groups.get(e.length).push(k);});
    for(const [length,ks] of groups){
      const union=new Set();for(const k of ks)for(const a of homes[k])union.add(a);
      if(union.size<ks.length)diagnostics.push({type:'required_too_many_for_length',length,count:ks.length,answers:union.size,words:ks.map(k=>words[k].word),
        message:ks.length+' required words of '+length+' squares need '+ks.length+' answers of that size. They can use only '+union.size+'.'});
    }
    if(c.symmetric==='exact'&&!diagnostics.length){
      // Exact symmetry: every word stands in an answer whose image holds another required word of
      // the same size, or in an answer that is its own image. A size with an odd number of words
      // and no self-image answer has a word without a partner.
      const img=sym.image,relax={constraint:'symmetric',to:'prefer'},lacking=[];
      for(const [length,ks] of groups)if(ks.length%2===1&&!ks.some(k=>homes[k].some(a=>img[a]===a)))lacking.push({length,count:ks.length,words:ks.map(k=>words[k].word)});
      if(lacking.length)diagnostics.push({type:'symmetry_unpairable',symmetry:sym.kind,lengths:lacking,words:lacking.flatMap(g=>g.words),relax,
        message:'Exact symmetry needs a partner of the same length for every word. No partner for: '+lacking.map(g=>g.length+' squares ('+g.words.join(', ')+')').join('; ')+'.'});
      else{
        for(let changed=true;changed;){
          changed=false;
          words.forEach((e,k)=>{
            const keep=homes[k].filter(a=>img[a]===a||img[a]>=0&&words.some((o,j)=>j!==k&&o.length===e.length&&homes[j].includes(img[a])));
            if(keep.length!==homes[k].length){homes[k]=keep;changed=true;}
          });
        }
        const alone=words.filter((e,k)=>!homes[k].length);
        if(alone.length)diagnostics.push({type:'symmetry_unpairable',symmetry:sym.kind,lengths:[],words:alone.map(e=>e.word),relax,
          message:'Exact symmetry leaves no place for '+alone.map(e=>e.word).join(', ')+': no answer it may use has a partner another required word may use.'});
      }
    }
    return {sym,homes,tokens,diagnostics};
  }

  prove(layout) {layout.proven=true;layout.finished=true;layout.outcome='impossible: '+layout.placed.diagnostics[0].message;}

  // Hard rules between the placed words, checked on a whole arrangement (slotOf[k] is word k's answer).
  violations(layout,placed,slotOf,rules) {
    const out=[],slots=layout.slots,n=slotOf.length,key=a=>slots[a].cells[0]*2+slots[a].direction;
    if(new Set(slotOf).size!==n)out.push('same-answer');
    const owner=new Map();
    slotOf.forEach((a,k)=>{
      const t=placed.tokens[k].get(a);
      slots[a].cells.forEach((i,p)=>{
        if(owner.has(i)){if(rules.avoid)out.push('intersection:'+i);else if(t&&owner.get(i)!==t[p])out.push('letters-disagree:'+i);}
        else owner.set(i,t?t[p]:null);
      });
    });
    if(rules.order)for(let k=1;k<n;k++)if(key(slotOf[k-1])>=key(slotOf[k]))out.push('order:'+k);
    const revealer=this.words.findIndex(e=>e.revealer);
    if(rules.last&&revealer>=0)slotOf.forEach((a,k)=>{if(k!==revealer&&key(a)>=key(slotOf[revealer]))out.push('revealer-not-last');});
    if(rules.exact){const img=placed.sym.image;slotOf.forEach((a,k)=>{if(img[a]!==a&&!slotOf.includes(img[a]))out.push('unpaired:'+k);});}
    return out;
  }

  // Which words are paired under the grid's symmetry: a word whose answer's image holds another
  // required word, or whose answer is its own image.
  pairingOf(sym,slotOf) {
    const img=sym.image,pairs=[],self=[],unpaired=[],partner=new Array(slotOf.length).fill(null);
    slotOf.forEach((a,k)=>{
      const b=img[a];
      if(b===a){self.push(k);return;}
      const j=b>=0?slotOf.indexOf(b):-1;
      if(j>=0){partner[k]=j;if(k<j)pairs.push([k,j]);}else unpaired.push(k);
    });
    return {pairs,self,unpaired,partner,paired:slotOf.length-unpaired.length};
  }

  // Spread of the required words over the grid, 0 to 1, every part scaled by the grid diagonal D
  // so that 15 x 15 and 21 x 21 grids read alike:
  //   coverage    1 - (mean distance from each open square to the nearest required square) / (D/4)
  //   dispersion  (smallest distance between the middles of two required words) / (D/3); 1 for one word
  //   quadrants   quadrants of the grid holding a required square (the middle row and column count for both sides)
  //   balance     1 - (distance from the middle of all required squares to the middle of the grid) / (D/4)
  //   score       0.40 coverage + 0.25 dispersion + 0.20 quadrants/4 + 0.15 balance
  // A long answer covers many squares and its middle stands for it, so long entries are judged by
  // where they lie, not by their ends. The score only ranks; nothing is refused for a low one.
  spreadOf(layout,slotOf) {
    const {width,height,slots}=layout,D=Math.hypot(width-1,height-1)||1,clamp=v=>Math.max(0,Math.min(1,v));
    const fields=slotOf.map(a=>{
      let f=layout.dist.get(a);
      if(!f){
        f=new Float32Array(width*height);
        const xs=slots[a].cells.map(i=>i%width),ys=slots[a].cells.map(i=>Math.floor(i/width));
        for(const i of layout.open){const x=i%width,y=Math.floor(i/width);let best=Infinity;for(let p=0;p<xs.length;p++){const d=(xs[p]-x)*(xs[p]-x)+(ys[p]-y)*(ys[p]-y);if(d<best)best=d;}f[i]=Math.sqrt(best);}
        layout.dist.set(a,f);
      }
      return f;
    });
    let total=0;
    for(const i of layout.open){let best=Infinity;for(const f of fields)if(f[i]<best)best=f[i];total+=best;}
    const coverage=clamp(1-total/layout.open.length/(D/4));
    let least=Infinity,sum=0,pairs=0;
    for(let a=0;a<slotOf.length;a++)for(let b=a+1;b<slotOf.length;b++){
      const p=layout.centers[slotOf[a]],q=layout.centers[slotOf[b]],d=Math.hypot(p[0]-q[0],p[1]-q[1]);
      if(d<least)least=d;sum+=d;pairs++;
    }
    const dispersion=pairs?clamp(least/(D/3)):1;
    const mx=(width-1)/2,my=(height-1)/2;let mask=0,cx=0,cy=0,count=0;
    for(const a of slotOf)for(const i of slots[a].cells){
      const x=i%width,y=Math.floor(i/width);cx+=x;cy+=y;count++;
      for(const left of x<mx?[1]:x>mx?[0]:[0,1])for(const top of y<my?[1]:y>my?[0]:[0,1])mask|=1<<(left*2+top);
    }
    let quadrants=0;for(let b=0;b<4;b++)if(mask&(1<<b))quadrants++;
    const balance=clamp(1-Math.hypot(cx/count-mx,cy/count-my)/(D/4));
    const round=v=>Math.round(v*1000)/1000;
    return {score:round(0.40*coverage+0.25*dispersion+0.20*quadrants/4+0.15*balance),coverage:round(coverage),dispersion:round(dispersion),quadrants,balance:round(balance),
      meanDistance:pairs?round(sum/pairs/D):null,minDistance:pairs?round(least):null};
  }

  // One arrangement with what ranks it: pairing and spread when they are preferred, then how many
  // words its crossing answers keep.
  rate(layout,slotOf) {
    const c=this.controls,n=slotOf.length;
    let fit=0;slotOf.forEach((a,k)=>{fit+=layout.fit&&layout.fit[k]&&layout.fit[k].get(a)||0;});fit/=n;
    const paired=c.symmetric==='prefer'?this.pairingOf(layout.placed.sym,slotOf).paired:0;
    const spread=c.spread==='prefer'?this.spreadOf(layout,slotOf).score:0;
    return {key:slotOf.join(','),slots:slotOf,fit,rank:10*paired/n+3*spread+fit,tried:false,outcome:null};
  }

  // Every way to put all the words into the grid under the hard rules: different answers, equal
  // letters where two words cross, and whichever of the optional rules is on. Yields null to give
  // up the turn and an array (word index -> answer index) per arrangement; returns whether the
  // enumeration was complete. The word with the fewest homes still open goes next, each home best first.
  *arrange(layout,placed,rules,opts) {
    const words=this.words,n=words.length,slots=layout.slots,img=placed.sym.image,homes=placed.homes,tokens=placed.tokens;
    const order=words.map((_,k)=>k).sort((a,b)=>homes[a].length-homes[b].length||words[b].length-words[a].length||a-b);
    const slotOf=new Array(n).fill(-1),owner=new Map(),letters=new Map();
    const keyOf=a=>slots[a].cells[0]*2+slots[a].direction,revealer=words.findIndex(e=>e.revealer);
    const prefer=opts.guide!==false?this.controls:{symmetric:'off',spread:'off'},D=Math.hypot(layout.width-1,layout.height-1)||1;
    let nodes=0,found=0,stopped=false;
    const fits=(k,a)=>{
      if(owner.has(a))return false;
      const t=tokens[k].get(a),cells=slots[a].cells;
      for(let p=0;p<cells.length;p++){const have=letters.get(cells[p]);if(have!==undefined&&(rules.avoid||have[0]!==t[p]))return false;}
      if(rules.order||rules.last){
        const key=keyOf(a);
        for(let j=0;j<n;j++){
          const b=slotOf[j];if(b<0)continue;const other=keyOf(b);
          if(rules.order&&(j<k?other>=key:other<=key))return false;
          if(rules.last&&revealer>=0&&(k===revealer&&other>=key||j===revealer&&other<=key))return false;
        }
      }
      return true;
    };
    const put=(k,a)=>{slotOf[k]=a;owner.set(a,k);const t=tokens[k].get(a);slots[a].cells.forEach((i,p)=>{const have=letters.get(i);if(have)have[1]++;else letters.set(i,[t[p],1]);});};
    const take=(k,a)=>{slotOf[k]=-1;owner.delete(a);for(const i of slots[a].cells){const have=letters.get(i);if(--have[1]===0)letters.delete(i);}};
    const guide=(k,a)=>{
      let g=layout.fit&&layout.fit[k]&&layout.fit[k].get(a)||0;
      if(prefer.symmetric==='prefer'&&!rules.exact){const b=img[a];g+=b===a?1:b<0?0:owner.has(b)?1.2:words.some((o,j)=>j!==k&&slotOf[j]<0&&homes[j].includes(b))?0.6:0;}
      if(prefer.spread==='prefer'&&owner.size){let least=Infinity;const p=layout.centers[a];for(const b of owner.keys()){const q=layout.centers[b],d=Math.hypot(p[0]-q[0],p[1]-q[1]);if(d<least)least=d;}g+=3*Math.min(1,least/(D/3));}
      if(opts.jitter)g+=opts.random()*opts.jitter;
      return g;
    };
    const tick=n>12?7:63;
    const rec=function*(){
      if(stopped)return;
      if((++nodes&tick)===0)yield null;
      if(nodes>opts.nodes){stopped=true;return;}
      // The next word is the one with the fewest homes still open to it (ties: fewest homes at the
      // start, then longest), and a word left with none ends the branch at once.
      let k=-1,options=null;
      for(const j of order){
        if(slotOf[j]>=0)continue;
        const open=homes[j].filter(a=>fits(j,a));
        if(!open.length)return;
        if(!options||open.length<options.length){k=j;options=open;if(open.length===1)break;}
      }
      if(k<0){found++;yield slotOf.slice();if(found>=opts.found)stopped=true;return;}
      if(options.length>1){const g=new Map(options.map(a=>[a,guide(k,a)]));options.sort((x,y)=>g.get(y)-g.get(x)||x-y);}
      for(const a of options){
        put(k,a);
        const b=img[a];
        if(rules.exact&&b!==a){
          // The image must hold another required word: try each word not yet placed that can go there.
          if(b>=0&&!owner.has(b))for(let j=0;j<n&&!stopped;j++){
            if(slotOf[j]>=0||!homes[j].includes(b)||!fits(j,b))continue;
            put(j,b);yield* rec();take(j,b);
          }
        }else yield* rec();
        take(k,a);
        if(stopped)return;
      }
    };
    yield* rec();
    return {complete:!stopped,nodes,found};
  }

  // First visit to a layout: drop homes that leave a crossing answer without a word, value the
  // rest by how many words their crossings keep, then collect arrangements, best ranked first.
  *score(layout) {
    layout.scored=true;
    const placed=layout.placed,words=this.words,slots=layout.slots,cells=layout.cells;
    const through=new Map();
    for(const s of slots)for(const i of s.cells){if(!through.has(i))through.set(i,[]);through.get(i).push(s.index);}
    // A crossing answer with no word in the list may still be another required word: a custom
    // one, or one with a rebus square (which the letter count of the pattern cannot see).
    const customs=words.filter(e=>e.custom&&!e.rebus),rebus=words.filter(e=>e.rebus);
    layout.fit=[];
    for(let k=0;k<words.length;k++){
      const e=words[k],fit=new Map(),keep=[];
      for(const a of placed.homes[k]){
        const t=placed.tokens[k].get(a),s=slots[a];let promise=0,crossings=0,dead=false;
        for(let p=0;p<s.cells.length&&!dead;p++){
          const i=s.cells[p];if(cells[i]!==' ')continue;
          const b=through.get(i).find(x=>x!==a);if(b===undefined)continue;
          const pattern=slots[b].cells.map(j=>j===i?t[p]:cells[j]).join('');
          const count=WordDB.numMatches(pattern.length,WordDB.matchingBitmap(pattern));
          if(count===0&&!customs.some(o=>o!==e&&o.word.length===pattern.length&&Array.from(pattern).every((ch,q)=>ch===' '||ch===o.word[q]))
            &&!rebus.some(o=>o!==e&&o.tokens.length===slots[b].cells.length))dead=true;
          promise+=Math.log2(1+count);crossings++;
        }
        if(dead)continue;
        keep.push(a);fit.set(a,crossings?Math.min(1,promise/(crossings*14)):1);
      }
      layout.fit.push(fit);
      if(keep.length!==placed.homes[k].length)placed.homes[k]=keep;
      yield null;
    }
    const none=words.filter((e,k)=>!placed.homes[k].length);
    if(none.length){
      for(const e of none)placed.diagnostics.push({type:'required_no_slot',word:e.word,because:'crossings',message:e.word+' leaves a crossing answer without a word wherever it goes.'});
      this.prove(layout);return;
    }
    const many=this.layouts.length>8;
    const caps=many?{nodes:4000,found:80,passes:3,passNodes:800,passFound:6}:{nodes:20000,found:600,passes:16,passNodes:2500,passFound:12};
    const seen=new Map(),add=slotOf=>{const key=slotOf.join(',');if(!seen.has(key))seen.set(key,this.rate(layout,slotOf));};
    let nodes=0,r;
    const first=this.arrange(layout,placed,this.rules,{jitter:0,nodes:caps.nodes,found:caps.found});
    while(!(r=first.next()).done){if(r.value)add(r.value);else yield null;}
    layout.complete=r.value.complete;nodes+=r.value.nodes;
    // A bounded first pass sees only the neighbours of one arrangement: sample others with chance in the order.
    if(!layout.complete)for(let pass=0;pass<caps.passes;pass++){
      const next=this.arrange(layout,placed,this.rules,{jitter:1.5,random:this.random,nodes:caps.passNodes,found:caps.passFound});
      while(!(r=next.next()).done){if(r.value)add(r.value);else yield null;}
      nodes+=r.value.nodes;
    }
    layout.queue=Array.from(seen.values()).sort((a,b)=>b.rank-a.rank||(a.key<b.key?-1:a.key>b.key?1:0));
    layout.best=layout.queue.length?layout.queue[0].rank:-1;
    this.tried.arrangements+=layout.queue.length;this.tried.nodes+=nodes;
    if(layout.complete&&!layout.queue.length){
      placed.diagnostics.push({type:'no_arrangement',message:'The required words cannot all be placed together under these limits. Every arrangement breaks one of them.'});
      this.prove(layout);
    }
  }

  // The next thing to try on a layout, or null when nothing is left.
  pick(layout) {
    const untried=layout.queue.some(item=>!item.tried);
    // A free attempt lets the solver choose the homes. With only a few arrangements, all of them
    // known, each is tried pinned instead: the quick pass refutes a bad one at once, where a free
    // attempt would search for a while before it could prove anything.
    const few=layout.complete&&layout.queue.length<=12;
    if(this.freeAllowed&&!layout.freeTried&&!few&&(this.plain||!layout.results&&(layout.pinnedFailed>=3||!untried)))return {free:true};
    let best=null,bestScore=-Infinity;
    for(const item of layout.queue){
      if(item.tried)continue;
      // Move away from the placements already returned for this layout.
      let same=0;
      for(const kept of layout.kept){let n=0;for(let k=0;k<kept.length;k++)if(kept[k]===item.slots[k])n++;same=Math.max(same,n/kept.length);}
      const score=item.rank-2*same;
      if(score>bestScore){best=item;bestScore=score;}
    }
    if(best)return {item:best};
    // Everything placed differently has been tried: another fill of a placement that worked.
    if(layout.results&&layout.refills<2*this.maxResults&&layout.refillMisses<4){
      const keys=layout.kept.map(k=>k.join(',')),item=layout.queue.find(x=>keys.includes(x.key));
      if(item){layout.refills++;return {item,refill:true};}
    }
    return null;
  }

  // The request's cells with the required words' rebus squares written in (all letters when asked).
  cellsFor(layout,slotOf,all) {
    const cells=layout.cells.slice();
    slotOf.forEach((a,k)=>{const t=layout.placed.tokens[k].get(a);layout.slots[a].cells.forEach((i,p)=>{if(all||t[p].length>1)cells[i]=t[p];});});
    return cells;
  }

  // One fill attempt through the ordinary solver 2 request: pinned (each word in one answer) or
  // free (each word anywhere among its homes). It ends with a checked fill, a proof, or its allowance.
  *run(layout,attempt) {
    const words=this.words,placed=layout.placed,began=Date.now();
    if(attempt.item&&!attempt.plan&&!attempt.refill){
      // A placement the quick pass refutes costs no fill attempt.
      const ok=yield* this.feasible(layout,this.cellsFor(layout,attempt.item.slots,true));
      if(!ok){
        attempt.item.tried=true;attempt.item.outcome='impossible';this.tried.refuted++;layout.impossible++;layout.pinnedFailed++;
        this.log.push({attempt:this.tried.attempts+this.tried.refuted,layoutId:layout.id,kind:'pinned',outcome:'refuted',ms:Date.now()-began,
          answers:attempt.item.slots.map(a=>layout.slots[a].number+(layout.slots[a].direction===0?'A':'D'))});
        if(!layout.results&&!layout.proven)layout.outcome='no fill for the placements tried';
        return;
      }
    }
    const cells=attempt.item?this.cellsFor(layout,attempt.item.slots,false):layout.cells.slice();
    const required=words.map((e,k)=>({word:e.word,slots:attempt.item?[attempt.item.slots[k]]:placed.homes[k].slice()}));
    if(attempt.item)attempt.item.tried=true;else layout.freeTried=true;
    const number=this.tried.attempts+this.tried.refuted+1;
    // Starting the solver is the longest single piece of work here, so it begins on a fresh step.
    if(Date.now()-this.sliceBegan>2)yield 'pause';
    let snap=start({revision:this.revision,solver:2,width:layout.width,height:layout.height,cells,required,
      minScore:this.args.minScore===undefined?50:this.args.minScore,banned:this.args.banned||[],familiarOnly:this.args.familiarOnly===true,profile:this.args.profile,
      ...(this.args.advanced===true?{advanced:true}:{}),...(this.args.ratings?{ratings:this.args.ratings}:{}),seed:this.seed*1000+number,
      policy:{...(this.args.policy||{pangram:'off',duplication:'off'}),intensity:'quick',budgetMs:this.perAttemptMs}},true);
    const owner=current;
    this.active={layout,attempt,started:began};
    const searched=snap.searching||!!snap.solution;
    if(searched){this.tried.attempts++;layout.attempts++;if(attempt.free)this.tried.free++;else this.tried.pinned++;}
    let outcome=null;
    for(;;){
      const out=Date.now()-began>=this.perAttemptMs||Date.now()-this.started>=this.budgetMs;
      if(snap.state==='impossible'&&!snap.solution){outcome='impossible';break;}
      if(snap.solution&&(!snap.searching||out||!(snap.policy&&!snap.policy.qualifies))){outcome=this.accept(layout,attempt,snap,cells,number);break;}
      if(!snap.solution&&(!snap.searching||out)){outcome='unresolved';break;}
      yield null;
      // Another request took the solver: this search is over.
      if(current!==owner){this.state='cancelled';this.reason='displaced';this.active=null;return;}
      snap=step({revision:this.revision,budgetMs:Math.max(1,Math.min(18,this.sliceEnd-Date.now()))});
    }
    runner=null;this.active=null;
    if(outcome==='impossible'){
      if(searched)this.tried.provenImpossible++;else this.tried.refuted++;
      if(attempt.free){
        // The solver had every home to choose from, so its proof covers the whole layout.
        for(const d of (snap.diagnostics||[]).slice(0,3))placed.diagnostics.push({...d,solver:true});
        if(!placed.diagnostics.length)placed.diagnostics.push({type:'exhaustive_contradiction',solver:true,message:'No fill of this grid holds every required word with the selected word list.'});
        this.prove(layout);
      }else{layout.impossible++;layout.pinnedFailed++;}
    }else if(outcome==='unresolved'){this.tried.unresolved++;layout.unresolved++;if(!attempt.free)layout.pinnedFailed++;}
    if(attempt.item&&!attempt.refill)attempt.item.outcome=outcome;
    if(attempt.refill)layout.refillMisses=outcome==='filled'?0:layout.refillMisses+1;
    this.log.push({attempt:number,layoutId:layout.id,kind:attempt.free?'free':attempt.plan?'plan':attempt.refill?'refill':'pinned',outcome,ms:Date.now()-began,
      ...(attempt.item?{answers:attempt.item.slots.map(a=>layout.slots[a].number+(layout.slots[a].direction===0?'A':'D'))}:{})});
    if(this.log.length>200)this.log.splice(0,this.log.length-200);
    if(!layout.results&&!layout.proven)layout.outcome=outcome==='unresolved'?'no fill within the allowance':outcome==='impossible'?'no fill for the placements tried':layout.outcome;
  }

  // Check one fill again, independently of the search that made it, and keep it as a result.
  accept(layout,attempt,snap,cells,number) {
    const placed=layout.placed,words=this.words,slots=layout.slots,sol=snap.solution,c=this.controls,problems=[];
    if(!snap.validation||!snap.validation.valid)problems.push('validation');
    for(let i=0;i<layout.cells.length;i++){
      const lock=layout.cells[i];
      if((lock==='.')!==(sol[i]==='.'))problems.push('block:'+i);
      else if(lock!=='.'&&lock!==' '&&sol[i]!==lock)problems.push('lock:'+i);
    }
    const slotOf=words.map((e,k)=>{
      const a=attempt.item?attempt.item.slots[k]:placed.homes[k].find(h=>slots[h].cells.map(i=>sol[i]).join('')===e.word);
      if(a===undefined){problems.push('missing:'+e.word);return -1;}
      const t=placed.tokens[k].get(a);
      if(!t||!placed.homes[k].includes(a)||!slots[a].cells.every((i,p)=>sol[i]===t[p]))problems.push('misplaced:'+e.word);
      return a;
    });
    if(!problems.length)problems.push(...this.violations(layout,placed,slotOf,this.rules));
    if(problems.length){
      this.tried.discarded++;
      if(!this.notes)this.notes=[];
      if(this.notes.length<5)this.notes.push({type:'invalid_result',message:'A fill failed the required-word check and was discarded.',details:problems.slice(0,6)});
      return 'discarded';
    }
    // The same fill again, or one too close to a kept fill of the same placement, is not another result.
    const required=new Set(slotOf.flatMap(a=>slots[a].cells)),free=layout.open.filter(i=>layout.cells[i]===' '&&!required.has(i));
    for(const r of this.results){
      if(r.layoutId!==layout.id)continue;
      let differ=0;for(const i of free)if(r.solution[i]!==sol[i])differ++;
      const samePlace=r.placements.every((p,k)=>p.slot===slotOf[k]);
      if(samePlace&&differ<Math.max(1,Math.ceil(free.length*0.1))){this.tried.duplicates++;return 'duplicate';}
    }
    const report=snap.policy||null,qualifies=report?report.qualifies===true:true,unmet=[];
    if(report&&!qualifies){
      if(report.pangram.missing.length&&this.policy&&this.policy.pangram==='require')unmet.push({criterion:'pangram',missing:report.pangram.missing.slice()});
      if(report.duplication.strictConflicts&&this.policy&&this.policy.duplication==='require')unmet.push({criterion:'repeats',count:report.duplication.strictConflicts,keys:report.duplication.strict.map(f=>f.key)});
    }
    const pairing=this.pairingOf(placed.sym,slotOf),spread=this.spreadOf(layout,slotOf),n=words.length;
    const seenCells=new Set();let intersections=0;
    for(const a of slotOf)for(const i of slots[a].cells){if(seenCells.has(i))intersections++;else seenCells.add(i);}
    const index=k=>words[k].index;
    const placements=slotOf.map((a,k)=>({index:index(k),word:words[k].word,text:words[k].text,slot:a,number:slots[a].number,direction:slots[a].direction,cells:slots[a].cells.slice(),
      cellTokens:placed.tokens[k].get(a).slice(),revealer:words[k].revealer,custom:!!words[k].custom,
      paired:!pairing.unpaired.includes(k),pairedWith:pairing.partner[k]===null?null:index(pairing.partner[k]),selfSymmetric:pairing.self.includes(k)}));
    const quality={averageValue:report?report.averageValue:null,valueKind:report?report.valueKind:null,weakAnswers:report?report.weakAnswers.length:null,objective:report?report.objective:null,
      averageWordScore:snap.validation.averageWordScore,minWordScore:snap.validation.minWordScore};
    const base=quality.averageValue===null?snap.validation.averageWordScore||0:quality.averageValue;
    const score=Math.round((base+(c.symmetric==='prefer'?100*pairing.paired/n:0)+(c.spread==='prefer'?100*spread.score:0))*10)/10;
    this.results.push({id:'r'+(++this.serial),attempt:number,layoutId:layout.id,name:layout.name,width:layout.width,height:layout.height,
      ...(layout.generated?{generated:true,rows:layout.rows}:{}),cells:cells.slice(),solution:sol.slice(),validation:snap.validation,policy:report,
      qualifies,provisional:!qualifies,unmet,placements,
      pairing:{symmetry:placed.sym.kind,gridSymmetric:placed.sym.grid,pairs:pairing.pairs.map(p=>p.map(index)),selfSymmetric:pairing.self.map(index),unpaired:pairing.unpaired.map(index),pairedWords:pairing.paired,words:n},
      spread,intersections,quality,score,kind:attempt.free?'free':attempt.plan?'plan':attempt.refill?'refill':'pinned',verified:true});
    const rank=r=>r.policy?[r.policy.rankMissing,r.policy.rankStrict]:[0,0];
    this.results.sort((a,b)=>Number(b.qualifies)-Number(a.qualifies)||rank(a)[0]-rank(b)[0]||rank(a)[1]-rank(b)[1]||b.score-a.score||a.attempt-b.attempt);
    this.tried.filled++;layout.results++;layout.kept.push(slotOf);layout.outcome='filled';
    // A placement the solver chose itself is not tried again as a pinned placement.
    if(attempt.free){const key=slotOf.join(','),item=layout.queue.find(x=>x.key===key);if(item){item.tried=true;item.outcome='filled';}}
    return 'filled';
  }

  over() {return Date.now()-this.started>=this.budgetMs||this.tried.attempts>=this.maxAttempts;}

  // The quick solver pass on a grid with every required letter in place: the root propagation,
  // then the area proof on the ten answers with the fewest words left. False is a proof that the
  // grid has no fill; true proves nothing. Generated layouts and pinned placements go through it.
  *feasible(layout,cells) {
    if(Date.now()-this.sliceBegan>2)yield 'pause';
    const slots=slotsFor(layout.width,layout.height,cells);
    const search=new Fill2.FillSearch(lexiconForProfile(),layout.width,layout.height,cells,slots,{random:seededRandom(this.seed)});
    if(!search.prepareRoot())return false;
    yield null;
    const area=slots.map(s=>s.index).filter(a=>!search.fixed[a]).sort((x,y)=>search.cnt[x]-search.cnt[y]||x-y).slice(0,10);
    search.startRegion(area);
    const until=Date.now()+this.feasibleMs;
    while(!search.regionDone&&Date.now()<until){search.stepRegion(Math.max(1,Math.min(10,this.sliceEnd-Date.now())));yield null;}
    return !(search.regionDone&&search.regionProof);
  }

  // Two generated layouts are variations of one when the required words stand in the same squares
  // and the black squares hardly differ.
  similar(layout,slotOf) {
    const mark=l=>l.planSlots.flatMap(a=>l.slots[a].cells).sort((a,b)=>a-b).join(',');
    layout.planSlots=slotOf;const mine=mark(layout),limit=Math.max(8,Math.round(layout.cells.length*0.04));
    return this.layouts.some(other=>{
      if(other===layout||!other.tried||mark(other)!==mine)return false;
      let differ=0;for(let i=0;i<layout.cells.length;i++)if((layout.cells[i]==='.')!==(other.cells[i]==='.'))differ++;
      return differ<limit;
    });
  }

  *generateWork() {
    const gen=this.generator;
    while(this.results.length<this.maxResults&&!this.over()&&!gen.done){
      const building=gen.attempt();let r;
      while(!(r=building.next()).done)yield null;
      // The end of one try and the start of the next (or the work on a new layout) are separate
      // pieces of work: one of the generator's pieces alone can use a whole step at 21 x 21.
      yield null;
      if(!r.value)continue;
      const layout=this.makeLayout(r.value,this.layouts.length);this.layouts.push(layout);
      if(layout.invalid)continue;
      layout.placed=this.place(layout,this.controls);
      if(layout.placed.diagnostics.length){layout.finished=true;layout.outcome='rejected: '+layout.placed.diagnostics[0].message;continue;}
      const slotOf=this.words.map((e,k)=>layout.placed.homes[k][0]);
      const broken=this.violations(layout,layout.placed,slotOf,this.rules);
      if(broken.length){layout.finished=true;layout.outcome='rejected: breaks a placement rule ('+broken[0]+')';continue;}
      if(this.similar(layout,slotOf)){layout.finished=true;this.similarRejected++;layout.outcome='rejected: a variation of an earlier layout';continue;}
      const ok=yield* this.feasible(layout,this.cellsFor(layout,slotOf,true));
      if(!ok){layout.finished=true;this.unfillable++;layout.outcome='rejected: no fill exists (quick proof)';continue;}
      layout.tried=true;layout.scored=true;layout.complete=true;layout.fit=null;
      const item=this.rate(layout,slotOf);layout.queue=[item];
      yield* this.run(layout,{item,plan:true});
      if(this.state!=='searching')return;
      layout.finished=true;
    }
  }

  *work() {
    if(this.generator){yield* this.generateWork();return;}
    const usable=this.layouts.filter(l=>!l.invalid);
    // Value the layouts first (within a quarter of the allowance); with a preference on, the
    // layouts whose best arrangement ranks highest are tried first.
    for(const layout of usable){
      if(layout.proven)continue;
      if(Date.now()-this.started>this.budgetMs/4)break;
      yield* this.score(layout);
    }
    const order=this.plain?usable:usable.slice().sort((a,b)=>Number(b.scored)-Number(a.scored)||(b.best||0)-(a.best||0));
    for(let going=true;going;){
      going=false;
      for(const layout of order){
        if(this.results.length>=this.maxResults||this.over()){going=false;break;}
        if(layout.proven||layout.finished)continue;
        if(!layout.scored){yield* this.score(layout);if(layout.proven)continue;}
        const attempt=this.pick(layout);
        if(!attempt){this.close(layout);continue;}
        going=true;
        yield* this.run(layout,attempt);
        if(this.state!=='searching')return;
      }
    }
    if(!this.results.length)yield* this.relax();
  }

  // Nothing is left to try on a layout. When every arrangement was listed and each one was
  // refuted by the solver, the layout is proved impossible.
  close(layout) {
    layout.finished=true;
    if(layout.complete&&layout.queue.length&&layout.impossible===layout.queue.length&&!layout.results){
      layout.placed.diagnostics.push({type:'every_arrangement_impossible',arrangements:layout.queue.length,
        message:layout.queue.length===1?'The only way to place the required words in this grid cannot be filled with the selected word list.'
          :'None of the '+layout.queue.length+' ways to place the required words in this grid can be filled with the selected word list.'});
      this.prove(layout);
    }
  }

  // Which optional limit stood in the way: count arrangements again with one limit lifted at a
  // time. `determined` is true when the limits as given allow no arrangement and the lifted limit
  // allows some; otherwise the entry only says more arrangements would be open.
  *relax() {
    const c=this.controls,variants=[];
    if(c.symmetric==='exact')variants.push({constraint:'symmetric',to:'prefer',controls:{...c,symmetric:'prefer'},rules:{...this.rules,exact:false}});
    if(c.avoidIntersections)variants.push({constraint:'avoidIntersections',to:false,controls:{...c,avoidIntersections:false},rules:{...this.rules,avoid:false}});
    if(c.preserveOrder)variants.push({constraint:'preserveOrder',to:false,controls:{...c,preserveOrder:false},rules:{...this.rules,order:false}});
    if(c.revealerPosition!=='any'&&this.words.some(e=>e.revealer))variants.push({constraint:'revealerPosition',to:'any',controls:{...c,revealerPosition:'any'},rules:{...this.rules,last:false}});
    if(c.direction!=='either')variants.push({constraint:'direction',to:'either',controls:{...c,direction:'either'},rules:this.rules});
    if(this.words.some(e=>e.direction!==null))variants.push({constraint:'wordDirection',to:'either',controls:{...c,dropDirections:true},rules:this.rules});
    if(this.words.some(e=>e.pin||e.slots))variants.push({constraint:'pins',to:'none',controls:{...c,dropPins:true},rules:this.rules});
    const layouts=this.layouts.filter(l=>!l.invalid&&l.placed).slice(0,12);
    // Arrangements under some limits, counted within a small bound. `whole` is false when the
    // count stopped at the bound before every arrangement was seen: a zero then proves nothing.
    const count=function*(planner,layout,placed,rules){
      if(placed.diagnostics.length)return {n:0,whole:true};
      let n=0,r;const g=planner.arrange(layout,placed,rules,{jitter:0,nodes:3000,found:20,guide:false});
      while(!(r=g.next()).done){if(r.value)n++;else yield null;}
      return {n,whole:r.value.complete};
    };
    for(const v of variants){
      let total=0,base=0,helped=0,none=true;
      for(const layout of layouts){
        const had=yield* count(this,layout,this.place(layout,c),this.rules);
        const now=yield* count(this,layout,this.place(layout,v.controls),v.rules);
        total+=now.n;base+=had.n;if(!had.n&&now.n)helped++;
        if(had.n||!had.whole)none=false;
      }
      if(total>base)this.relaxations.push({constraint:v.constraint,to:v.to,arrangements:total,baseline:base,layouts:helped,determined:none});
    }
  }

  finish() {
    this.active=null;this.worker=null;this.ended=Date.now();
    if(this.state!=='searching')return;
    runner=null;
    const usable=this.layouts.filter(l=>!l.invalid);
    if(this.results.length){
      this.state='complete';
      this.reason=this.results.length>=this.maxResults?'enough_results':!this.generator&&usable.every(l=>l.proven||l.finished)?'all_tried':'allowance';
      return;
    }
    if(!this.generator&&usable.every(l=>l.proven)){
      this.state='impossible';this.reason='proof';
      this.diagnostics=usable.flatMap(l=>l.placed.diagnostics.map(d=>usable.length>1?{...d,layoutId:l.id}:d)).slice(0,40);
      this.proof={type:this.diagnostics[0].type,layouts:usable.length};
      return;
    }
    this.state='budget_exhausted';
    this.reason=!this.generator&&usable.every(l=>l.proven||l.finished)?'all_tried':this.tried.attempts>=this.maxAttempts?'attempts':'time';
    const t=this.tried;
    this.diagnostics=[{type:'budget_exhausted',attempts:t.attempts,unresolved:t.unresolved,provenImpossible:t.provenImpossible+t.refuted,elapsedMs:this.ended-this.started,
      message:this.generator?'No new layout with a checked fill was found within the allowance ('+this.generator.made+' layouts built from '+this.generator.tries+' tries). This does not prove that none exists.'
        :'No fill holding every required word was found within the allowance ('+t.attempts+' fill attempts). This does not prove that none exists.'}]
      .concat(usable.filter(l=>l.proven).flatMap(l=>l.placed.diagnostics.map(d=>({...d,layoutId:l.id}))).slice(0,20));
  }

  step(args={}) {
    const light=args.full!==true;
    if(args.revision!==undefined&&Number(args.revision)!==this.revision)return this.snapshot({stale:true},light);
    if(this.state!=='searching')return this.snapshot();
    const budget=Math.max(1,Math.min(50,Number(args.budgetMs)||18)),began=Date.now(),end=began+budget;this.sliceBegan=began;this.sliceEnd=end;
    do{
      const r=this.worker.next();
      if(r.done){this.finish();break;}
      // The next piece of work is a long one (a solver start): it gets a step of its own.
      if(r.value==='pause')break;
    }while(this.state==='searching'&&Date.now()<end);
    return this.snapshot({},light);
  }

  cancel() {
    if(this.state==='searching'){runner=null;this.active=null;this.worker=null;this.state='cancelled';this.reason='cancelled';this.ended=Date.now();}
    return this.snapshot();
  }

  layoutSummary(l) {
    return {id:l.id,name:l.name,width:l.width,height:l.height,symmetry:l.placed?{kind:l.placed.sym.kind,grid:l.placed.sym.grid,all:l.placed.sym.all}:null,
      outcome:l.outcome||(l.scored?'searching':'waiting'),arrangements:l.scored?l.queue.length:null,arrangementsComplete:l.scored?l.complete:null,
      attempts:l.attempts,results:l.results,proven:l.proven,...(l.proven||l.invalid?{diagnostics:l.invalid||l.placed.diagnostics}:{}),
      ...(l.generated?{generated:true,rows:l.rows}:{})};
  }

  common() {
    const single=this.scope==='current'&&this.layouts.length===1&&this.layouts[0].placed?this.layouts[0].placed:null;
    return {scope:this.scope,controls:{...this.controls},maxWords:REQUIRED_MAX_WORDS,maxWordsReason:REQUIRED_MAX_WORDS_REASON,
      entries:this.entries.map((e,k)=>requiredRecord(e,single&&e.valid?{homes:single.homes[k].length}:{})),
      layouts:this.layouts.slice(0,400).map(l=>this.layoutSummary(l))};
  }

  // The answer of requiredCheck: the list read against the grid, and what is already proved.
  report() {
    const usable=this.layouts.filter(l=>!l.invalid);
    const proved=this.state==='searching'&&this.scope!=='generate'&&usable.every(l=>l.proven);
    const state=this.state!=='searching'?this.state:proved?'impossible':'ready';
    return {ok:true,mode:'requiredCheck',state,valid:this.state==='searching',...this.common(),
      diagnostics:this.state!=='searching'?this.diagnostics:proved?usable.flatMap(l=>l.placed.diagnostics.map(d=>usable.length>1?{...d,layoutId:l.id}:d)).slice(0,40):[]};
  }

  // light: the answer of a step while the search is still running. It leaves out what does not
  // change from step to step or is only wanted at the end (entries, layouts, the attempt log).
  snapshot(extra={},light=false) {
    const searching=this.state==='searching';
    return {ok:true,mode:'required',revision:this.revision,state:this.state,searching,elapsedMs:(this.ended||Date.now())-this.started,
      ...(light&&searching?{scope:this.scope,layoutCount:this.layouts.length}:{...this.common(),attemptLog:this.log.slice(-40)}),
      maxResults:this.maxResults,budgetMs:this.budgetMs||null,perAttemptMs:this.perAttemptMs||null,maxAttempts:this.maxAttempts||null,
      tried:{...this.tried},results:this.results,qualifying:this.results.filter(r=>r.qualifies).length,diagnostics:this.diagnostics,notes:this.notes||[],relaxations:this.relaxations,proof:this.proof,reason:this.reason,
      ...(this.generator?{generation:{layouts:this.generator.made,tries:this.generator.tries,rejected:this.generator.rejected,wordRange:this.generator.range,
        unfillable:this.unfillable,similar:this.similarRejected}}:{}),
      ranking:'Checked fills found so far. A fill that meets the fill requirements ranks first, then fewer missing letters and repeats, then quality with the placement preferences. Not a claim of a global optimum.',...extra};
  }
}

function requiredCheck(args) {
  return new RequiredPlanner(args,true).report();
}
