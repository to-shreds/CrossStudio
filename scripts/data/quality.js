// Crossword Studio Advanced fill quality rule, version 1. Original project code.
// Inputs stay separate: a wordfreq-derived token model (CC BY-SA 4.0) and WordNet 3.0
// multiword lemmas (WordNet license). Both are combined with crossword entries only in
// memory. The score orders candidates that are already eligible; it never makes a word
// eligible or ineligible and never judges an answer the constructor typed.
function createQualityModel(tokenText, lemmaText) {
  const zipf = new Map(), lemmas = new Map();
  for (const raw of String(tokenText || '').split(/\r?\n/)) {
    const line = raw.trim();
    if (!line || line.startsWith('#')) continue;
    const [word, value] = line.split(';');
    const z = Number(value) / 10;
    if (!/^[A-Z]{1,21}$/.test(word) || !Number.isFinite(z) || z < 0 || z > 9) throw new Error('Invalid quality token model.');
    zipf.set(word, z);
  }
  for (const raw of String(lemmaText || '').split(/\r?\n/)) {
    const line = raw.trim();
    if (!line || line.startsWith('#')) continue;
    const parts = line.split(' ');
    if (parts.length < 2 || !parts.every(p => /^[A-Z]{1,21}$/.test(p))) throw new Error('Invalid phrase lemma list.');
    lemmas.set(parts.join(''), parts);
  }
  if (!zipf.size || !lemmas.size) throw new Error('Quality model is empty.');
  // Whole function words, never arbitrary one- and two-letter fragments.
  const shortWords = new Set('A I AN AS AT BY IN IS IT ME MY NO OF ON OR SO TO UP US WE'.split(' '));
  // A run-together answer that ends on an article, possessive or conjunction is usually a
  // fill-in-the-blank partial (ITSA, WHATA). Established WordNet phrases are exempt.
  const partialEnds = new Set('A AN THE MY YOUR HIS HER ITS OUR THEIR AND OR'.split(' '));
  // A known phrase is rarer than its rarest word; 0.5 Zipf is a deliberately mild discount.
  const RARE = 1.5, SEGMENT_CAP = 3.5, PHRASE_DISCOUNT = 0.5;
  // The arithmetic below runs for every word of a vocabulary. It reads these functions from here
  // and not through the global Math each time: where the host answers global names through an
  // interceptor (a Node vm context, which the tools and tests use) that lookup costs more than
  // the arithmetic. They are the same functions, so every value is the same.
  const imul = Math.imul, pow = Math.pow, log10 = Math.log10, round = Math.round, min = Math.min, max = Math.max;
  const VOWEL = /[AEIOUY]/;

  // ---- Segmentation ----
  // The rule (unchanged since version 1): the split with the lowest summed inverse frequency,
  // using the same conservative component rule as the Familiar gate: at least two components of
  // three or more letters, at most two short function words and at most four parts (five for
  // 16+ letters). Among splits of equal cost the one whose earliest differing part is shorter
  // wins. The sum is taken from the last part to the first, which fixes its rounding.
  //
  // It runs for most of the word list when a vocabulary is first built, so it works on numbers
  // only. A piece of the word is read as a number in base 27 (A is 1, Z is 26; eleven letters
  // fit a double exactly, so a token of up to 21 letters is one or two such numbers), and the
  // tokens of three or more letters sit under those numbers in two hash tables, each entry next
  // to its cost. Asking whether word[pos..end) is a token is then one table read: no substring is
  // made and no string is compared, and equal numbers mean equal letters. Most pieces are not
  // tokens, and three small bit sets say so before the table is read: the three- and four-letter
  // beginnings of all tokens (exact: when no token begins like the piece, neither it nor any
  // longer piece from the same position is one) and one bit per token under a second hash (a
  // clear bit means "not a token"; a set bit means "read the table"). The pieces that start at a
  // position are looked up once per word, not once per search state, and the search states are
  // memoized in arrays that are reused from word to word. `work` counts what was done (probes
  // are table reads), for the test that guards the cost of a cold start.
  const work = {segmentations: 0, probes: 0, states: 0};
  const GOLDEN = -1640531535, MIX = -2048144789;
  const begin3 = new Uint32Array(616), begin4 = new Uint32Array(16608), maybe = new Uint32Array(32768);
  let table = null, tableShift = 0, tableMask = 0, longTable = null, longShift = 0, longMask = 0;
  const shortIs = new Uint8Array(729), shortCost = new Float64Array(729);
  let cap = 0, codes = null, stamp = null, costAt = null, endAt = null, nextAt = null;
  let posStamp = null, edgeStart = null, edgeStop = null, edgeEnd = null, edgePow = null, edgeSmall = null;
  let gen = 0, edges = 0, length = 0, maxParts = 4;

  function buildTable() {
    let few = 0, long = 0;
    for (const word of zipf.keys()) { if (word.length >= 12) long++; else if (word.length >= 3) few++; }
    let bits = 4, longBits = 4;
    while (bits < 28 && (1 << bits) < few * 1.5) bits++;
    while (longBits < 28 && (1 << longBits) < long * 1.5) longBits++;
    // Entries: [number, cost] for up to 11 letters; [first 11 letters, the rest, cost, unused]
    // for 12 to 21. No piece reads as 0, which marks an empty entry.
    table = new Float64Array(2 << bits); tableShift = 32 - bits; tableMask = (2 << bits) - 1;
    longTable = new Float64Array(4 << longBits); longShift = 32 - longBits; longMask = (4 << longBits) - 1;
    for (const [word, z] of zipf) {
      const n = word.length;
      if (n < 3) continue;
      let h = 0, key = 0, key2 = 0;
      for (let i = 0; i < n; i++) {
        const c = word.charCodeAt(i) - 64;
        h = (imul(h, 31) + c) | 0;
        if (i < 11) key = key * 27 + c; else key2 = key2 * 27 + c;
        if (i === 2) begin3[key >>> 5] |= 1 << (key & 31);
        if (i === 3) begin4[key >>> 5] |= 1 << (key & 31);
      }
      const bit = imul(h, MIX) >>> 12;
      maybe[bit >>> 5] |= 1 << (bit & 31);
      if (n <= 11) {
        let slot = (imul(h, GOLDEN) >>> tableShift) << 1;
        while (table[slot] !== 0) slot = (slot + 2) & tableMask;
        table[slot] = key; table[slot + 1] = pow(10, -z);
      } else {
        let slot = (imul(h, GOLDEN) >>> longShift) << 2;
        while (longTable[slot] !== 0) slot = (slot + 4) & longMask;
        longTable[slot] = key; longTable[slot + 1] = key2; longTable[slot + 2] = pow(10, -z);
      }
    }
    // A short word the token model does not list costs NaN, as Math.pow(10, -undefined) does.
    for (const word of shortWords) {
      const key = word.length === 1 ? word.charCodeAt(0) - 64 : (word.charCodeAt(0) - 64) * 27 + word.charCodeAt(1) - 64;
      shortIs[key] = 1; shortCost[key] = pow(10, -zipf.get(word));
    }
  }

  function grow(n) {
    cap = Math.max(24, n);
    codes = new Uint16Array(cap);
    // One state per position, parts so far (0 to 4), content parts so far (0 to 3, capped) and
    // short words so far (0 to 2). State 0 is "the word ended on a valid split", at no cost.
    stamp = new Int32Array(1 + cap * 60); costAt = new Float64Array(1 + cap * 60);
    endAt = new Int32Array(1 + cap * 60); nextAt = new Int32Array(1 + cap * 60);
    posStamp = new Int32Array(cap); edgeStart = new Int32Array(cap); edgeStop = new Int32Array(cap);
    const most = cap * (cap + 1) / 2;
    edgeEnd = new Int32Array(most); edgePow = new Float64Array(most); edgeSmall = new Uint8Array(most);
    gen = 0;
  }

  // The usable pieces that start at pos, by ascending end: tokens of three or more letters and
  // the short function words.
  function scan(pos) {
    posStamp[pos] = gen;
    let k = edges, h = 0, key = 0, key2 = 0;
    edgeStart[pos] = k;
    for (let end = pos + 1; end <= length; end++) {
      const c = codes[end - 1] - 64, n = end - pos;
      // Tokens and short words are A to Z and at most 21 letters: nothing longer or with another
      // character in it is a piece.
      if (c < 1 || c > 26 || n > 21) break;
      h = (imul(h, 31) + c) | 0;
      if (n <= 11) key = key * 27 + c; else key2 = key2 * 27 + c;
      if (n <= 2) {
        if (shortIs[key] === 1) { edgeEnd[k] = end; edgePow[k] = shortCost[key]; edgeSmall[k] = 1; k++; }
        continue;
      }
      if (n === 3 && (begin3[key >>> 5] & (1 << (key & 31))) === 0) break;
      if (n === 4 && (begin4[key >>> 5] & (1 << (key & 31))) === 0) break;
      const bit = imul(h, MIX) >>> 12;
      if ((maybe[bit >>> 5] & (1 << (bit & 31))) === 0) continue;
      work.probes++;
      if (n <= 11) {
        for (let slot = (imul(h, GOLDEN) >>> tableShift) << 1; ; slot = (slot + 2) & tableMask) {
          const found = table[slot];
          if (found === key) { edgeEnd[k] = end; edgePow[k] = table[slot + 1]; edgeSmall[k] = 0; k++; break; }
          if (found === 0) break;
        }
      } else {
        for (let slot = (imul(h, GOLDEN) >>> longShift) << 2; ; slot = (slot + 4) & longMask) {
          const found = longTable[slot];
          if (found === key && longTable[slot + 1] === key2) { edgeEnd[k] = end; edgePow[k] = longTable[slot + 2]; edgeSmall[k] = 0; k++; break; }
          if (found === 0) break;
        }
      }
    }
    edgeStop[pos] = k; edges = k;
  }

  // The best split of word[pos..] given what precedes it: the state that holds it, or -1.
  function best(pos, parts, content, small) {
    if (pos === length) return parts >= 2 && content >= 2 ? 0 : -1;
    if (parts >= maxParts) return -1;
    const s = 1 + ((pos * 5 + parts) * 4 + content) * 3 + small;
    if (stamp[s] === gen) return endAt[s] ? s : -1;
    if (posStamp[pos] !== gen) scan(pos);
    work.states++;
    let bestEnd = 0, bestNext = 0, bestCost = 0;
    for (let k = edgeStart[pos], stop = edgeStop[pos]; k < stop; k++) {
      const isSmall = edgeSmall[k] === 1;
      if (isSmall && small >= 2) continue;
      const rest = isSmall ? best(edgeEnd[k], parts + 1, content, small + 1) : best(edgeEnd[k], parts + 1, content < 3 ? content + 1 : 3, small);
      if (rest < 0) continue;
      const cost = costAt[rest] + edgePow[k];
      if (!bestEnd || cost < bestCost) { bestEnd = edgeEnd[k]; bestNext = rest; bestCost = cost; }
    }
    stamp[s] = gen; endAt[s] = bestEnd; nextAt[s] = bestNext; costAt[s] = bestCost;
    return bestEnd ? s : -1;
  }

  // Runs the search for one word. Returns the state of the whole word's best split, or -1; the
  // arrays describe that split until the next call.
  function split(word) {
    if (!table) buildTable();
    length = word.length;
    if (length > cap) grow(length);
    if (gen >= 0x7ffffff0) { stamp.fill(0); posStamp.fill(0); gen = 0; }
    gen++; edges = 0; maxParts = length >= 16 ? 5 : 4;
    for (let i = 0; i < length; i++) codes[i] = word.charCodeAt(i);
    work.segmentations++;
    return best(0, 0, 0, 0);
  }
  const splitZipf = s => -log10(costAt[s]);
  function splitParts(word, s) {
    const parts = [];
    for (let pos = 0; s !== 0; s = nextAt[s]) { parts.push(word.slice(pos, endAt[s])); pos = endAt[s]; }
    return parts;
  }
  function splitLastPart(word, s) {
    let pos = 0;
    while (nextAt[s] !== 0) { pos = endAt[s]; s = nextAt[s]; }
    return word.slice(pos, endAt[s]);
  }

  // WordNet supplies the word breaks of a phrase; each word is weighed by its own frequency.
  function phraseZipf(lemma) {
    let sum = 0;
    for (let i = 0; i < lemma.length; i++) { const z = zipf.get(lemma[i]); sum += pow(10, -(z === undefined ? RARE : z)); }
    return -log10(sum) - PHRASE_DISCOUNT;
  }
  // Splitting without phrase evidence is less certain than a known phrase.
  // Common parts do not make an arbitrary combination common, so an unproven split is
  // capped at the familiarity of a typical single word.
  const segmentedZipf = s => min(SEGMENT_CAP, max(0, splitZipf(s) - 0.5));
  const abbreviation = word => word.length <= 5 && !VOWEL.test(word);

  function analyze(word) {
    const whole = zipf.get(word);
    const lemma = lemmas.get(word);
    let z = whole === undefined ? 0 : whole, kind = whole === undefined ? 'unknown' : 'whole', parts = null;
    if (lemma) {
      const phrase = phraseZipf(lemma);
      if (phrase > z || kind === 'unknown') { z = phrase; kind = 'phrase'; parts = lemma; }
    } else if (kind === 'unknown' && word.length >= 6) {
      const s = split(word);
      if (s >= 0) { z = segmentedZipf(s); kind = 'segmented'; parts = splitParts(word, s); }
    }
    if (!parts) parts = [word];
    const flags = [];
    if (kind === 'segmented' && partialEnds.has(parts[parts.length - 1])) flags.push('partial');
    if (abbreviation(word)) flags.push('abbreviation');
    return {zipf: round(z * 100) / 100, kind, parts, flags};
  }

  // The value of analyze(word) without its lists: the same branches and the same arithmetic.
  function score(word, sourceScore) {
    const whole = zipf.get(word);
    const lemma = lemmas.get(word);
    let z = whole === undefined ? 0 : whole, partial = false;
    if (lemma) {
      const phrase = phraseZipf(lemma);
      if (phrase > z || whole === undefined) z = phrase;
    } else if (whole === undefined && word.length >= 6) {
      const s = split(word);
      if (s >= 0) { z = segmentedZipf(s); partial = partialEnds.has(splitLastPart(word, s)); }
    }
    const familiarity = max(0, min(1, (round(z * 100) / 100 - 2) / 3.5));
    const source = sourceScore >= 50 ? 1 : sourceScore >= 40 ? 0.5 : 0;
    let q = 70 * familiarity + 30 * source;
    if (partial) q -= 15;
    if (abbreviation(word)) q -= 15;
    return max(0, min(100, round(q)));
  }

  score.analyze = analyze;
  // The frequency of one token exactly as the model lists it (undefined when it does not).
  score.tokenZipf = word => zipf.get(word);
  score.isLemma = word => lemmas.has(word);
  score.lemmaParts = word => lemmas.get(word) || null;
  score.modelCounts = {tokens: zipf.size, lemmas: lemmas.size};
  score.work = work;
  return score;
}
