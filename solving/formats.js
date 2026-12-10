// Solving documents carry their own solutions and never enter the constructor's fill engine.
export function slots(width, height, cells) {
  const result = [];
  let number = 0;
  for (let at = 0; at < cells.length; at++) {
    if (cells[at] === '.') continue;
    const x = at % width;
    const across = (x === 0 || cells[at - 1] === '.') && x + 1 < width && cells[at + 1] !== '.';
    const down = (at < width || cells[at - width] === '.') && at + width < cells.length && cells[at + width] !== '.';
    if (across || down) number++;
    for (const dir of ['Across', 'Down']) {
      if (dir === 'Across' ? !across : !down) continue;
      const indexes = [];
      for (let i = at; i < width * height && cells[i] !== '.'; i += dir === 'Across' ? 1 : width) {
        indexes.push(i);
        if (dir === 'Across' && i % width === width - 1) break;
      }
      result.push({ number, dir, indexes, key: dir[0] + number });
    }
  }
  return result;
}

function dimensions(width, height) {
  if (![width,height].every(n => Number.isInteger(n) && n >= 2 && n <= 64))
    throw new Error('Unsupported grid dimensions.');
}

export function finish({ width, height, cells, clues, title, author, copyright, notes, circles }) {
  dimensions(width,height);
  if (cells.length !== width * height || cells.some(c => c !== '.' && !/^[A-Z0-9]{1,16}$/.test(c)))
    throw new Error('This puzzle needs a complete solution to track completion.');
  const entries = slots(width,height,cells);
  const covered = new Set();
  for (const entry of entries) {
    const clue = clues[entry.key];
    if (typeof clue !== 'string' || !clue.trim()) throw new Error('Missing clue for ' + entry.number + ' ' + entry.dir + '.');
    entry.text = clue;
    for (const i of entry.indexes) covered.add(i);
  }
  if (!entries.length || covered.size !== cells.filter(t => t !== '.').length || Object.keys(clues).length !== entries.length)
    throw new Error('Clue numbering does not match the grid.');
  return { width, height, cells, entries, circles: circles ?? [], title: title || 'Untitled puzzle',
    author: author || '', copyright: copyright || '', notes: notes || '' };
}

export function fromPrinceton(item, rows, authors) {
  if (!Array.isArray(rows) || !rows.length || rows.length > 4096 || !Array.isArray(authors))
    throw new Error('The archive returned an invalid puzzle.');
  let width = 0, height = 0;
  for (const row of rows) {
    if (typeof row.is_across !== 'boolean' || ![row.x,row.y].every(n => Number.isInteger(n) && n >= 0) ||
        typeof row.answer !== 'string' || !/^[a-z0-9]{2,64}$/i.test(row.answer)) throw new Error('Unsupported archive entry.');
    width = Math.max(width,row.x + (row.is_across ? row.answer.length : 1));
    height = Math.max(height,row.y + (row.is_across ? 1 : row.answer.length));
  }
  dimensions(width,height);
  const cells = Array(width * height).fill('.'), starts = new Map(), circles = new Set();
  for (const row of rows) {
    const start = row.y * width + row.x;
    starts.set(start + '/' + (row.is_across ? 'Across' : 'Down'),row);
    [...row.answer.toUpperCase()].forEach((letter,i) => {
      const at = start + i * (row.is_across ? 1 : width);
      if (cells[at] !== '.' && cells[at] !== letter) throw new Error('Two crossing answers disagree.');
      cells[at] = letter;
      if (/[a-z]/.test(row.answer[i])) circles.add(at);
    });
  }
  const clues = {};
  for (const slot of slots(width,height,cells)) {
    const row = starts.get(slot.indexes[0] + '/' + slot.dir);
    if (!row || row.answer.length !== slot.indexes.length) throw new Error('The published answers do not fit their slots.');
    clues[slot.key] = row.clue;
  }
  if (rows.length !== Object.keys(clues).length) throw new Error('The published clue count does not match.');
  for (const circle of item.circles ?? []) {
    const at = circle.y * width + circle.x;
    if (Number.isInteger(at) && at >= 0 && at < cells.length) circles.add(at);
  }
  return finish({ width,height,cells,clues,circles:[...circles],title:item.title,author:authors.map(a=>[a.first_name,a.last_name].filter(Boolean).join(' ')).join(' / '),copyright:'The Daily Princetonian' });
}

export function fromIpuz(data) {
  const { width, height } = data.dimensions ?? {};
  dimensions(width,height);
  if (!Array.isArray(data.kind) || !data.kind.some(k => /^https?:\/\/ipuz\.org\/crossword#1$/.test(k)) ||
      !Array.isArray(data.solution) || data.solution.length !== height || !Array.isArray(data.puzzle) || data.puzzle.length !== height)
    throw new Error('Choose an American-style IPUZ with a solution.');
  const cells = [], circles = [], clues = {};
  for (let y = 0; y < height; y++) {
    if (data.solution[y]?.length !== width || data.puzzle[y]?.length !== width) throw new Error('Invalid IPUZ row.');
    for (let x = 0; x < width; x++) {
      const cell = data.puzzle[y][x], answer = data.solution[y][x], style = typeof cell?.style === 'string' ? data.styles?.[cell.style] : cell?.style;
      if (style?.barred || cell === null) throw new Error('Barred and irregular puzzles require their original solver.');
      if (style?.shapebg === 'circle') circles.push(cells.length);
      cells.push((cell?.cell ?? cell) === (data.block ?? '#') ? '.' : String(answer?.value ?? answer ?? '').toUpperCase());
    }
  }
  for (const dir of ['Across','Down']) {
    for (const row of data.clues?.[dir] ?? []) {
      const number = Array.isArray(row) ? row[0] : row.number, text = Array.isArray(row) ? row[1] : row.clue;
      clues[dir[0] + number] = text;
    }
  }
  return finish({ ...data,width,height,cells,clues,circles });
}

export async function puzzleKey(p) {
  const normalized = [p.width,p.height,p.cells,p.entries.map(e => [e.key,e.text.trim().normalize('NFC')])];
  const digest = await crypto.subtle.digest('SHA-256',new TextEncoder().encode(JSON.stringify(normalized)));
  return Array.from(new Uint8Array(digest), n => n.toString(16).padStart(2,'0')).join('');
}
