// CrossStudio 1.1 fill runner. Original project code, built on the Fill2 search.
//
// A request that asks for this runner ("solver":2) is filled in three stages:
//   construct  one whole-grid search. Locked squares are fixed, required words are placed, clear
//              repeats are excluded while words are chosen, and letters the fill still lacks are
//              favoured. The first build places no letter in advance, so the first fill arrives as
//              soon as it can. Later builds place the letters that fills kept missing first, each
//              in a square ranked by the room the grid keeps with the letter there, and place
//              fewer of them whenever a build does not finish in its share of the time;
//   repair     while a required pangram lacks letters: reopen the area around a square that can
//              hold a missing letter, put the letter there and search that area again, keeping
//              every letter the fill already has;
//   polish     reopen the area around a weak answer and search for a fill that ranks higher.
// Every fill offered is checked by validateWitness and reported by evaluatePolicy, which read the
// finished grid and nothing from the search. A stage that runs out of time proves nothing: only a
// search that ends at its root with every word tried reports that no fill exists.
const FILL_DEFAULT_MS={quick:15000,balanced:30000,best:60000,deep:180000};
// Per intensity: time for one area attempt, attempts without progress before polish stops, the
// longest polish after the requirements are met, fresh whole-grid builds a preferred (not
// required) pangram may use, and the size of one letter-repair burst (attempts without progress,
// and time) before a fresh build.
// A first build this quick (ms) makes fresh seeded builds the cheapest way to a missing letter.
const FAST_BUILD_MS=300;
// The letters with the fewest homes. A fill that lacks one of them is rebuilt with the letter
// placed first; a fill that lacks only commoner letters goes to letter repair first.
const SCARCE_LETTERS='QZJX';
// Letter repair: every REPAIR_BLOCK_EVERY-th attempt reopens a large block for REPAIR_BLOCK_TASKS
// times the time of an ordinary attempt. Measured on five hard layouts: block attempts that
// succeed do so early (13, 34, 100 and 326 ms), while 111 others ran out of 360 ms each and took
// 95% of all repair time, so a block gets twice an ordinary attempt, not six times.
const REPAIR_BLOCK_EVERY=4,REPAIR_BLOCK_TASKS=2;
// A search is not started in a step call that has worked already and has less than this left (ms).
const START_MARGIN_MS=7;
// While there is no fill on a large grid, a whole-grid search that has used this much of its own
// time (ms) is replaced by a fresh one, and each replacement gets twice as long; the search with
// no letter preference gets twice these times. First fills on 21 x 21 are heavy-tailed: the same
// layout fills in a second from one start and not in twenty from another, so starting again
// costs less than waiting. On 15 x 15 this was measured to lose fills (the slow first fills
// there come from one long search without letter preference), so those searches are left alone.
const FRESH_AFTER_MS=3000;
const FILL_LIMITS={
  quick:{taskMs:60,stall:60,polishMs:1500,rebuilds:2,repairStall:25,repairMs:1200},
  balanced:{taskMs:90,stall:220,polishMs:Infinity,rebuilds:4,repairStall:40,repairMs:2500},
  best:{taskMs:140,stall:600,polishMs:Infinity,rebuilds:8,repairStall:60,repairMs:5000},
  deep:{taskMs:250,stall:4000,polishMs:Infinity,rebuilds:1000,repairStall:120,repairMs:4000}
};
// Letters from the scarcest in crossword answers to the most common: which letter to place first
// when several are to be seeded, and which to prefer among letters missed equally often.
const SEED_ORDER='QZJXKVWFYBGHPMCUDLOTNRAISE';
let fillLexicon=null;

// The word list of the current profile as a Fill2 lexicon, rebuilt whenever the eligible list is
// (profileSerial): a change of settings, another dictionary, or reloaded quality inputs.
// A word's value is its Advanced quality when that model is on, else its source score; Preferred
// words rank higher and Discouraged words lowest, so they are used only when nothing else fits.
function lexiconForProfile() {
  if(fillLexicon&&fillLexicon.serial===profileSerial)return fillLexicon.lex;
  const entries=[];
  const quality=ordering&&ordering.quality;
  for(const [word,score] of eligible){
    let v=quality?quality(word):score;
    if(ordering&&ordering.preferred.has(word))v=Math.min(100,v+25);
    if(ordering&&ordering.discouraged.has(word))v=Math.min(v,4);
    entries.push([word,v]);
  }
  fillLexicon={serial:profileSerial,lex:new Fill2.Lexicon(entries)};
  return fillLexicon.lex;
}

class FillRunner {
  constructor(ctx) {
    this.kind='fill2';this.ctx=ctx;this.completed=false;this.candidateVisits=0;
    this.policy=ctx.policy;this.limits=FILL_LIMITS[this.policy.intensity]||FILL_LIMITS.balanced;
    this.lex=lexiconForProfile();
    this.random=seededRandom(((Number(ctx.seed)|0)*7919+104729)|0);
    this.deadline=ctx.deadline;this.best=null;this.proof=null;this.reason=null;this.diagnostics=[];
    this.stage='construct';this.search=null;this.task=null;this.tasks=0;this.stall=0;this.improvements=0;this.rebuilds=0;
    // Per stage: [attempts, improvements, ms].
    this.stats={construct:[0,0,0],letter:[0,0,0],polish:[0,0,0],prove:[0,0,0]};this.policyProof=null;this.outcomes={};this.stats.outcomes=this.outcomes;
    this.useKeys=this.policy.duplication!=='off';
    this.wantLetters=this.policy.pangram!=='off';
    this.keysOf=this.useKeys?word=>familyKeys(word).strict:null;
    this.locked=ctx.cells.map(c=>c!==' '&&c!=='.');
    const slots=ctx.slots,byCell=new Map();
    slots.forEach(s=>s.cells.forEach(i=>{if(!byCell.has(i))byCell.set(i,[]);byCell.get(i).push(s.index);}));
    this.byCell=byCell;
    this.crossers=slots.map(s=>Array.from(new Set(s.cells.flatMap(i=>byCell.get(i)))).filter(b=>b!==s.index));
    this.changeable=slots.map(s=>s.cells.some(i=>!this.locked[i]));
    this.required=(ctx.required||[]).map(r=>({word:r.word,slots:r.slots.slice()}));
    // A required word outside the wordlist is the constructor's own choice: it joins the words of
    // this request only.
    const custom=(ctx.required||[]).filter(r=>r.custom);
    if(custom.length)this.lex=this.lex.withExtra(custom.map(r=>[r.word,60]));
    this.hostTries=new Map();this.weakTries=new Map();this.impossibleLetters=new Set();this.noHome=new Set();
    // Lookup tables shared by the area attempts, which run one after another (Fill2 option `tables`).
    this.tables={};
    this.missedCount=new Map();this.builds=0;this.letterTasks=0;
    // Seeded builds: the home ranking (made once per letter, on demand), how many letters the
    // next build places first, and the end of the current round of builds.
    this.homeSearch=null;this.homes=null;this.homeJob=false;this.buildPending=false;this.seedCount=-1;this.seedLetters='';this.roundUntil=0;this.roundFirst=false;
    this.openSlots=slots.filter(s=>s.cells.some(i=>ctx.cells[i]===' ')).length;
    // Each answer's bounding box, to count the answers a window would cut.
    this.boxes=slots.map(s=>{const a=s.cells[0],b=s.cells[s.cells.length-1];return [a%ctx.width,Math.floor(a/ctx.width),b%ctx.width,Math.floor(b/ctx.width)];});
    this.startConstruct(ctx.warm||null);
  }

  searchOptions(extra) {
    return {random:this.random,keysOf:this.keysOf,allowed:this.policy.allowed,
      wantLetters:this.wantLetters?Fill2.ALL26:0,phase:2,...extra};
  }

  // The two ways a whole-grid build chooses words. Both rank words with scarce letters higher.
  // open: nothing placed in advance; it completes the most layouts and its fills lack about three
  // letters. seeded: the letters chosen by chooseSeeds() are placed first, in ranked squares.
  buildOptions(kind) {
    if(!this.wantLetters)return {seedLetters:'',scarce:0,letterBonus:2.5};
    if(kind==='open')return {seedLetters:'',scarce:6,letterBonus:5};
    return {seedLetters:this.seedLetters,homes:this.homes,scarce:12,letterBonus:8};
  }

  // The letters the next build places first: those the fills so far missed most often (the four
  // scarcest letters stand in while fewer have been missed), as many as seedCount allows, placed
  // scarcest first.
  chooseSeeds() {
    if(this.seedCount<=0)return '';
    const count=new Map();
    for(const L of 'QZJX')count.set(L,0);
    for(const [L,n] of this.missedCount)count.set(L,n);
    const order=Array.from(count.entries()).filter(e=>!this.impossibleLetters.has(e[0]))
      .sort((x,y)=>y[1]-x[1]||SEED_ORDER.indexOf(x[0])-SEED_ORDER.indexOf(y[0])).slice(0,this.seedCount).map(e=>e[0]);
    return order.sort((x,y)=>SEED_ORDER.indexOf(x)-SEED_ORDER.indexOf(y)).join('');
  }

  // A round of fresh whole-grid builds beside the fill in hand. The round gets a share of the
  // time, not all of it: several times what the first fill took, and never more than a quarter
  // of what remains. Builds follow one another inside the round while they finish quickly.
  startRound() {
    const now=Date.now();
    this.rebuilds++;this.stall=0;this.hostTries.clear();this.noHome.clear();
    this.roundUntil=Math.min(this.deadline,now+Math.max(1500,Math.min(4*(this.firstBuildMs||600),(this.deadline-now)/4)));
    this.roundShare=this.roundUntil-now;
    this.nextBuild();
  }

  // The next build of a round. It is set up by the next piece of work (beginBuild), not here: a
  // build is asked for at the end of a piece, and building a search takes a few milliseconds.
  nextBuild() {
    this.stage='construct';this.search=null;this.buildPending=true;
  }

  // Choose the build's seed letters and rank their homes first when that has not been done.
  beginBuild() {
    const ctx=this.ctx;
    if(this.seedCount<0){const first=this.firstBuildMs||600;this.seedCount=first<=FAST_BUILD_MS?4:first<=1000?3:2;}
    this.seedLetters=this.wantLetters?this.chooseSeeds():'';
    let unranked='';
    for(const L of this.seedLetters)if(!this.homes||!this.homes.has(L))unranked+=L;
    if(unranked){
      // The ranking sees the words the builds see: the wordlist and the request's required words.
      if(!this.homeSearch)this.homeSearch=new Fill2.FillSearch(this.lex,ctx.width,ctx.height,ctx.cells,ctx.slots,{random:this.random,required:this.required});
      this.homeSearch.startHomes(unranked);
      this.homeJob=true;this.search=null;
      return;
    }
    this.startConstruct(null);
  }

  // Start a whole-grid build. The first build is open only, so the first fill arrives as soon as
  // it can. Every later build belongs to a round (startRound) and is seeded, or open when seeding
  // has been given up for this layout (seedCount 0).
  startConstruct(warm) {
    const ctx=this.ctx;
    this.stage='construct';this.stageStarted=Date.now();
    const kinds=this.wantLetters&&this.best&&this.seedLetters?['seeded']:['open'];
    this.builds++;this.buildWarm=warm;
    this.race=kinds.map(kind=>this.racer(kind));
    // While there is no fill at all, a build that has not finished soon gets help: first a second
    // search with no letter preference (it completes layouts the first cannot, with fewer rare
    // letters), then a proof attempt on the area where the searches keep failing.
    const large=ctx.width*ctx.height>300;
    this.plainAt=this.best||!this.wantLetters?Infinity:this.stageStarted+(large?2500:1200);
    this.proveAt=this.best?Infinity:this.stageStarted+(large?6000:3500);
    // Required words that have not led to a fill soon get a complete search as well: it tries
    // every home for every required word and backs up one step at a time, so when no arrangement
    // of them can be filled it ends in a proof instead of running out of time.
    this.completeAt=this.best||!this.required.length?Infinity:this.stageStarted+1500;
    this.raceIndex=0;this.raceSlice=150;this.raceUsed=0;this.raceTurns=0;
    this.search=this.race[this.raceIndex].search;
    this.buildUntil=this.best?Math.max(this.roundUntil,Math.min(this.deadline,this.stageStarted+1)):this.deadline;
    this.stats.construct[0]++;
  }

  racer(kind) {
    const ctx=this.ctx,open=this.openSlots;
    if(kind==='prove'){
      // The area: the ten answers that ran out of words most often in the searches so far.
      const weight=new Float64Array(ctx.slots.length);
      for(const r of this.race)if(r.search.weight)for(let a=0;a<weight.length;a++)weight[a]+=r.search.weight[a];
      const area=ctx.slots.map(s=>s.index).filter(a=>this.changeable[a]).sort((x,y)=>weight[y]-weight[x]).slice(0,10);
      const search=new Fill2.FillSearch(this.lex,ctx.width,ctx.height,ctx.cells,ctx.slots,{random:this.random});
      search.startRegion(area);
      return {kind,used:0,search,prove:true};
    }
    if(kind==='complete')return {kind,used:0,complete:true,search:new Fill2.FillSearch(this.lex,ctx.width,ctx.height,ctx.cells,ctx.slots,
      {random:this.random,required:this.required,complete:true})};
    const options=kind==='plain'?{wantLetters:0,seedLetters:'',scarce:0,letterBonus:0}:this.buildOptions(kind);
    return {kind,used:0,life:ctx.width*ctx.height>300?FRESH_AFTER_MS*(kind==='plain'?2:1):0,search:new Fill2.FillSearch(this.lex,ctx.width,ctx.height,ctx.cells,ctx.slots,
      this.searchOptions({warm:this.buildWarm,required:this.required,proofEvery:open<=14?3:0,...options}))};
  }

  // A fill arrived from a search: check it, report it and keep it when it ranks higher.
  offer(solution) {
    const ctx=this.ctx;
    const validation=validateWitness(solution,ctx,ctx.slots);
    if(!validation.valid){this.diagnostics.push({type:'invalid_result',message:'A search result failed validation and was discarded.',details:validation.failures.slice(0,6)});return false;}
    for(const r of this.required){
      if(!r.slots.some(a=>ctx.slots[a].cells.map(i=>solution[i]).join('')===r.word)){this.diagnostics.push({type:'invalid_result',message:'A search result lost a required word and was discarded.'});return false;}
    }
    const report=evaluatePolicy(solution,ctx);
    this.lastReport=report;
    if(ctx.pool)ctx.pool.offer(solution,report,validation);
    if(this.best&&!policyBetter(report,this.best.report))return false;
    this.best={solution:solution.slice(),report,validation};
    this.improvements++;
    if(ctx.onBetter)ctx.onBetter(this.best);
    return true;
  }

  finish(reason){this.completed=true;this.reason=reason;this.search=null;this.task=null;}

  step(budgetMs=20) {
    if(this.completed)return;
    const until=Date.now()+budgetMs;
    let worked=false;
    while(!this.completed&&Date.now()<until){
      if(Date.now()>=this.deadline){this.finish(this.best?(this.best.report.qualifies?'budget':'budget_unmet'):'budget_no_fill');return;}
      const slice=Math.max(1,Math.min(until,this.deadline)-Date.now());
      // Starting a search (building it and propagating the request once) cannot be interrupted.
      // When this call has already done work and little of its time is left, the start waits
      // for the next call, so that a call does not run far past its time.
      if(worked&&slice<START_MARGIN_MS&&this.startsSearch())return;
      if(this.stage==='construct')this.stepConstruct(slice);
      else this.stepArea(slice);
      worked=true;
    }
  }

  // True when the next piece of work builds a search or propagates a request for the first time.
  startsSearch() {
    if(this.stage!=='construct')return !this.task;
    if(this.buildPending||this.homeJob)return true;
    if(!this.best){
      if(Date.now()>=Math.min(this.plainAt,this.completeAt,this.proveAt))return true;
      const turn=this.race[this.raceIndex];
      if(turn&&turn.life&&turn.used>=turn.life)return true;
    }
    const s=this.search;
    return !!s&&(s.regionCells?!s.regionRooted:!s.rootReady);
  }

  stepConstruct(slice) {
    if(this.buildPending){this.buildPending=false;this.beginBuild();return;}
    if(this.homeJob){
      // Rank the homes of the next build's seed letters (once per letter), then start the build.
      const began=Date.now();
      this.homeSearch.stepHomes(slice);
      this.stats.construct[2]+=Date.now()-began;
      if(this.homeSearch.homesDone){this.homeJob=false;this.homes=this.homeSearch.homes;this.outcomes.homes=(this.outcomes.homes||0)+1;this.startConstruct(null);}
      return;
    }
    if(!this.best){
      // Another search joins the race, or a fresh one replaces a search that has had its time.
      // Building a search is a piece of work of its own (see step), so each case returns.
      const now=Date.now(),turn=this.race[this.raceIndex];
      if(now>=this.plainAt){this.plainAt=Infinity;this.race.push(this.racer('plain'));return;}
      if(now>=this.completeAt){this.completeAt=Infinity;this.race.push(this.racer('complete'));return;}
      // The proof attempt takes the next turn: when an area has no lettering at all it usually shows within a second or two.
      if(now>=this.proveAt){this.proveAt=Infinity;this.race.push(this.racer('prove'));this.raceIndex=this.race.length-1;this.raceUsed=0;this.search=this.race[this.raceIndex].search;return;}
      if(turn.life&&turn.used>=turn.life){
        // No fill yet and this search has had its time: a fresh one takes its place (other random
        // choices, nothing remembered), for twice as long.
        const fresh=this.racer(turn.kind);
        fresh.life=turn.life*2;
        this.race[this.raceIndex]=fresh;this.search=fresh.search;
        this.outcomes.fresh=(this.outcomes.fresh||0)+1;
        return;
      }
    }
    const entry=this.race[this.raceIndex],s=entry.search,began=Date.now(),before=s.candidateVisits;
    const racing=this.race.length>1;
    if(entry.prove){
      s.stepRegion(Math.max(1,Math.min(slice,this.raceSlice-this.raceUsed)));
      const spent=Date.now()-began;
      this.stats.prove[2]+=spent;entry.used+=spent;this.raceUsed+=spent;
      if(s.regionDone){
        this.stats.prove[0]++;
        if(s.regionProof){
          // No lettering of this area is consistent, so the grid has no fill with these words.
          this.stats.prove[1]++;
          this.proof={type:'area',cells:s.regionCells.slice().sort((x,y)=>x-y)};
          this.finish('impossible');return;
        }
        this.race.splice(this.raceIndex,1);this.raceIndex%=this.race.length;this.raceUsed=0;
        this.search=this.race[this.raceIndex].search;
        return;
      }
      if(this.raceUsed>=this.raceSlice){this.raceIndex=(this.raceIndex+1)%this.race.length;this.raceUsed=0;if(++this.raceTurns%this.race.length===0)this.raceSlice=Math.round(this.raceSlice*1.6);this.search=this.race[this.raceIndex].search;}
      return;
    }
    s.step(racing?Math.max(1,Math.min(slice,this.raceSlice-this.raceUsed)):slice);
    const spent=Date.now()-began;
    this.candidateVisits+=s.candidateVisits-before;this.stats.construct[2]+=spent;entry.used+=spent;this.raceUsed+=spent;
    if(!this.rootChecked&&s.rootLetters!==undefined){
      // Letters no square can hold with these fixed letters and this wordlist: a proof, reported once.
      this.rootChecked=true;
      if(this.wantLetters)for(let c=0;c<26;c++)if(!((s.rootLetters>>>c)&1))this.impossibleLetters.add(LETTERS[c]);
      if(this.impossibleLetters.size){
        const letters=Array.from(this.impossibleLetters);
        if(this.policy.pangram==='require')this.policyProof={type:'letters',letters};
        this.diagnostics.push({type:'pangram_impossible',letters,
          message:'No answer that fits the fixed letters and the selected wordlist can hold '+letters.join(', ')+', so no complete fill of this grid can use every letter.'});
      }
    }
    if(racing&&!s.solution&&!s.exhausted&&this.raceUsed>=this.raceSlice){
      this.raceIndex=(this.raceIndex+1)%this.race.length;this.raceUsed=0;
      if(++this.raceTurns%this.race.length===0)this.raceSlice=Math.round(this.raceSlice*1.6);
      this.search=this.race[this.raceIndex].search;
      return;
    }
    if(s.solution){
      const first=!this.best,took=Date.now()-this.stageStarted;
      if(this.firstBuildMs===undefined)this.firstBuildMs=took;
      this.outcomes['build_'+entry.kind]=(this.outcomes['build_'+entry.kind]||0)+1;
      const kept=this.offer(s.solution);
      if(kept)this.stats.construct[1]++;
      this.search=null;
      if(!this.best){this.startConstruct(null);return;}
      if(this.lastReport)for(const L of this.lastReport.pangram.missing)this.missedCount.set(L,(this.missedCount.get(L)||0)+1);
      const r=this.best.report;
      if(first){
        // A first fill that lacks one of the scarcest letters, or a layout that builds quickly,
        // gets a round of seeded builds before any repair: a build with the letter placed first
        // reaches it more often than repair does, and on a quick layout it also costs less.
        this.roundFirst=took<=FAST_BUILD_MS||this.lacksScarce(r);
        this.afterFill();
        return;
      }
      // A build of a round finished. When it took less than half the round's share the next one
      // places one more letter first. Go on with the round while the fill in hand still lacks a
      // scarce letter and another build fits in; commoner letters are left to repair.
      if(this.seedCount<6&&took*2<=this.roundShare)this.seedCount++;
      if(!r.qualifies&&this.lettersWanted(r)&&(this.lacksScarce(r)||r.pangram.missing.length>2)&&Date.now()+took<this.roundUntil){this.nextBuild();return;}
      this.afterFill();
      return;
    }
    if(s.exhausted){
      // The request itself has no fill (root failure or a complete run that tried everything).
      if(!this.best){
        if(!entry.complete&&this.useKeys&&!this.relaxedKeys){
          // Check whether the repeat rule alone is what rules every fill out.
          this.relaxedKeys=true;this.keysOf=null;
          if(this.policy.duplication==='require'&&!this.policyProof)this.policyProof={type:'repeat_unavoidable'};
          this.diagnostics.push({type:'requirements_impossible',cause:'repeat',message:'Every fill of the open squares repeats a word, so none meets the repeat rule with these fixed letters and this wordlist.'});
          this.startConstruct(null);return;
        }
        this.proof=entry.complete&&this.required.length&&!s.failReason?{type:'required'}
          :{type:s.failReason&&s.failReason.type||'exhausted',detail:s.failReason||null};
        this.finish('impossible');return;
      }
      this.search=null;this.afterFill();return;
    }
    if(this.best&&Date.now()>=this.buildUntil){
      // The fresh build ran out of its share: go back to the fill in hand, and place one letter
      // fewer first in the next build.
      this.outcomes.build_time=(this.outcomes.build_time||0)+1;
      if(this.seedCount>0)this.seedCount--;
      this.search=null;this.afterFill();
    }
  }

  // True when the fill lacks one of the scarcest letters (and some fill could hold it).
  lacksScarce(r) {
    return r.pangram.missing.some(L=>SCARCE_LETTERS.includes(L)&&!this.impossibleLetters.has(L));
  }

  // True while a wanted pangram lacks letters that some fill could hold.
  lettersWanted(r) {
    return this.policy.pangram!=='off'&&!this.policyProof&&r.pangram.missing.some(L=>!this.impossibleLetters.has(L));
  }

  // Decide what follows a fill: letter repair, polish, or the end.
  afterFill() {
    const r=this.best.report,p=this.policy;
    this.stall=0;
    if(lockedRepeatBlocks(r)){
      // Locked answers repeat one another, so no fill can meet the repeat rule: tidy this fill
      // briefly and stop, instead of spending the allowance on a requirement that cannot be met.
      this.stage='polish';this.stageStarted=Date.now();this.polishUntil=Math.min(this.deadline,Date.now()+Math.min(this.limits.polishMs,3000));return;
    }
    if(!r.qualifies&&!this.policyProof&&!this.proved&&this.openSlots<=14&&Date.now()+50<this.deadline){
      // A small grid: one complete search either finds a fill that meets the requirements or
      // proves none exists, which repair attempts never could.
      this.proved=true;this.startProof();return;
    }
    if(this.lettersWanted(r)){
      if(this.roundFirst){
        this.roundFirst=false;
        if((p.pangram==='require'||this.rebuilds<this.limits.rebuilds)&&Date.now()+500<this.deadline){this.startRound();return;}
      }
      this.stage='repair';this.stageStarted=Date.now();return;
    }
    this.roundFirst=false;
    this.stage='polish';this.stageStarted=Date.now();this.polishUntil=Math.min(this.deadline,Date.now()+this.limits.polishMs);
  }

  // The squares to reopen: every open square inside a window that contains the given square,
  // placed at random around it, plus the whole of the given answers. Reopening a block lets the
  // answers inside it change together; reopening single answers does not, because each of their
  // crossings would still be pinned by a word that keeps all its other letters. Locked squares and
  // answers holding a required word stay as they are.
  // Whether a square may be reopened: not black, not locked, not part of a required word.
  openTest() {
    const ctx=this.ctx,frozen=new Set();
    if(this.required.length){
      const need=new Set(this.required.map(r=>r.word));
      for(const s of ctx.slots)if(need.has(s.cells.map(i=>this.best.solution[i]).join('')))for(const i of s.cells)frozen.add(i);
    }
    return i=>ctx.cells[i]!=='.'&&!this.locked[i]&&!frozen.has(i);
  }

  // Every square of a block that may be reopened.
  box(x0,y0,w,h) {
    const ctx=this.ctx,open=this.openTest(),cells=new Set();
    for(let y=y0;y<y0+h;y++)for(let x=x0;x<x0+w;x++){const i=y*ctx.width+x;if(open(i))cells.add(i);}
    return cells;
  }

  area(seeds,window,centre) {
    const ctx=this.ctx,cells=new Set();
    const open=this.openTest();
    for(const a of seeds)for(const i of ctx.slots[a].cells)if(open(i))cells.add(i);
    const w=Math.min(window,ctx.width),h=Math.min(window,ctx.height);
    // The window must hold the given answers whole where it can (an answer cut by the window edge
    // keeps the letters outside it), and otherwise the centre square. Among the positions that do,
    // prefer those that cut the fewest answers, such as a corner closed off by black squares: the
    // fewer answers cross the edge, the freer the inside is to change.
    let minX=ctx.width,maxX=-1,minY=ctx.height,maxY=-1;
    for(const a of seeds){const b=this.boxes[a];if(b[0]<minX)minX=b[0];if(b[2]>maxX)maxX=b[2];if(b[1]<minY)minY=b[1];if(b[3]>maxY)maxY=b[3];}
    const cx=centre%ctx.width,cy=Math.floor(centre/ctx.width);
    if(maxX-minX+1>w){minX=cx;maxX=cx;}
    if(maxY-minY+1>h){minY=cy;maxY=cy;}
    const options=[];
    for(let y=Math.max(0,maxY-h+1);y<=Math.min(minY,ctx.height-h);y++)for(let x=Math.max(0,maxX-w+1);x<=Math.min(minX,ctx.width-w);x++){
      let cut=0;
      for(const b of this.boxes){
        if(b[2]<x||b[0]>=x+w||b[3]<y||b[1]>=y+h)continue;
        if(b[0]<x||b[2]>=x+w||b[1]<y||b[3]>=y+h)cut++;
      }
      options.push([cut+this.random()*1.5,x,y]);
    }
    options.sort((p,q)=>p[0]-q[0]);
    const chosen=options.length?options[Math.floor(this.random()*Math.min(3,options.length))]:[0,Math.max(0,Math.min(ctx.width-w,cx-(w>>1))),Math.max(0,Math.min(ctx.height-h,cy-(h>>1)))];
    const x0=chosen[1],y0=chosen[2];
    for(let y=y0;y<y0+h;y++)for(let x=x0;x<x0+w;x++){const i=y*ctx.width+x;if(open(i))cells.add(i);}
    return cells;
  }

  lettersOf(solution) {
    let mask=0;
    for(let i=0;i<solution.length;i++){const t=solution[i];if(t==='.')continue;for(let k=0;k<t.length;k++)mask|=1<<(t.charCodeAt(k)-65);}
    return mask;
  }

  // Start one area attempt. force: {cell, letter} to place; avoid: words the area may not use.
  startTask(kind,freed,options) {
    const ctx=this.ctx,base=this.best.solution;
    if(options.pinSingles&&this.policy.pangram!=='off'){
      // A letter the fill has only once stays where it is, so the area does not have to find a
      // new home for it as well as do what it was reopened for.
      const count=new Int32Array(26);
      for(let i=0;i<base.length;i++){const t=base[i];if(t!=='.')for(let k=0;k<t.length;k++)count[t.charCodeAt(k)-65]++;}
      for(const i of Array.from(freed)){const t=base[i];if(t.length===1&&count[t.charCodeAt(0)-65]===1)freed.delete(i);}
    }
    const cells=base.map((t,i)=>freed.has(i)?' ':t);
    if(options.force){cells[options.force.cell]=options.force.letter;}
    let keep=0;
    if(this.policy.pangram!=='off'){
      keep=this.lettersOf(base);
      if(options.force)keep|=1<<(options.force.letter.charCodeAt(0)-65);
      for(const L of options.seeds||'')keep|=1<<(L.charCodeAt(0)-65);
    }
    const search=new Fill2.FillSearch(this.lex,ctx.width,ctx.height,cells,ctx.slots,this.searchOptions({
      warm:options.cold?null:base,needLetters:keep,avoid:options.avoid||null,restartBase:20,tables:this.tables,
      // A small area can be searched completely, which ends the attempt as soon as nothing better exists.
      proofEvery:ctx.slots.reduce((n,slot)=>n+(slot.cells.some(i=>freed.has(i))?1:0),0)<=16?2:0,
      ...(options.seeds?{seedLetters:options.seeds,scarce:12,letterBonus:8}:{}),
      qualityWeight:options.qualityWeight===undefined?0.12:options.qualityWeight,
      accept:solution=>{const report=evaluatePolicy(solution,ctx);return policyBetter(report,this.best.report);}}));
    this.task={kind,search,until:Math.min(this.deadline,Date.now()+(options.ms||this.limits.taskMs)),started:Date.now(),after:options.after||null,tag:options.tag||''};
    this.tasks++;this.stats[kind][0]++;
  }

  // One complete search of the whole request for a fill that meets every required rule.
  startProof() {
    const ctx=this.ctx,p=this.policy;
    let need=0;
    if(p.pangram==='require')for(let c=0;c<26;c++)if(!this.impossibleLetters.has(LETTERS[c]))need|=1<<c;
    const search=new Fill2.FillSearch(this.lex,ctx.width,ctx.height,ctx.cells,ctx.slots,this.searchOptions({
      complete:true,needLetters:need,required:this.required,keysOf:p.duplication==='require'?this.keysOf:null,
      accept:solution=>evaluatePolicy(solution,ctx).qualifies}));
    this.stage='prove';this.stageStarted=Date.now();
    this.task={kind:'prove',search,until:this.deadline,started:Date.now(),after:null,tag:'prove_'};
    this.stats.prove[0]++;
  }

  stepArea(slice) {
    if(!this.task){
      if(this.stage==='repair'){if(!this.nextLetterTask())return;}
      else if(!this.nextPolishTask())return;
    }
    const t=this.task,s=t.search,before=s.candidateVisits;
    s.step(Math.max(1,Math.min(slice,t.until-Date.now())));
    this.candidateVisits+=s.candidateVisits-before;
    const done=s.completed||Date.now()>=t.until;
    if(!done)return;
    this.stats[t.kind][2]+=Date.now()-t.started;
    this.task=null;
    let improved=false;
    if(s.solution)improved=this.offer(s.solution);
    // An attempt ruled out before any search cost almost nothing, so it counts a tenth.
    if(improved){this.stats[t.kind][1]++;this.stall=0;}else this.stall+=s.nodes?1:0.1;
    // Why area attempts end: found, ruled out at the start, ruled out by search, or out of time.
    const why=t.tag+(s.solution?(improved?'found':'no_gain'):s.proof?'ruled_out_'+(s.nodes?'search':(s.failReason&&s.failReason.type||'start')):'time');
    this.outcomes[why]=(this.outcomes[why]||0)+1;
    if(t.after)t.after(improved,s);
    if(t.kind==='prove'){
      if(!s.solution&&s.proof&&!this.best.report.qualifies){
        this.policyProof={type:'exhaustive'};
        this.diagnostics.push({type:'requirements_impossible',message:'Every fill of the open squares was ruled out: none meets the active requirements with these fixed letters and this wordlist.'});
      }
      this.afterFill();return;
    }
    if(improved&&this.stage==='repair'){
      const r=this.best.report;
      if(!r.pangram.missing.some(L=>!this.impossibleLetters.has(L)))this.afterFill();
    }
  }

  // How many words of the profile have the letter at each position of a slot (cached per lexicon).
  hostCount(a,offset,letter) {
    const d=this.lex.get(this.ctx.slots[a].expandedLength);
    if(!d)return 0;
    if(!d.letterCounts){
      d.letterCounts=new Int32Array(d.L*26);
      for(let i=0;i<d.n;i++)for(let p=0;p<d.L;p++)d.letterCounts[p*26+d.letters[i*d.L+p]]++;
    }
    return d.letterCounts[offset*26+letter];
  }

  // Pick a missing letter and a square to hold it, then reopen the area around that square.
  nextLetterTask() {
    const ctx=this.ctx,r=this.best.report;
    const missing=r.pangram.missing.filter(L=>!this.impossibleLetters.has(L));
    if(!missing.length){this.afterFill();return false;}
    // Repair works in bursts. When a burst stops making progress, build a fresh fill (other
    // words, other letters) and keep whichever fill ranks higher; a required pangram keeps
    // alternating like this until the allowance ends, a preferred one for a limited number of builds.
    if(this.stall>=this.limits.repairStall||Date.now()-this.stageStarted>=this.limits.repairMs){
      const more=this.policy.pangram==='require'||this.rebuilds<this.limits.rebuilds;
      if(more&&Date.now()+500<this.deadline){this.startRound();return false;}
      this.stage='polish';this.stageStarted=Date.now();this.polishUntil=Math.min(this.deadline,Date.now()+this.limits.polishMs);this.stall=0;return false;
    }
    const placeable=missing.filter(L=>!this.noHome.has(L));
    const letter=(placeable.length?placeable:missing)[Math.floor(this.random()*(placeable.length||missing.length))],code=letter.charCodeAt(0)-65;
    if((this.letterTasks++)%REPAIR_BLOCK_EVERY===REPAIR_BLOCK_EVERY-1||!placeable.length){
      // Every fourth attempt reopens a large block and lets the search choose the letter's home
      // inside it (the square where both crossing lists support it best), instead of naming one.
      const size=[9,11,13][Math.floor(this.random()*3)],w=Math.min(size,ctx.width),h=Math.min(size,ctx.height);
      let pos=null;
      for(let k=0;k<6;k++){
        const x=Math.floor(this.random()*(ctx.width-w+1)),y=Math.floor(this.random()*(ctx.height-h+1));
        let cut=0;
        for(const b of this.boxes){
          if(b[2]<x||b[0]>=x+w||b[3]<y||b[1]>=y+h)continue;
          if(b[0]<x||b[2]>=x+w||b[1]<y||b[3]>=y+h)cut++;
        }
        if(!pos||cut<pos[0])pos=[cut,x,y];
      }
      const freed=this.box(pos[1],pos[2],w,h);
      this.startTask('letter',freed,{seeds:letter,pinSingles:true,cold:this.letterTasks%8===7,ms:this.limits.taskMs*REPAIR_BLOCK_TASKS,tag:'region_'});
      return true;
    }
    // Squares where the letter sits naturally in both answers (a large share of the words of each
    // length have it at that position); squares tried before count less.
    // Only squares a task may reopen: not locked and not part of a required answer (forcing a
    // letter into a required answer would only produce results that validation discards).
    const options=[],may=this.openTest();
    for(const [cell,list] of this.byCell){
      if(!may(cell)||list.length<2||ctx.cells[cell]!==' ')continue;
      let share=1,longest=0;
      for(const a of list){
        const s=ctx.slots[a],p=s.cells.indexOf(cell),d=this.lex.get(s.expandedLength);
        share*=d?this.hostCount(a,s.offsets?s.offsets[p]:p,code)/d.n:0;
        if(s.cells.length>longest)longest=s.cells.length;
      }
      if(!share)continue;
      const tries=this.hostTries.get(letter+cell)||0;
      options.push([cell,Math.sqrt(share)/Math.pow(1+tries,2),longest]);
    }
    // No crossing square suits the letter: leave it to fresh builds (this is a heuristic, not a proof).
    if(!options.length){this.noHome.add(letter);if(missing.every(L=>this.noHome.has(L)))this.stall=this.limits.repairStall;return false;}
    let sum=0;for(const o of options)sum+=o[1];
    let pick=this.random()*sum,chosen=options[0];
    for(const o of options){pick-=o[1];if(pick<=0){chosen=o;break;}}
    const cell=chosen[0],key=letter+cell,tries=this.hostTries.get(key)||0;
    this.hostTries.set(key,tries+1);
    const seeds=this.byCell.get(cell);
    // A window large enough for both answers when they are short, growing with each retry.
    const sizes=[5,7,9,11],first=Math.max(0,sizes.findIndex(n=>n>=Math.min(chosen[2]+2,9)));
    const freed=this.area(seeds,sizes[Math.min(sizes.length-1,first+(tries%3))],cell);
    freed.add(cell);
    this.startTask('letter',freed,{force:{cell,letter},cold:tries%2===1,pinSingles:tries%4<3});
    return true;
  }

  // Pick a weak answer and reopen the area around it without that word.
  nextPolishTask() {
    const ctx=this.ctx,now=Date.now();
    if(now>=this.polishUntil||this.stall>=this.limits.stall){this.finish(this.best.report.qualifies?'settled':lockedRepeatBlocks(this.best.report)?'locked_repeat':'settled_unmet');return false;}
    const solution=this.best.solution,scored=[];
    ctx.slots.forEach((s,a)=>{
      if(!this.changeable[a])return;
      const word=s.cells.map(i=>solution[i]).join('');
      const tries=this.weakTries.get(word)||0;
      // Lowest value first; answers already retried sink.
      scored.push([a,word,wordValue(word)+answerFlags(word).length*-10+tries*12]);
    });
    if(!scored.length){this.finish('nothing_to_change');return false;}
    scored.sort((x,y)=>x[2]-y[2]);
    const pool=scored.slice(0,Math.min(6,scored.length));
    const [a,word]=pool[Math.floor(this.random()*pool.length)];
    const tries=this.weakTries.get(word)||0;this.weakTries.set(word,tries+1);
    const centre=ctx.slots[a].cells[ctx.slots[a].cells.length>>1];
    const sizes=[5,7,9,11],first=Math.max(0,sizes.findIndex(n=>n>=Math.min(ctx.slots[a].cells.length,9)));
    const freed=this.area([a],sizes[Math.min(sizes.length-1,first+(tries%3))],centre);
    this.startTask('polish',freed,{avoid:new Set([word]),qualityWeight:0.45,cold:tries%2===1,pinSingles:tries%4<3});
    return true;
  }
}
