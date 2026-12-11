import { fromPrinceton } from './formats.js';
import { decodePuz } from './puz.js';

export async function request(route, arg, signal) {
  const params = new URLSearchParams({ route, arg: String(arg) });
  const response = await fetch('/api/solve-source?' + params, { signal, credentials:'same-origin' });
  if (!response.ok) throw new Error('The puzzle source returned ' + response.status + '.');
  return response;
}

const pageSize = 20;
function princeton(id, name, mini) {
  let listing, loadedAt = 0;
  return { id, name, home: 'https://crossword.dailyprincetonian.com',
    async list(page, signal) {
      if (!listing || Date.now() - loadedAt > 300000) {
        const rows = await (await request('prince-index',mini,signal)).json();
        if (!Array.isArray(rows)) throw new Error('The Princetonian archive could not be read.');
        listing = rows.filter(row => typeof row.id === 'string' && row.title && row.date)
          .map(row => ({ source:id, id:row.id, title:row.title, date:row.date.slice(0,10) }))
          .sort((a,b) => b.date.localeCompare(a.date));
        loadedAt = Date.now();
      }
      return { items:listing.slice((page-1)*pageSize,page*pageSize), pages:Math.ceil(listing.length/pageSize) };
    },
    async load(item, signal) {
      const read = async route => (await request(route,item.id,signal)).json();
      const [clues,authors] = await Promise.all([read('prince-clues'),read('prince-authors')]);
      return fromPrinceton(item,clues,authors);
    },
  };
}

// Parse only link attributes in published post bodies. Source markup never enters the live document.
function entities(text) {
  return text.replace(/&(#x[\da-f]+|#\d+|amp|quot|apos|lt|gt|nbsp);/gi,(raw,entity) => {
    if (entity[0] === '#') {
      const n = entity[1] === 'x' ? parseInt(entity.slice(2),16) : Number(entity.slice(1));
      return n > 0 && n <= 0x10ffff ? String.fromCodePoint(n) : raw;
    }
    return ({amp:'&',quot:'"',apos:"'",lt:'<',gt:'>',nbsp:' '})[entity] ?? raw;
  });
}
const beq = { id:'beq', name:'Brendan Emmett Quigley', home:'https://brendanemmettquigley.com',
  async list(page,signal) {
    const res = await request('beq-index',page,signal), posts = await res.json();
    if (!Array.isArray(posts)) throw new Error('The constructor archive could not be read.');
    const items = [];
    for (const post of posts) {
      for (const match of (post.content?.rendered ?? '').matchAll(/<a\b[^>]*?\bhref\s*=\s*["']([^"']+)["']/gi)) {
        let url;
        try { url = new URL(entities(match[1]),this.home); } catch { continue; }
        if (!['brendanemmettquigley.com','www.brendanemmettquigley.com','beq.crosswordnexus.com'].includes(url.hostname) ||
            !/^\/files\/[^/]+\.puz$/i.test(url.pathname) || url.search) continue;
        const id = decodeURIComponent(url.pathname.slice(7));
        if (!items.some(i => i.id === id)) items.push({ source:this.id,id, legacy:url.hostname==='beq.crosswordnexus.com',
          title:entities(post.title.rendered),date:post.date.slice(0,10),link:post.link });
      }
    }
    const pages = Number(res.headers.get('X-WP-TotalPages'));
    return { items, pages:pages || (posts.length === pageSize ? page+1 : page) };
  },
  async load(item,signal) {
    const res = await request(item.legacy ? 'beq-legacy' : 'beq-file',item.id,signal);
    return decodePuz(new Uint8Array(await res.arrayBuffer()));
  },
};

const greene = {
  id:'greene',name:'Andrew Marc Greene',home:'https://www.greenehouse.com/a/puzzles/',
  async list(page,signal) {
    const html=await (await request('greene-index',page,signal)).text();
    const items=[];
    for (const item of html.matchAll(/<li\b[^>]*>([\s\S]*?)<\/li>/gi)) {
      const link=item[1].match(/<a\b[^>]*href=["']([a-z0-9_-]+\.puz)["'][^>]*>([\s\S]*?)<\/a>/i);
      if (!link) continue;
      const description=item[1].slice(0,link.index).replace(/<[^>]*>/g,'').split(/ -- |:| in $/)[0].trim();
      const title=entities(description || link[2]).replace(/^"|"$/g,'');
      items.push({source:this.id,id:link[1],title,date:'',link:this.home});
    }
    return {items,pages:1};
  },
  async load(item,signal) { return decodePuz(new Uint8Array(await (await request('greene-file',item.id,signal)).arrayBuffer())); },
};

export const sources = [princeton('prince-mini','Daily Princetonian minis and midis',true),
  princeton('prince','Daily Princetonian crosswords',false),beq,greene];
