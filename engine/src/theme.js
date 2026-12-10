// Theme placement enumerates real slot assignments and checks each complete fill.
// It ranks the verified placements it finds, not all mathematically possible grids.
class ThemePlanner {
  constructor(args) {
    if(!allWords.size)throw Error('Load the dictionary first.');
    const minScore=args.minScore===undefined?50:Number(args.minScore);
    if(!Number.isFinite(minScore)||minScore<0||minScore>100)throw Error('Invalid minimum score.');
    this.args=args;this.revision=Number(args.revision);this.started=Date.now();
    if(!Number.isSafeInteger(this.revision)||this.revision<0)throw Error('A nonnegative revision is required.');
    this.state='searching';this.results=[];this.attempts=0;this.failedAttempts=0;this.generated=0;this.cursor=0;this.active=null;this.seen=new Set();
    this.maxResults=Math.max(1,Math.min(8,Number(args.maxResults)||3));
    this.maxAttempts=Math.max(1,Math.min(500,Number(args.maxAttempts)||80));
    this.perAttemptMs=Math.max(100,Math.min(30000,Number(args.perAttemptMs)||5000));
    this.maxTotalMs=Math.max(100,Math.min(300000,Number(args.maxTotalMs)||45000));
    this.position=args.revealerPosition||'either';
    if(!['center','bottomRight','either'].includes(this.position))throw Error('Choose center, bottomRight, or either for the revealer.');
    this.acrossOnly=args.acrossOnly!==false;this.requireThemeSymmetry=args.requireThemeSymmetry===true;
    const entries=args.themeWords||args.words;
    if(!Array.isArray(entries)||!entries.length||entries.length>12)throw Error('Enter from one to twelve theme answers.');
    this.words=entries.map((value,index)=>{
      const obj=typeof value==='string'?{answer:value}:value;
      if(!obj||typeof obj!=='object')throw Error('A theme answer must contain text.');
      let tokens=null;
      if(obj.tokens!==undefined){
        if(!Array.isArray(obj.tokens)||obj.tokens.length<3||obj.tokens.length>21)throw Error('A theme answer needs 3–21 grid cells.');
        tokens=obj.tokens.map(v=>String(v).toUpperCase());
        if(tokens.some(v=>!/^[A-Z]{1,12}$/.test(v)))throw Error('Theme rebus tokens accept 1–12 A–Z letters.');
      }
      const supplied=String(obj.answer||obj.text||'').toUpperCase().replace(/[^A-Z]/g,'');
      const answer=tokens?tokens.join(''):supplied;
      if(tokens&&supplied&&supplied!==answer)throw Error('The theme answer and rebus tokens disagree.');
      if(answer.length<3||answer.length>252)throw Error('A theme answer must contain at least three letters.');
      return {answer,tokens,revealer:obj.revealer===true,index};
    });
    if(new Set(this.words.map(w=>w.answer)).size!==this.words.length)throw Error('Theme answers must be distinct.');
    // Optional disclosure only: each placement says whether its fill meets the personal
    // requirements. The ranking below does not change.
    this.policy=args.policy?normalizePolicy(args.policy):null;
    if(this.policy&&this.policy.duplication!=='off'&&!qualityModel)throw Error('Repeated-word checks need the word-quality inputs, which have not been loaded.');
    if(this.words.filter(w=>w.revealer).length>1)throw Error('Identify only one revealer.');
    ensureProfile(args.minScore===undefined?50:Number(args.minScore),args.banned||[],profileGate(args),args.advanced===true,args.ratings||null);
    // 1.0: build new symmetric layouts around the theme instead of (not in addition to) choosing presets.
    if(args.generate===true){
      this.generator=new ThemeLayoutGenerator(args,this.words.map(w=>({answer:w.answer,tokens:w.tokens,length:w.tokens?w.tokens.length:w.answer.length,revealer:w.revealer,index:w.index})),seededRandom((Number(args.seed)||1)*7919+13),
        pattern=>WordDB.numMatches(pattern.length,WordDB.matchingBitmap(pattern)));
      this.layouts=[];this.iterators=[];return;
    }
    if(!Array.isArray(args.layouts)||!args.layouts.length||args.layouts.length>400)throw Error('Choose at least one layout, up to 400 at a time.');
    this.layouts=args.layouts.map((source,index)=>this.makeLayout(source,index));
    // Symmetric variations of known patterns: each preset's left-right mirror image (also 180° symmetric)
    // moves its slots to the other side, which matters for a bottom-right revealer.
    if(args.variations===true){
      const mirrored=this.layouts.map((l,k)=>{const n=l.width;return this.makeLayout({id:l.id+'-mirrored',name:l.name+' (mirrored)',width:n,height:l.height,
        cells:l.cells.map((_,i)=>{const c=l.cells[Math.floor(i/n)*n+(n-1-i%n)];return c==='.'?'.':' ';})},this.layouts.length+k);});
      this.layouts=this.layouts.concat(mirrored);
    }
    const uniqueLayouts=new Set();
    this.layouts=this.layouts.filter(layout=>{const key=layout.width+':'+layout.cells.join('|');if(uniqueLayouts.has(key))return false;uniqueLayouts.add(key);return true;});
    this.iterators=this.layouts.map(layout=>({layout,iterator:this.assignments(layout),done:false}));
  }
  makeLayout(source,index) {
    {
      const width=Number(source.width||source.size),height=Number(source.height||source.size||width);
      if(![15,21].includes(width)||height!==width)throw Error('Theme layouts must be 15 × 15 or 21 × 21.');
      let cells=source.cells;
      if(!cells&&Array.isArray(source.rows))cells=source.rows.flatMap(row=>String(row).split('').map(c=>c==='#'?'.':c==='.'?' ':c));
      cells=normalizeCells(cells,width,height);
      const slots=slotsFor(width,height,cells);
      if(slots.some(s=>s.cells.length<3)||!connected(width,height,cells))throw Error('A selected layout has short answers or disconnected cells.');
      let warm=source.warmSolution;
      if(!warm&&Array.isArray(source.referenceSolutionRows))warm=source.referenceSolutionRows.flatMap(row=>String(row).split('').map(c=>c==='#'?'.':c));
      const metrics=themeMetrics(width,height,cells,slots);
      return {id:String(source.id||'layout-'+index),name:String(source.name||source.id||'Layout '+(index+1)),width,height,cells,slots,warm,metrics,
        generated:source.generated===true,rows:Array.isArray(source.rows)?source.rows.slice():null,plan:Array.isArray(source.plan)?source.plan:null};
    }
  }
  allowedPosition(word,slot,layout) {
    if(this.acrossOnly&&slot.direction!==0)return false;
    if(!word.revealer)return true;
    const middle=(layout.height-1)/2;
    const rows=slot.cells.map(i=>Math.floor(i/layout.width));
    const cols=slot.cells.map(i=>i%layout.width);
    const center=slot.direction===0?rows[0]===middle:cols[0]===middle&&rows[0]<=middle&&rows.at(-1)>=middle;
    const bottomRight=Math.min(...rows)>=Math.floor(layout.height*.65)&&Math.max(...cols)>=Math.floor(layout.width*.65);
    return this.position==='center'?center:this.position==='bottomRight'?bottomRight:center||bottomRight;
  }
  tokensFor(word,slot,cells) {
    let tokens=word.tokens;
    if(tokens){if(tokens.length!==slot.cells.length)return null;}
    else {
      const widths=slot.cells.map(i=>cells[i]===' '?1:cells[i].length);
      if(widths.reduce((a,b)=>a+b,0)!==word.answer.length)return null;
      let offset=0;tokens=widths.map(n=>{const part=word.answer.slice(offset,offset+n);offset+=n;return part;});
    }
    if(slot.cells.some((i,p)=>cells[i]!==' '&&cells[i]!==tokens[p]))return null;
    return tokens;
  }
  symmetrySatisfied(placements,layout) {
    if(!this.requireThemeSymmetry)return true;
    const keys=new Set(placements.filter(p=>!p.revealer).map(p=>p.direction+':'+p.cells.join(',')));
    return placements.filter(p=>!p.revealer).every(p=>keys.has(p.direction+':'+p.cells.map(i=>layout.cells.length-1-i).reverse().join(',')));
  }
  *assignments(layout) {
    // A generated layout was built around one planned placement; that is the only one tried.
    if(layout.plan){
      let cells=layout.cells.slice();const placed=[];
      for(const item of layout.plan){
        const word=this.words.find(w=>w.index===item.index),slot=layout.slots.find(s=>s.cells.join(',')===item.cells.join(','));
        if(!word||!slot)return;
        const tokens=this.tokensFor(word,slot,cells);if(!tokens)return;
        slot.cells.forEach((i,p)=>{cells[i]=tokens[p];});
        placed.push({answer:word.answer,revealer:word.revealer,number:slot.number,direction:slot.direction,cells:slot.cells.slice(),cellTokens:tokens.slice(),inputIndex:word.index});
      }
      yield {layout,cells,placements:placed.sort((a,b)=>a.inputIndex-b.inputIndex)};
      return;
    }
    const possible=word=>layout.slots.filter(slot=>this.allowedPosition(word,slot,layout)&&(word.tokens?slot.cells.length===word.tokens.length:slot.cells.length<=word.answer.length));
    // Explicit rebus answers establish token widths before ordinary crossing themes.
    const ordered=this.words.slice().sort((a,b)=>Number(!!b.tokens)-Number(!!a.tokens)||possible(a).length-possible(b).length||Number(b.revealer)-Number(a.revealer)||a.index-b.index);
    const recurse=function*(planner,at,cells,placed,used) {
      if((planner.generated++&15)===0)yield null;
      if(at===ordered.length){
        if(planner.symmetrySatisfied(placed,layout))yield {layout,cells,placements:placed.slice().sort((a,b)=>a.inputIndex-b.inputIndex)};
        return;
      }
      const word=ordered[at];
      const options=possible(word).filter(slot=>!used.has(slot.index)).map(slot=>({slot,tokens:planner.tokensFor(word,slot,cells)})).filter(o=>o.tokens);
      // A compatible saved witness is a preference only; every resulting grid is revalidated.
      options.sort((a,b)=>{
        const match=o=>layout.warm&&o.slot.cells.every((i,p)=>layout.warm[i]===o.tokens[p])?1:0;
        return match(b)-match(a)||a.slot.number-b.slot.number||a.slot.direction-b.slot.direction;
      });
      for(const {slot,tokens} of options){
        const next=cells.slice();slot.cells.forEach((i,p)=>{next[i]=tokens[p];});
        const item={answer:word.answer,revealer:word.revealer,number:slot.number,direction:slot.direction,cells:slot.cells.slice(),cellTokens:tokens.slice(),inputIndex:word.index};
        used.add(slot.index);placed.push(item);
        yield* recurse(planner,at+1,next,placed,used);
        placed.pop();used.delete(slot.index);
      }
    };
    yield* recurse(this,0,layout.cells.slice(),[],new Set());
  }
  nextAssignment() {
    // Generated layouts arrive one at a time, so a search can be cancelled between them.
    // Building one layout is itself spread over several steps.
    if(this.generator&&(this.building||!this.generator.done)&&this.iterators.every(i=>i.done)){
      if(!this.building)this.building=this.generator.attempt();
      const r=this.building.next();if(!r.done)return null;
      this.building=null;const made=r.value;
      if(made){const layout=this.makeLayout(made,this.layouts.length);this.layouts.push(layout);this.iterators.push({layout,iterator:this.assignments(layout),done:false});}
      return null;
    }
    for(let attempts=0;attempts<this.iterators.length;attempts++){
      const item=this.iterators[this.cursor++%this.iterators.length];
      if(item.done)continue;
      const next=item.iterator.next();
      if(next.done){item.done=true;continue;}
      if(next.value)return next.value;
    }
    return null;
  }
  addResult(assignment,snap) {
    if(!snap.solution||!snap.validation||!snap.validation.valid)return;
    for(const p of assignment.placements)if(p.cells.map(i=>snap.solution[i]).join('')!==p.answer)throw Error('A verified fill lost a requested theme answer.');
    const key=assignment.layout.id+':'+assignment.placements.map(p=>p.answer+'@'+p.direction+':'+p.cells.join(',')).join('|');
    if(this.seen.has(key))return;
    this.seen.add(key);
    const allThemeKeys=new Set(assignment.placements.filter(p=>!p.revealer).map(p=>p.direction+':'+p.cells.join(',')));
    const paired=assignment.placements.filter(p=>!p.revealer&&allThemeKeys.has(p.direction+':'+p.cells.map(i=>assignment.cells.length-1-i).reverse().join(','))).length;
    const score=Math.round(100-assignment.layout.metrics.threeLetterWords*.25+(this.words.length>1?paired/this.words.length*10:0));
    // One plan per generated layout keeps the previews distinct.
    if(this.generator&&this.results.some(r=>r.layoutId===assignment.layout.id))return;
    assignment.layout.outcome='verified fill';
    this.results.push({layoutId:assignment.layout.id,name:assignment.layout.name,width:assignment.layout.width,height:assignment.layout.height,
      ...(assignment.layout.generated?{generated:true,rows:assignment.layout.rows}:{}),
      manualCells:assignment.cells.slice(),solution:snap.solution.slice(),placements:assignment.placements,
      validation:snap.validation,metrics:assignment.layout.metrics,score,verified:true,
      ...(this.policy?{policy:evaluatePolicy(snap.solution,{cells:assignment.cells,slots:slotsFor(assignment.layout.width,assignment.layout.height,assignment.cells),policy:this.policy})}:{})});
    // Presets keep the 0.4 ranking. Generated layouts rank fills that meet the requirements first.
    if(this.generator)this.results.sort((a,b)=>Number(!!(b.policy&&b.policy.qualifies))-Number(!!(a.policy&&a.policy.qualifies))||b.score-a.score||a.layoutId.localeCompare(b.layoutId));
    else this.results.sort((a,b)=>b.score-a.score||a.layoutId.localeCompare(b.layoutId));
  }
  step(args={}) {
    if(args.revision!==undefined&&Number(args.revision)!==this.revision)return this.snapshot({stale:true});
    if(this.state!=='searching')return this.snapshot();
    const budget=Math.max(1,Math.min(50,Number(args.budgetMs)||18));const end=Date.now()+budget;
    do {
      if(this.results.length>=this.maxResults||!this.active&&this.attempts>=this.maxAttempts||Date.now()-this.started>=this.maxTotalMs){this.finish();break;}
      if(!this.active){
        const assignment=this.nextAssignment();
        if(!assignment){if(this.iterators.every(i=>i.done)&&(!this.generator||this.generator.done&&!this.building))this.finish();continue;}
        this.attempts++;this.active={assignment,started:Date.now()};
        const layout=assignment.layout;
        const snap=start({revision:this.revision,width:layout.width,height:layout.height,cells:assignment.cells,warmSolution:layout.warm,
          minScore:this.args.minScore===undefined?50:this.args.minScore,banned:this.args.banned||[],familiarOnly:this.args.familiarOnly===true,profile:this.args.profile,
          ...(this.args.advanced===true?{advanced:true}:{}),...(this.args.ratings?{ratings:this.args.ratings}:{}),seed:(Number(this.args.seed)||1)+this.attempts,reroll:false,
          // Generated layouts run the requirements search too (Quick, within this attempt's allowance).
          ...(this.generator&&this.policy?{policy:{...this.args.policy,intensity:'quick',budgetMs:this.perAttemptMs}}:{})},true);
        if(snap.solution&&!this.waitForPolicy(snap)){this.addResult(assignment,snap);runner=null;this.active=null;}
        else if(!snap.searching){this.failedAttempts++;assignment.layout.outcome=this.outcomeOf(snap);this.active=null;}
      }else{
        const snap=step({revision:this.revision,budgetMs:Math.max(1,Math.min(18,end-Date.now()))});
        // Read the clock only where 0.4 did, so the frozen Standard traces (virtual clock) stay identical.
        const out=()=>Date.now()-this.active.started>=this.perAttemptMs;
        if(snap.solution&&(!this.waitForPolicy(snap)||out())){this.addResult(this.active.assignment,snap);runner=null;this.active=null;}
        else if(!snap.solution&&(!snap.searching||out())){this.failedAttempts++;this.active.assignment.layout.outcome=this.outcomeOf(snap);runner=null;this.active=null;}
      }
    }while(this.state==='searching'&&Date.now()<end);
    return this.snapshot();
  }
  outcomeOf(snap){
    const why=snap.diagnostics&&snap.diagnostics.find(d=>d.type==='no_candidates');
    return snap.searching?'no fill within the allowance':snap.state==='impossible'?(why?'no fill exists: '+why.message:'no fill exists with these theme letters and this wordlist'):'no fill found ('+snap.state+')';
  }
  // A generated layout's provisional fill waits while its requirements search is still running.
  waitForPolicy(snap){return !!(this.generator&&this.policy&&snap.searching&&snap.policy&&!snap.policy.qualifies);}
  finish(){runner=null;this.active=null;this.state=this.results.length?'complete':'no_placement_found';}
  cancel(){runner=null;this.active=null;this.state='cancelled';return this.snapshot();}
  snapshot(extra={}) {
    return {ok:true,mode:'theme',revision:this.revision,state:this.state,searching:this.state==='searching',elapsedMs:Date.now()-this.started,
      attempts:this.attempts,failedAttempts:this.failedAttempts,generatedNodes:this.generated,layoutsConsidered:this.layouts.length,
      results:this.results,requireThemeSymmetry:this.requireThemeSymmetry,
      ...(this.generator?{generation:{layouts:this.generator.made,tries:this.generator.tries,rejected:this.generator.rejected,wordRange:this.generator.range},
        // Every new layout, filled or not, so it can be inspected or reused as an empty pattern.
        generatedLayouts:this.layouts.map(l=>({id:l.id,name:l.name,width:l.width,rows:l.rows,plan:l.plan,metrics:l.metrics,outcome:l.outcome||'searching'}))}:{}),
      diagnostics:this.state==='no_placement_found'?[{type:'bounded_theme_search',message:this.generator?
        'No new layout with a verified fill was found within the allowance ('+this.generator.made+' layouts built from '+this.generator.tries+' tries). This does not prove that none exists.':
        'No verified placement was found within the selected layouts and search allowance. This does not prove that no placement exists.'}]:[],
      ranking:'Verified placements found so far; lower three-letter count and symmetric theme pairing are preferences, not a global optimum claim.',...extra};
  }
}
function themeMetrics(width,height,cells,slots=slotsFor(width,height,cells)) {
  const lengths=slots.map(s=>s.cells.length),histogram={};for(const n of lengths)histogram[n]=(histogram[n]||0)+1;
  const blocks=cells.filter(c=>c==='.').length;
  return {blocks,blackPercentage:Math.round(blocks/cells.length*1000)/10,wordCount:slots.length,minLength:Math.min(...lengths),maxLength:Math.max(...lengths),
    threeLetterWords:lengths.filter(n=>n===3).length,connected:connected(width,height,cells),symmetric:cells.every((c,i)=>(c==='.')===(cells[cells.length-1-i]==='.')),lengthHistogram:histogram};
}
