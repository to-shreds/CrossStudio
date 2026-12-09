// Small probes: (1) partsCache across a reload of the quality inputs, (2) ops before any
// dictionary is loaded, (3) a rebus answer longer than the 21-letter word limit, (4) solver 2 with
// settle:true, (5) the Quick allowance when no budgetMs is given.
import {engine,rawEngine,realLoad,show,data,banned,catalog,cellsOf} from './lib.mjs';
// 1. partsCache
{
  const call=engine();
  const k=w=>{const r=call({op:'wordFamilies',words:[w]});return r.ok===false?r.error:r.keys[0].strict.join(',')+' | advisory '+r.keys[0].advisory.join(',');};
  show('1. BUYSIN keys with the real quality inputs       ',k('BUYSIN'));
  // Reload the quality inputs with a token model that no longer lists SIN or BUY (only a filler token).
  const tokens=data('quality-tokens.txt').split(/\r?\n/).filter(l=>!/^(SIN|BUY|BUYS|IN);/.test(l)).join('\n');
  const r=call({op:'loadQuality',qualityTokens:tokens,phraseLemmas:data('phrase-lemmas.txt'),scoreCorrections:data('score-corrections.txt')});
  show('   loadQuality again without SIN, BUY, BUYS, IN   ',{ok:r.ok});
  show('   BUYSIN keys afterwards (cached split?)         ',k('BUYSIN'));
  const fresh=rawEngine();fresh({op:'loadDictionary',...realLoad(),qualityTokens:tokens});
  const r2=fresh({op:'wordFamilies',words:['BUYSIN']});
  show('   BUYSIN keys in a fresh engine with those tokens',r2.keys[0].strict.join(',')+' | advisory '+r2.keys[0].advisory.join(','));
}
// 2. before loadDictionary
{
  const call=rawEngine();
  for(const op of ['eligibility','wordFamilies','wordQuality','start','dictionaryInfo','qualityReview'])
    show('2. '+op.padEnd(15)+' before loadDictionary',JSON.stringify(call({op,words:['OBOE'],revision:1,width:3,height:3,cells:Array(9).fill(' '),solution:Array(9).fill('A')})).slice(0,160));
}
// 3. a rebus answer whose letters exceed 21
{
  const call=engine();
  const c=catalog().find(x=>x.id==='themed-daily-15-021');const cells=cellsOf(c);
  // Row 2 is one 15-square answer; a 12-letter rebus token in it makes a 26-letter answer.
  cells[2*15+0]='ABCDEFGHIJKL';
  const s=call({op:'start',solver:2,revision:1,width:15,height:15,cells,banned,profile:'curated',policy:{pangram:'off',duplication:'off',intensity:'quick',budgetMs:2000}});
  show('3. 26-letter rebus answer',{ok:s.ok,state:s.state,error:s.error,diagnostics:(s.diagnostics||[]).map(d=>d.type+': '+d.message).slice(0,2)});
}
// 4 and 5. settle and the default allowance
{
  const call=engine();
  const c=catalog().find(x=>x.id==='themed-daily-15-021');const cells=cellsOf(c);
  let s=call({op:'start',solver:2,revision:1,width:15,height:15,cells,banned,profile:'curated',advanced:true,settle:true,policy:{pangram:'require',duplication:'require',intensity:'quick'}});
  show('5. budgetMs reported for Quick with none given',{budgetMs:s.budgetMs,intensity:s.intensity});
  let steps=0;while(s.searching&&steps<40){s=call({op:'step',revision:1,budgetMs:18});steps++;}
  show('4. settle:true with solver 2 after 40 steps',{state:s.state,searching:s.searching,phase:s.phase,hasFill:!!s.solution});
}
