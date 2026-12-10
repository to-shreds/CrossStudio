// Checksum and extension decoding follows CrossWeb's PUZ reader. Solving accepts rectangular grids.
import { finish, slots } from './formats.js';
const HEADER = 52;
const MAGIC = new TextEncoder().encode('ACROSS&DOWN\0');
const MASK = new TextEncoder().encode('ICHEATED');
const decoder = new TextDecoder('utf-8', { fatal: true });
function u16(v, at) { return v[at] | v[at + 1] << 8; }
export function puzChecksum(bytes, seed = 0) {
    let c = seed;
    for (const b of bytes)
        c = (((c >>> 1) | ((c & 1) << 15)) + b) & 65535;
    return c;
}
function textChecksum(parts, seed = 0, notes = true) {
    let out = seed;
    for (let i = 0; i < 3; i++)
        if (parts[i].length)
            out = puzChecksum(Uint8Array.of(0), puzChecksum(parts[i], out));
    for (let i = 3; i < parts.length - 1; i++)
        out = puzChecksum(parts[i], out);
    const last = parts[parts.length - 1];
    if (notes && last.length)
        out = puzChecksum(Uint8Array.of(0), puzChecksum(last, out));
    return out;
}
function decodeText(value, unicode) {
    if (unicode)
        return decoder.decode(value);
    return Array.from(value, b => String.fromCharCode(b)).join('');
}
export function decodePuz(input) {
    if (input.length < HEADER || input.length > 8 * 1024 * 1024)
        throw new Error('Not a supported PUZ file.');
    if (MAGIC.some((b, i) => input[i + 2] !== b))
        throw new Error('Missing PUZ signature.');
    const width = input[44], height = input[45], count = u16(input, 46);
    if (Math.min(width, height) < 2 || Math.max(width, height) > 64)
        throw new Error('Unsupported PUZ dimensions.');
    if (u16(input, 48) !== 1)
        throw new Error('Diagramless PUZ files cannot be imported.');
    if (u16(input, 50) !== 0)
        throw new Error('Scrambled PUZ solutions must first be unlocked.');
    const n = width * height;
    if (input.length < HEADER + 2 * n)
        throw new Error('Truncated PUZ grid.');
    const version = String.fromCharCode(...input.subarray(24, 27));
    if (!/^([12])\./.test(version))
        throw new Error('Unsupported PUZ file version.');
    const unicode = version.startsWith('2.');
    const notes = !['1.0', '1.1', '1.2'].includes(version);
    const solution = input.subarray(HEADER, HEADER + n), fill = input.subarray(HEADER + n, HEADER + 2 * n);
    let offset = HEADER + 2 * n;
    const strings = [];
    for (let i = 0; i < count + 4; i++) {
        let end = offset;
        while (end < input.length && input[end] !== 0)
            end++;
        if (end === input.length)
            throw new Error('Truncated PUZ text.');
        strings.push(input.subarray(offset, end));
        offset = end + 1;
    }
    const cib = puzChecksum(input.subarray(44, 52));
    let total = puzChecksum(solution, cib);
    total = puzChecksum(fill, total);
    total = textChecksum(strings, total, notes);
    if (u16(input, 14) !== cib || u16(input, 0) !== total)
        throw new Error('PUZ file checksum mismatch.');
    const sums = [cib, puzChecksum(solution), puzChecksum(fill), textChecksum(strings, 0, notes)];
    for (let j = 0; j < 4; j++)
        if (input[16 + j] !== (MASK[j] ^ (sums[j] & 255)) || input[20 + j] !== (MASK[4 + j] ^ (sums[j] >>> 8)))
            throw new Error('PUZ section checksum mismatch.');
    const extensions = {};
    while (offset < input.length) {
        if (input.length - offset < 9)
            throw new Error('Truncated PUZ extension.');
        const key = String.fromCharCode(...input.subarray(offset, offset + 4));
        const length = u16(input, offset + 4), checksum = u16(input, offset + 6);
        offset += 8;
        if (offset + length >= input.length || input[offset + length] !== 0)
            throw new Error('Truncated or unclosed PUZ extension.');
        const value = input.subarray(offset, offset + length).slice();
        if (puzChecksum(value) !== checksum)
            throw new Error('PUZ extension checksum mismatch.');
        if (extensions[key])
            throw new Error(`Duplicate PUZ extension ${key}.`);
        extensions[key] = value;
        offset += length + 1;
    }
    const cells = Array(n).fill(''), circles = Array(n).fill(false);
    for (let i = 0; i < n; i++) {
        const c = solution[i];
        if (c === 46 || c === 58)
            cells[i] = '.';
        else if (c >= 65 && c <= 90)
            cells[i] = String.fromCharCode(c);
        else if (c === 45 || c === 32)
            cells[i] = '';
        else
            throw new Error(`Unsupported PUZ grid token ${i}.`);
        if (cells[i] === '.' && fill[i] !== 46 && fill[i] !== 58)
            throw new Error('PUZ solution and fill disagree on blocks.');
    }
    const numbered = slots(width, height, cells);
    if (numbered.length !== count)
        throw new Error('PUZ clues do not match the numbered grid.');
    const clues = {};
    for (let i = 0; i < count; i++)
        clues[numbered[i].key] = decodeText(strings[i + 3], unicode);
    const grbs = extensions.GRBS, rtbl = extensions.RTBL, gext = extensions.GEXT;
    if (grbs) {
        if (grbs.length !== n)
            throw new Error('PUZ rebus grid has incorrect dimensions.');
        const tokens = new Map();
        if (rtbl)
            for (const field of decodeText(rtbl, unicode).split(';')) {
                if (!field.trim())
                    continue;
                const colon = field.indexOf(':');
                if (colon < 1)
                    throw new Error('Invalid PUZ rebus table.');
                const raw = field.slice(0, colon).trim(), value = field.slice(colon + 1);
                if (!/^\d+$/.test(raw) || !/^[A-Z]{2,12}$/.test(value))
                    throw new Error('Invalid PUZ rebus value.');
                const key = Number(raw);
                if (tokens.has(key))
                    throw new Error('Duplicate PUZ rebus value.');
                tokens.set(key, value);
            }
        for (let i = 0; i < n; i++)
            if (grbs[i] > 0) {
                const token = tokens.get(grbs[i] - 1);
                if (!token || cells[i] === '.')
                    throw new Error('PUZ rebus grid does not match the rebus table.');
                cells[i] = token;
            }
    }
    if (gext) {
        if (gext.length !== n)
            throw new Error('PUZ circle flags have incorrect dimensions.');
        for (let i = 0; i < n; i++)
            circles[i] = cells[i] !== '.' && (gext[i] & 0x80) !== 0;
    }
    delete extensions.GRBS;
    delete extensions.RTBL;
    delete extensions.GEXT;
    const doc = { width, height, cells, circles,
        title: decodeText(strings[0], unicode), author: decodeText(strings[1], unicode),
        copyright: decodeText(strings[2], unicode), notes: decodeText(strings[strings.length - 1], unicode), clues, extensions };
    return finish({ ...doc, circles: circles.flatMap((v, i) => v ? [i] : []) });
}
