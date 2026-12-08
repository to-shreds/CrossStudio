// Exact feasibility search over the same Crosshare WordDB. This never estimates
// that a grid is fillable: only a complete independently checked witness is emitted.
const WitnessFinder = (()=>{
  const DB=registry.WordDB;
  let cachedDb=null;
  let lengths=new Map();
  const MASK30=(1n<<30n)-1n;
  const hexCounts=[0,1,1,2,1,2,2,3,1,2,2,3,2,3,3,4];
  const QUALITY_WEIGHT=0.15,HIGH_QUALITY=55;
  function fromBits(bits) {
    let n=0n;
    for(let i=bits.length-1;i>=0;i--)n=(n<<30n)|BigInt(bits[i]);
    return n;
  }
  function data(n) {
    if(cachedDb!==DB.wordDB){cachedDb=DB.wordDB;lengths=new Map();}
    if(lengths.has(n))return lengths.get(n);
    const ws=DB.wordDB.words[n]||[];
    const byWord=new Map(ws.map((w,i)=>[w[0],i]));
    const entry={words:ws,byWord,full:(1n<<BigInt(ws.length))-1n,masks:new Map(),length:n};
    lengths.set(n,entry);return entry;
  }
  function mask(d,p,c) {
    const key=p*26+c;
    if(!d.masks.has(key))d.masks.set(key,fromBits(DB.wordDB.bitmaps[d.length+String.fromCharCode(c+65)+p]||[0]));
    return d.masks.get(key);
  }
  function active(domain) {
    const result=[];let offset=0;
    while(domain){let part=Number(domain&MASK30);while(part){const low=part&-part;result.push(offset+31-Math.clz32(low));part^=low;}domain>>=30n;offset+=30;}
    return result;
  }
  // Index of the single set bit of a one-word domain, without a full binary string.
  function bitIndex(x) {
    const s=x.toString(32);
    return (s.length-1)*5+31-Math.clz32(parseInt(s[0],32));
  }
  return class WitnessFinder {
    static data(n){return data(n);}
    static mask(d,p,c){return mask(d,p,c);}
    static active(domain){return active(domain);}
    constructor(cells,slots,warm,random,onResult,ordering=null,hooks=null) {
      this.cells=cells;this.slots=slots;this.random=random;this.onResult=onResult;this.ordering=ordering;this.hooks=hooks;
      this.kind='witness';this.completed=false;this.candidateVisits=0;this.nodes=0;
      this.countCache=new Map();this.fixed=[];this.domains=[];this.crosses=slots.map(()=>[]);
      this.same=new Map();this.db=slots.map(s=>data(s.expandedLength||s.cells.length));this.warmWords=[];
      const byCell=new Map(),fixedWords=new Set();let fixedConflict=false;
      slots.forEach((slot,a)=>{
        const word=slot.cells.map(i=>cells[i]).join('');
        const fixed=!word.includes(' ');this.fixed.push(fixed);
        if(fixed){if(fixedWords.has(word))fixedConflict=true;fixedWords.add(word);}
        const bitmap=DB.matchingBitmap(word);
        this.domains.push(fixed?1n:bitmap===null?this.db[a].full:fromBits(bitmap));
        this.warmWords.push(warm&&warm.length===cells.length?slot.cells.map(i=>warm[i]).join(''):null);
        const n=slot.expandedLength||slot.cells.length;if(!this.same.has(n))this.same.set(n,[]);this.same.get(n).push(a);
        slot.cells.forEach((cell,p)=>{if(cells[cell].length>1)return;const offset=slot.offsets?slot.offsets[p]:p;if(!byCell.has(cell))byCell.set(cell,[]);byCell.get(cell).push([a,offset]);});
      });
      for(const refs of byCell.values())if(refs.length===2){const [[a,p],[b,q]]=refs;this.crosses[a].push([b,p,q]);this.crosses[b].push([a,q,p]);}
      for(let a=0;a<slots.length;a++)if(!this.fixed[a])for(const word of fixedWords){const i=this.db[a].byWord.get(word);if(i!==undefined)this.domains[a]&=~(1n<<BigInt(i));}
      // A search that excludes Discouraged answers proves, when exhausted, that the grid needs one.
      if(ordering&&ordering.excludeDiscouraged)for(let a=0;a<slots.length;a++)if(!this.fixed[a])for(const word of ordering.discouraged){const i=this.db[a].byWord.get(word);if(i!==undefined)this.domains[a]&=~(1n<<BigInt(i));}
      // Editorial policy searches may narrow a slot (for example to answers containing a missing letter).
      if(hooks&&hooks.domainMasks)for(const [a,m] of hooks.domainMasks)if(!this.fixed[a])this.domains[a]&=m;
      this.generator=fixedConflict?this.empty():this.search(this.domains,slots.map((_,i)=>i).filter(i=>!this.fixed[i]));
    }
    *empty(){return null;}
    qualities(a) {
      const d=this.db[a];
      if(!d.quality){d.quality=new Uint8Array(d.words.length);d.words.forEach((w,i)=>{d.quality[i]=this.ordering.quality(w[0]);});}
      return d.quality;
    }
    tiers(a) {
      const d=this.db[a];
      if(!d.tier){d.tier=new Int8Array(d.words.length);d.words.forEach((w,i)=>{d.tier[i]=this.ordering.tier(w[0]);});}
      return d.tier;
    }
    count(n) {
      if(this.countCache.has(n))return this.countCache.get(n);
      const str=n.toString(16);let total=0;
      for(let i=0;i<str.length;i++){const c=str.charCodeAt(i);total+=hexCounts[c<=57?c-48:c-87];}
      if(this.countCache.size>4096)this.countCache.clear();
      this.countCache.set(n,total);return total;
    }
    *propagate(ds,changed) {
      const queue=changed.slice(),queued=new Set(changed),singletons=new Set();
      for(let pos=0;pos<queue.length;pos++){
        if((pos&7)===0)yield;
        const a=queue[pos];queued.delete(a);
        if(this.fixed[a])continue;
        const da=ds[a];if(da===0n)return false;
        if((da&(da-1n))===0n&&!singletons.has(a)){
          singletons.add(a);
          for(const b of this.same.get(this.slots[a].expandedLength||this.slots[a].cells.length)){
            if(b===a||this.fixed[b]||!(ds[b]&da))continue;
            ds[b]&=~da;if(ds[b]===0n)return false;
            if(!queued.has(b)){queue.push(b);queued.add(b);}
          }
        }
        for(const [b,p,q] of this.crosses[a]){
          if(this.fixed[b])continue;
          let allowed=0;
          for(let c=0;c<26;c++)if(da&mask(this.db[a],p,c))allowed|=1<<c;
          if(allowed===0x3ffffff)continue;
          let supported=0n;
          while(allowed){const low=allowed&-allowed;const c=31-Math.clz32(low);supported|=mask(this.db[b],q,c);allowed^=low;}
          const next=ds[b]&supported;
          if(next!==ds[b]){
            if(next===0n)return false;
            ds[b]=next;if(!queued.has(b)){queue.push(b);queued.add(b);}
          }
        }
      }
      return true;
    }
    *search(ds,changed) {
      this.nodes++;yield;
      if(!(yield* this.propagate(ds,changed)))return null;
      // Optional sound pruning and acceptance for policy searches; absent in every legacy search.
      const hooks=this.hooks;
      if(hooks&&hooks.prune&&!hooks.prune(ds,this))return null;
      let a=-1,bestCount=Infinity,bestDegree=-1;
      const counts=ds.map((d,i)=>this.fixed[i]?1:this.count(d));
      for(let i=0;i<ds.length;i++){
        if(this.fixed[i]||counts[i]===1)continue;
        const degree=this.crosses[i].filter(([b])=>counts[b]>1).length;
        if(counts[i]<bestCount||(counts[i]===bestCount&&degree>bestDegree)){a=i;bestCount=counts[i];bestDegree=degree;}
      }
      if(a<0)return hooks&&hooks.accept&&!hooks.accept(ds,this)?null:ds;
      const choices=active(ds[a]);
      for(let i=choices.length-1;i>0;i--){const j=Math.floor(this.random()*(i+1));const x=choices[i];choices[i]=choices[j];choices[j]=x;}
      const promise=i=>{
        const word=this.db[a].words[i][0];let value=0;
        for(const [b,p,q] of this.crosses[a])if(!this.fixed[b])value+=Math.log2(1+this.count(ds[b]&mask(this.db[b],q,word.charCodeAt(p)-65)));
        return value;
      };
      let ordered;
      if(this.ordering&&this.ordering.quality){
        // Advanced: half of the 128 first-tried candidates are drawn from well-scored answers and
        // half from all answers, both in the seeded shuffle order, so fills still vary by seed and
        // flexible words stay available. The sample is ranked by crossing flexibility plus quality.
        const q=this.qualities(a),high=[],rest=[];
        for(const i of choices)(q[i]>=HIGH_QUALITY?high:rest).push(i);
        const take=Math.min(64,high.length),fill=128-take;
        const sample=high.slice(0,take).concat(rest.slice(0,fill)).map(i=>[i,promise(i)+QUALITY_WEIGHT*q[i]]).sort((x,y)=>y[1]-x[1]);
        ordered=sample.map(x=>x[0]).concat(high.slice(take),rest.slice(fill));
      }else{
        const sample=choices.slice(0,128).map(i=>[i,promise(i)]).sort((x,y)=>y[1]-x[1]);
        ordered=sample.map(x=>x[0]).concat(choices.slice(128));
      }
      const preferred=this.db[a].byWord.get(this.warmWords[a]);
      if(preferred!==undefined){const p=ordered.indexOf(preferred);if(p>=0){ordered.splice(p,1);ordered.unshift(preferred);}}
      if(this.ordering&&this.ordering.tier){
        // Personal ratings: Preferred answers first, Discouraged only after every other option.
        const t=this.tiers(a),up=[],mid=[],down=[];
        for(const i of ordered)(t[i]>0?up:t[i]<0?down:mid).push(i);
        ordered=up.concat(mid,down);
      }
      for(const i of ordered){
        this.candidateVisits++;yield;
        if(hooks&&hooks.skip&&hooks.skip(a,this.db[a].words[i][0]))continue;
        const next=ds.slice();next[a]=1n<<BigInt(i);
        const token=hooks&&hooks.choose?hooks.choose(a,this.db[a].words[i][0]):null;
        const solved=yield* this.search(next,[a]);
        if(hooks&&hooks.unchoose)hooks.unchoose(token);
        if(solved)return solved;
      }
      return null;
    }
    // The answer in slot a for a search state (fixed slots keep their template word).
    wordOf(ds,a) {
      const slot=this.slots[a];
      if(this.fixed[a])return slot.cells.map(i=>this.cells[i]).join('');
      return this.db[a].words[bitIndex(ds[a])][0];
    }
    solutionOf(ds) {
      const solution=this.cells.slice();
      this.slots.forEach((slot,a)=>{
        if(this.fixed[a])return;
        const word=this.db[a].words[bitIndex(ds[a])][0];
        slot.cells.forEach((cell,p)=>{const offset=slot.offsets?slot.offsets[p]:p;const width=slot.widths?slot.widths[p]:1;solution[cell]=word.slice(offset,offset+width);});
      });
      return solution;
    }
    // Answers of this length that contain letter c anywhere (cached per length and letter).
    containsMask(a,c) {
      const d=this.db[a];
      if(!d.contains)d.contains=new Array(26);
      if(d.contains[c]===undefined){let m=0n;for(let p=0;p<d.length;p++)m|=mask(d,p,c);d.contains[c]=m;}
      return d.contains[c];
    }
    step(budgetMs=20) {
      if(this.completed)return;
      const start=Date.now();
      do {
        const next=this.generator.next();
        if(next.done){
          this.completed=true;
          if(next.value){
            const solution=this.cells.slice();
            this.slots.forEach((slot,a)=>{
              if(this.fixed[a])return;
              const id=next.value[a].toString(2).length-1;
              const word=this.db[a].words[id][0];
              slot.cells.forEach((cell,p)=>{const offset=slot.offsets?slot.offsets[p]:p;const width=slot.widths?slot.widths[p]:1;solution[cell]=word.slice(offset,offset+width);});
            });
            this.onResult(solution);
          }
          break;
        }
      }while(Date.now()-start<budgetMs);
    }
  };
})();
