// Item 6. Which locked answers of fixtures/bench-1.1/constrained.json are outside each profile
// (the engines accept a fully locked answer whatever the profile; the evaluator's impossibility
// check draws every answer's words from the profile list alone).
import {engine,banned,REPO,data} from './lib.mjs';
import fs from 'node:fs';
const call=engine();
const set=JSON.parse(fs.readFileSync(REPO+'/fixtures/bench-1.1/constrained.json','utf8'));
const el=(words,extra)=>new Map(call({op:'eligibility',words,banned,...extra}).words.map(r=>[r.word,r.eligible]));
const tally={};
for(const c of set.cases){
  tally[c.kind+' '+c.size]=(tally[c.kind+' '+c.size]||0)+1;
  if(!c.locked)continue;
  const fam=el(c.locked,{familiarOnly:true,advanced:true}),cur=el(c.locked,{profile:'curated',advanced:true}),cle=el(c.locked,{advanced:true});
  const out=c.locked.filter(w=>!fam.get(w)||!cur.get(w)||!cle.get(w)).map(w=>w+'['+(fam.get(w)?'':'-Familiar')+(cur.get(w)?'':'-Curated')+(cle.get(w)?'':'-Clean')+']');
  console.log(c.id.padEnd(22),c.kind,c.source,'locked',c.locked.length,out.length?'outside: '+out.join(' '):'all inside every profile');
}
console.log(JSON.stringify(tally));
const req=set.cases.filter(c=>c.required);
console.log('required cases',req.length,'entries that are objects (pins):',req.flatMap(c=>c.required).filter(r=>typeof r!=='string').length,'duplicates:',req.filter(c=>new Set(c.required).size!==c.required.length).length,'custom:',JSON.stringify(req.filter(c=>c.customRequired).map(c=>[c.id,c.customRequired])));
// the conflict case: the dead crossing, and whether a score correction would revive it
const conflict=set.cases.find(c=>c.kind==='conflict');
const corr=data('score-corrections.txt').split(/\r?\n/).filter(l=>l&&!l.startsWith('#')).map(l=>l.split(';')[0]);
const all=data('wordlist.txt').split(/\r?\n/).filter(Boolean).map(l=>l.split(';')).map(([w,s])=>[w,Number(s)]);
const rows=conflict.rows,n=rows.length,w=rows[0].length;
for(let y=0;y<n;y++)for(let x=0;x<w;x++){
  if(rows[y][x]==='#')continue;
  for(const [dx,dy] of [[1,0],[0,1]]){
    const px=x-dx,py=y-dy;if(px>=0&&py>=0&&rows[py][px]!=='#')continue;
    let s='',xx=x,yy=y;while(xx<w&&yy<n&&rows[yy][xx]!=='#'){s+=rows[yy][xx];xx+=dx;yy+=dy;}
    if(s.length<3)continue;
    const fixed=s.replace(/[^A-Z]/g,'').length;if(fixed<2||fixed===s.length)continue;
    const re=new RegExp('^'+s.replace(/[^A-Z]/g,'.')+'$');
    const m50=all.filter(([word,score])=>score>=50&&re.test(word)).length,m40=all.filter(([word,score])=>score>=40&&re.test(word)).length,mc=corr.filter(word=>re.test(word));
    if(m50===0)console.log('conflict dead crossing at',[y,x],dx?'Across':'Down',s.replace(/[^A-Z]/g,'.'),'matches at 50+:',m50,'at 40+ (Broader):',m40,'score corrections:',mc.length);
  }
}
