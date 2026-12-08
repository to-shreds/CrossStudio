// Improve fill and Improve selected region. Starting from the checked fill on screen, the policy
// search looks for better complete fills that change only open (not typed) squares, and only inside
// the selected region when one is given. Nothing is applied here: each proposal is a complete fill
// that passed the separate check, with the answers it changes, for the app to preview.
class ImprovePlanner {
  constructor(args) {
    if(!allWords.size)throw Error('Load the dictionary first.');
    this.revision=Number(args.revision);this.started=Date.now();
    if(!Number.isSafeInteger(this.revision)||this.revision<0)throw Error('A nonnegative revision is required.');
    const width=Number(args.width),height=Number(args.height);
    if(!Number.isInteger(width)||!Number.isInteger(height)||width<3||height<3||width>21||height>21)throw Error('Grid dimensions must be between 3 and 21.');
    const minScore=args.minScore===undefined?50:Number(args.minScore);
    if(!Number.isFinite(minScore)||minScore<0||minScore>100)throw Error('Invalid minimum score.');
    const cells=normalizeCells(args.cells,width,height);
    const policy=normalizePolicy(args.policy||{});
    // Improving is an explicit request, so it never stops at the first acceptable fill.
    if(policy.intensity==='quick')policy.intensity='balanced';
    if(args.budgetMs!==undefined)policy.budgetMs=Math.max(500,Math.min(600000,Number(args.budgetMs)||policy.budgetMs));
    if(policy.duplication!=='off'&&!qualityModel)throw Error('Repeated-word checks need the word-quality inputs, which have not been loaded.');
    ensureProfile(minScore,args.banned||[],args.familiarOnly===true,args.advanced===true,args.ratings||null);
    const slots=slotsFor(width,height,cells);
    this.width=width;this.height=height;this.cells=cells;this.slots=slots;this.policy=policy;
    this.state='searching';this.diagnostics=[];this.proposals=[];this.reason=null;
    let region=null;
    if(Array.isArray(args.region)&&args.region.length){
      region=new Set(args.region.map(Number));
      for(const i of region)if(!Number.isInteger(i)||i<0||i>=cells.length||cells[i]==='.')throw Error('A region square must be an open square of this grid.');
    }
    this.region=region;
    this.ctx={cells,slots,policy,seed:Number(args.seed)||1,deadline:this.started+policy.budgetMs,region,pool:new FillPool(slots,8),width,height};
    if(slots.some(s=>s.cells.length<3)||!connected(width,height,cells)){
      this.state='invalid_grid';this.diagnostics.push({type:'invalid_grid',message:'Improve needs a valid grid: every answer at least three squares and all open squares connected.'});return;
    }
    const solution=Array.isArray(args.solution)?args.solution.map(String):null;
    const validation=solution?validateWitness(solution,this.ctx,slots):{valid:false,failures:['no-fill']};
    if(!validation.valid){
      this.state='no_fill';this.diagnostics.push({type:'no_checked_fill',message:'Improve starts from a complete checked fill. Wait for one, or use New fill.',details:validation.failures});return;
    }
    this.initial={solution:solution.slice(),report:evaluatePolicy(solution,this.ctx),validation};
    this.ctx.pool.offer(this.initial.solution,this.initial.report,validation);
    this.runner=new PolicyRunner(this.ctx,this.initial);
    if(this.runner.completed){
      this.state='nothing_to_change';
      this.diagnostics.push({type:'nothing_to_change',message:region?'Every square in the selected region is one you typed. Select suggested (gray) squares to improve them.':'Every square is one you typed, so there is nothing to improve.'});
    }
  }
  step(args={}) {
    if(args.revision!==undefined&&Number(args.revision)!==this.revision)return this.snapshot({stale:true});
    if(this.state!=='searching')return this.snapshot();
    const budget=Math.max(1,Math.min(50,Number(args.budgetMs)||18));
    this.runner.step(budget);
    if(this.runner.completed)this.finish(this.runner.reason);
    return this.snapshot();
  }
  finish(reason) {
    this.reason=reason;
    this.proposals=this.collect();
    this.state=this.proposals.some(p=>p.better)?'complete':'no_improvement';
    if(this.state==='no_improvement')this.diagnostics.push(this.region?
      {type:'region_too_small',message:'No better fill was found inside the selected squares within the allowance. Select a larger region, including the crossing answers, to allow more change.'}:
      {type:'no_better_fill',message:'No better fill was found within the allowance. This does not prove that none exists.'});
  }
  collect() {
    const base=this.initial.solution,key=s=>s.join('|');
    return this.ctx.pool.items.filter(item=>key(item.solution)!==key(base)).map((item,k)=>({id:'improve-'+(k+1),revision:this.revision,
      better:policyBetter(item.report,this.initial.report),solution:item.solution.slice(),changes:changedAnswers(base,item.solution,this.slots),
      summary:policySummary(item.report),policy:item.report,validation:item.validation,verified:true}));
  }
  cancel(){if(this.state==='searching')this.finish('cancelled');this.state='cancelled';return this.snapshot();}
  snapshot(extra={}) {
    const searching=this.state==='searching';
    const proposals=searching?this.collect():this.proposals;
    return {ok:true,mode:'improve',revision:this.revision,state:this.state,searching,elapsedMs:Date.now()-this.started,budgetMs:this.policy.budgetMs,
      intensity:this.policy.intensity,region:this.region?Array.from(this.region).sort((a,b)=>a-b):null,
      initial:this.initial?{summary:policySummary(this.initial.report),policy:this.initial.report}:null,
      proposals,diagnostics:this.diagnostics.concat(this.runner?this.runner.diagnostics:[]),reason:this.reason,
      ranking:'Requirements met first, then fewer missing letters, then fewer clear repeats, then the editorial score. These are the best fills found within the allowance, not a proven optimum.',...extra};
  }
}
