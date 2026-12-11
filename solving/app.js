import { sources } from './sources.js';
import { decodePuz } from './puz.js';
import { fromIpuz, puzzleKey } from './formats.js';
import { byReference, download, listSaved, enterLetter, changeSaved } from './library.js';

const $ = id => document.getElementById(id);
const say = text => { $('message').textContent = text; };
function element(tag,text) {
  const node = document.createElement(tag);
  if (text !== undefined) node.textContent = text;
  return node;
}
function button(name, action) {
  const node = element('button',name);
  node.onclick = action;
  return node;
}
let disabled = [];
try { const saved=JSON.parse(localStorage.getItem('solve-disabled') || '[]'); if (Array.isArray(saved)) disabled=saved; } catch {}
let view = 'recent', page = 1, current, entry, at, rebus = false, operation;
const enabled = () => sources.filter(s => !disabled.includes(s.id));
function begin() {
  operation?.abort(); operation = new AbortController();
  return operation.signal;
}
function problem(signal,error) {
  if (!signal.aborted) say(error.message || 'Could not load this puzzle.');
}
function setSources() {
  const previously=$('source').value;
  $('source').textContent='';
  if (view !== 'archive') $('source').add(new Option('All enabled sources',''));
  for (const s of enabled()) $('source').add(new Option(s.name,s.id));
  if ([...$('source').options].some(o=>o.value===previously)) $('source').value=previously;
}
function selectedSources() { return enabled().filter(s => !$('source').value || s.id===$('source').value); }
function row(title,detail) {
  const article=element('article'), label=element('div');
  article.className='row'; label.append(element('strong',title),element('small',detail));
  article.append(label); $('items').append(article);
  return article;
}
async function retrieve(item,signal) {
  const provider = sources.find(s=>s.id===item.source);
  const existing=await byReference(item);
  if (existing || signal.aborted) return existing;
  const puzzle=await provider.load(item,signal);
  if (signal.aborted) return;
  return download(puzzle,item);
}
async function getItem(item,open) {
  const signal=begin(); say('Downloading '+item.title+'…');
  try {
    const saved=await retrieve(item,signal);
    if (!saved || signal.aborted) return;
    if (open) openPuzzle(saved);
    else { await render(); say('Available offline: '+saved.puzzle.title); }
  } catch(error) { problem(signal,error); }
}
async function render() {
  const signal=begin();
  const remote=view==='recent'||view==='archive';
  current=null; $('solver').hidden=true; $('library').hidden=false;
  $('settings').hidden=view!=='manage'; $('filters').hidden=!remote; $('paging').hidden=true;
  $('items').textContent=''; say('');
  for (const b of document.querySelectorAll('nav button')) b.setAttribute('aria-current',String(b.id===view));
  if (view==='manage') {
    $('sources').textContent='';
    for (const s of sources) {
      const label=element('label'), box=element('input'); box.type='checkbox'; box.checked=!disabled.includes(s.id);
      box.onchange=()=>{
        disabled=box.checked?disabled.filter(id=>id!==s.id):[...disabled,s.id];
        try { localStorage.setItem('solve-disabled',JSON.stringify(disabled)); } catch { say('Source preferences could not be saved.'); }
        setSources();
      };
      label.append(box,document.createTextNode(' '+s.name)); $('sources').append(label);
    }
    return;
  }
  try {
    const saved=await listSaved();
    if (signal.aborted) return;
    if (!remote) {
      const visible=saved.filter(s=>view==='favorites'?s.favorite:view==='completed'?s.completed:true).sort((a,b)=>b.updated-a.updated);
      for (const item of visible) {
        const p=item.puzzle;
        const line=row(p.title,[p.author,p.width+' × '+p.height,item.completed?'Completed':'Downloaded'].filter(Boolean).join(' · '));
        line.append(button('Open',()=>openPuzzle(item)));
      }
      if (!visible.length) say('No '+(view==='downloads'?'downloaded puzzles':view==='completed'?'completed puzzles':'favorites')+' yet.');
      return;
    }
    const providers=selectedSources();
    if (!providers.length) { say('Enable a puzzle source in Sources.'); return; }
    const cached=new Map(saved.flatMap(r=>r.refs.map(ref=>[ref,r])));
    say('Loading puzzle archive…');
    const results=await Promise.allSettled(providers.map(s=>s.list(page,signal)));
    if (signal.aborted) return;
    let items=[], maxPage=0;
    const failures=[];
    results.forEach((result,i)=>{
      if (result.status==='rejected') failures.push(providers[i].name);
      else {
        items.push(...(view==='recent'?result.value.items.slice(0,8):result.value.items));
        maxPage=Math.max(maxPage,result.value.pages);
      }
    });
    items.sort((a,b)=>b.date.localeCompare(a.date));
    for (const item of items) {
      const source=sources.find(s=>s.id===item.source), existing=cached.get(item.source+'/'+item.id);
      const line=row(item.title,[item.date,source.name,existing?.completed?'Completed':existing?'Downloaded':''].filter(Boolean).join(' · '));
      line.append(button(existing?'Open':'Solve',()=>getItem(item,true)));
      if (!existing) line.append(button('Download',()=>getItem(item,false)));
    }
    if (view==='archive') {
      $('paging').hidden=false; $('page').textContent='Page '+page+(maxPage?' of '+maxPage:'');
      $('prev').disabled=page<=1; $('next').disabled=page>=maxPage;
    }
    say(failures.length?'Unavailable: '+failures.join(', ')+'. Downloads are available offline.':items.length?'':'No supported puzzles on this page.');
  } catch(error) { problem(signal,error); }
}
for (const name of ['recent','archive','downloads','favorites','completed','manage']) $(name).onclick=()=>{
  view=name; page=1; setSources(); void render();
};
$('source').onchange=()=>{ page=1; void render(); };
$('prev').onclick=()=>{page--;void render();}; $('next').onclick=()=>{page++;void render();};
$('random').onclick=async()=>{
  const choices=selectedSources(); if (!choices.length) { say('Enable a puzzle source in Sources.'); return; }
  const signal=begin(), source=choices[Math.floor(Math.random()*choices.length)];
  say('Choosing a puzzle…');
  try {
    const first=await source.list(1,signal);
    const target=1+Math.floor(Math.random()*Math.max(1,first.pages));
    const selected=target===1?first:await source.list(target,signal);
    const pool=selected.items.length?selected.items:first.items;
    if (!pool.length) throw new Error('This archive has no available puzzles.');
    if (!signal.aborted) await getItem(pool[Math.floor(Math.random()*pool.length)],true);
  } catch(error) { problem(signal,error); }
};
$('file').onchange=async event=>{
  const file=event.target.files?.[0]; event.target.value=''; if (!file) return;
  const signal=begin();
  try {
    if(file.size>8*1024*1024) throw new Error('Choose a file smaller than 8 MB.');
    const puzzle=/\.puz$/i.test(file.name)?decodePuz(new Uint8Array(await file.arrayBuffer())):fromIpuz(JSON.parse(await file.text()));
    if (signal.aborted) return;
    const saved=await download(puzzle,{source:'file',id:await puzzleKey(puzzle)});
    if (!signal.aborted) openPuzzle(saved);
  } catch(error) { problem(signal,error); }
};
function openPuzzle(saved) {
  begin(); current=saved; $('library').hidden=true; $('solver').hidden=false; say('');
  const p=saved.puzzle; document.title=p.title+' · Solve'; $('title').textContent=p.title;
  const source=sources.find(s=>s.id===saved.source);
  $('credit').textContent=[p.author,source?.name,p.copyright,saved.date].filter(Boolean).join(' · ');
  $('notes').textContent=p.notes; $('board').style.gridTemplateColumns='repeat('+p.width+',minmax(0,1fr))';
  $('board').textContent=''; $('clues').textContent='';
  const numbers=new Map(p.entries.map(e=>[e.indexes[0],e.number]));
  p.cells.forEach((token,i)=>{
    if (token==='.') { const block=element('span'); block.className='block'; $('board').append(block); return; }
    const cell=button('',()=>selectCell(i,true));
    cell.setAttribute('role','gridcell'); cell.append(element('small',numbers.get(i)??''),element('span',saved.answers[i]));
    if(p.circles.includes(i)) cell.classList.add('circle');
    $('board').append(cell);
  });
  p.entries.forEach((e,i)=>$('clues').add(new Option(e.number+' '+e.dir+' · '+e.text,String(i))));
  entry=p.entries.find(e=>e.indexes.some(i=>!saved.answers[i]))??p.entries[0];
  at=entry.indexes.find(i=>!saved.answers[i])??entry.indexes[0];
  rebus=false; refreshBoard();
}
function refreshBoard() {
  const p=current.puzzle;
  for (const [i,node] of Array.from($('board').children).entries()) {
    if(p.cells[i]==='.') continue;
    node.lastChild.textContent=current.answers[i]; node.classList.toggle('here',i===at); node.classList.toggle('word',entry.indexes.includes(i));
    node.setAttribute('aria-label','Row '+(1+Math.floor(i/p.width))+', column '+(1+i%p.width)+', '+(current.answers[i]||'empty'));
  }
  $('clues').value=String(p.entries.indexOf(entry)); $('clue').textContent=entry.number+' '+entry.dir+' · '+entry.text;
  $('direction').textContent=entry.dir; $('ink').value=rebus?current.answers[at]:'';
  $('ink').placeholder=rebus?'Rebus':current.answers[at]||'Letter';
  $('rebus').textContent=rebus?'Save rebus':'Enter rebus'; $('star').textContent=current.favorite?'Remove favorite':'Add favorite';
  $('solve-status').textContent=current.completed?'Puzzle completed.':current.answers.filter(Boolean).length+' of '+p.cells.filter(t=>t!=='.').length+' squares filled';
}
function selectCell(i,focus=false) {
  const choices=current.puzzle.entries.filter(e=>e.indexes.includes(i));
  if (!choices.length) return;
  entry=(i===at?choices.find(e=>e!==entry):choices.find(e=>e.dir===entry.dir))??choices[0];
  at=i; rebus=false; refreshBoard(); if(focus) $('ink').focus();
}
function shiftClue(delta) {
  const all=current.puzzle.entries;
  entry=all[(all.indexOf(entry)+delta+all.length)%all.length]; at=entry.indexes[0]; rebus=false; refreshBoard();
}
function write(value,advance) {
  const saved=current,key=saved.key,index=at;
  saved.answers[index]=value;
  saved.completed=saved.puzzle.cells.every((c,i)=>c==='.'||c===saved.answers[i]) ? saved.completed??Date.now() : null;
  if (advance) {
    const next=entry.indexes[entry.indexes.indexOf(at)+1];
    if (next!==undefined) at=next;
    else if (!saved.completed) shiftClue(1);
  }
  refreshBoard();
  void enterLetter(key,index,value).catch(e=>{if(current?.key===key)say('Could not save this move: '+e.message);});
}
$('clues').onchange=()=>{entry=current.puzzle.entries[Number($('clues').value)];at=entry.indexes[0];rebus=false;refreshBoard();};
$('last-clue').onclick=()=>shiftClue(-1); $('next-clue').onclick=()=>shiftClue(1);
$('direction').onclick=()=>selectCell(at,true);
$('ink').oninput=()=>{
  const value=$('ink').value.toUpperCase().replace(/[^A-Z0-9]/g,'');
  if (rebus) { $('ink').value=value; return; }
  if(value) write(value[0],true);
};
$('ink').onkeydown=event=>{
  if(!current) return;
  if(event.key==='Backspace' && !rebus) {
    event.preventDefault();
    if(!current.answers[at]) at=entry.indexes[Math.max(0,entry.indexes.indexOf(at)-1)];
    write('',false);
  } else if (event.key==='Enter') { event.preventDefault(); if(rebus) $('rebus').click(); else shiftClue(1); }
  else if (event.key.startsWith('Arrow')) {
    const w=current.puzzle.width, x=at%w;
    const to={ArrowLeft:x?at-1:-1,ArrowRight:x+1<w?at+1:-1,ArrowUp:at-w,ArrowDown:at+w}[event.key];
    if (current.puzzle.cells[to] && current.puzzle.cells[to]!=='.') {event.preventDefault();selectCell(to,true);}
  }
};
$('rebus').onclick=()=>{
  if(rebus) { const value=$('ink').value.toUpperCase().replace(/[^A-Z0-9]/g,''); rebus=false; write(value,Boolean(value)); }
  else { rebus=true;refreshBoard();$('ink').focus();$('ink').select(); }
};
$('star').onclick=async()=>{
  const key=current.key;
  try { const saved=await changeSaved(key,row=>{row.favorite=!row.favorite;}); if(current?.key===key) {current.favorite=saved.favorite;refreshBoard();} }
  catch(e) {say(e.message);}
};
$('back').onclick=()=>{document.title='Puzzle library';view='downloads';setSources();void render();};
if(location.hostname==='appassets.androidplatform.net') $('construction').hidden=true;
else if ('serviceWorker' in navigator) navigator.serviceWorker.register('./sw.js').catch(()=>say('Offline reopening is unavailable in this browser.'));
if (!navigator.onLine) view='downloads';
setSources(); void render();
