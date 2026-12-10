import { puzzleKey } from './formats.js';

let opening;
function database() {
  if (!opening) opening = new Promise((resolve,reject) => {
    const request = indexedDB.open('crossword-solving-library',1);
    request.onupgradeneeded = () => {
      const store = request.result.createObjectStore('puzzles',{keyPath:'key'});
      store.createIndex('references','refs',{multiEntry:true,unique:true});
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => { opening = undefined; reject(request.error); };
  });
  return opening;
}
async function transaction(mode,run) {
  const db = await database();
  return new Promise((resolve,reject) => {
    const tx = db.transaction('puzzles',mode), store = tx.objectStore('puzzles');
    let result;
    tx.oncomplete = () => resolve(result);
    tx.onabort = () => reject(tx.error ?? new Error('The offline save failed.'));
    run(store,value => { result = value; });
  });
}
export const listSaved = () => transaction('readonly',(s,done) => {
  const req = s.getAll(); req.onsuccess = () => done(req.result);
});
export const byReference = item => transaction('readonly',(s,done) => {
  const req = s.index('references').get(item.source+'/'+item.id); req.onsuccess = () => done(req.result);
});
export async function download(puzzle, item) {
  const key = await puzzleKey(puzzle), ref = item.source+'/'+item.id;
  return transaction('readwrite',(store,done) => {
    const req = store.get(key);
    req.onsuccess = () => {
      const row = req.result ?? {key,puzzle,refs:[],source:item.source,date:item.date ?? '',link:item.link ?? '',
        answers:Array(puzzle.cells.length).fill(''),favorite:false,completed:null,updated:Date.now()};
      if (!row.refs.includes(ref)) row.refs.push(ref);
      store.put(row); done(row);
    };
  });
}
export function changeSaved(key,update) {
  return transaction('readwrite',(store,done) => {
    const req = store.get(key);
    req.onsuccess = () => {
      const row = req.result;
      if (!row) return;
      update(row);
      row.updated=Date.now(); store.put(row); done(row);
    };
  });
}
export function enterLetter(key,at,value) {
  return changeSaved(key,row => {
    if (row.puzzle.cells[at] === '.' || !/^[A-Z0-9]{0,16}$/.test(value)) return;
    row.answers[at]=value;
    const solved=row.puzzle.cells.every((cell,i)=>cell==='.' || cell===row.answers[i]);
    row.completed=solved ? row.completed ?? Date.now() : null;
  });
}
