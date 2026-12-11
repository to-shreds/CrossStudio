// This scope contains only the public application shell. Puzzle records live in this user's IndexedDB.
const version='crossword-solving-shell-v1';
const shell=['index.html','style.css','app.js','library.js','puz.js','formats.js','sources.js'];
const urls=shell.map(path=>new URL(path,self.registration.scope).href);
self.addEventListener('install',event=>event.waitUntil((async()=>{
  const cache=await caches.open(version);
  await Promise.all(urls.map(async url=>{
    const response=await fetch(url,{redirect:'error',cache:'reload'});
    if (!response.ok) throw new Error('Could not cache the solving screen.');
    await cache.put(url,response);
  }));
  await self.skipWaiting();
})()));
self.addEventListener('activate',event=>event.waitUntil((async()=>{
  for(const key of await caches.keys()) if(key.startsWith('crossword-solving-shell-') && key!==version) await caches.delete(key);
  await self.clients.claim();
})()));
self.addEventListener('fetch',event=>{
  if(event.request.method!=='GET') return;
  const url=event.request.url===self.registration.scope ? urls[0] : event.request.url;
  if(!urls.includes(url)) return;
  event.respondWith(caches.open(version).then(async cache=>(await cache.match(url))??fetch(event.request)));
});
