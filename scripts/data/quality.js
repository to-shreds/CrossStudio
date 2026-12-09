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
  const combine = zs => -Math.log10(zs.reduce((sum, z) => sum + Math.pow(10, -z), 0));

  function segment(word) {
    // Lowest summed inverse frequency, using the same conservative component rule as the
    // Familiar gate: at least two components of three or more letters, at most two short
    // function words and at most four parts (five for 16+ letters).
    const maxParts = word.length >= 16 ? 5 : 4;
    const memo = new Map();
    function best(pos, parts, content, small) {
      if (pos === word.length) return parts >= 2 && content >= 2 ? {cost: 0, parts: []} : null;
      if (parts >= maxParts) return null;
      const key = pos * 64 + parts * 16 + content * 4 + small;
      if (memo.has(key)) return memo.get(key);
      let found = null;
      for (let end = pos + 1; end <= word.length; end++) {
        const part = word.slice(pos, end);
        const isContent = part.length >= 3 && zipf.has(part);
        const isSmall = part.length <= 2 && shortWords.has(part) && small < 2;
        if (!isContent && !isSmall) continue;
        const rest = best(end, parts + 1, Math.min(3, content + (isContent ? 1 : 0)), small + (isSmall ? 1 : 0));
        if (!rest) continue;
        const cost = rest.cost + Math.pow(10, -zipf.get(part));
        if (!found || cost < found.cost) found = {cost, parts: [part, ...rest.parts]};
      }
      memo.set(key, found);
      return found;
    }
    const result = best(0, 0, 0, 0);
    return result ? {zipf: -Math.log10(result.cost), parts: result.parts} : null;
  }

  function analyze(word) {
    const whole = zipf.get(word);
    const lemma = lemmas.get(word);
    let z = whole === undefined ? 0 : whole, kind = whole === undefined ? 'unknown' : 'whole', parts = [word];
    if (lemma) {
      // WordNet supplies the word breaks; each word is weighed by its own frequency.
      const phrase = combine(lemma.map(p => zipf.has(p) ? zipf.get(p) : RARE)) - PHRASE_DISCOUNT;
      if (phrase > z || kind === 'unknown') { z = phrase; kind = 'phrase'; parts = lemma; }
    } else if (kind === 'unknown' && word.length >= 6) {
      const split = segment(word);
      // Splitting without phrase evidence is less certain than a known phrase.
      // Common parts do not make an arbitrary combination common, so an unproven split is
      // capped at the familiarity of a typical single word.
      if (split) { z = Math.min(SEGMENT_CAP, Math.max(0, split.zipf - 0.5)); kind = 'segmented'; parts = split.parts; }
    }
    const flags = [];
    if (kind === 'segmented' && partialEnds.has(parts[parts.length - 1])) flags.push('partial');
    if (word.length <= 5 && !/[AEIOUY]/.test(word)) flags.push('abbreviation');
    return {zipf: Math.round(z * 100) / 100, kind, parts, flags};
  }

  function score(word, sourceScore) {
    const a = analyze(word);
    const familiarity = Math.max(0, Math.min(1, (a.zipf - 2) / 3.5));
    const source = sourceScore >= 50 ? 1 : sourceScore >= 40 ? 0.5 : 0;
    let q = 70 * familiarity + 30 * source;
    if (a.flags.includes('partial')) q -= 15;
    if (a.flags.includes('abbreviation')) q -= 15;
    return Math.max(0, Math.min(100, Math.round(q)));
  }

  score.analyze = analyze;
  // The frequency of one token exactly as the model lists it (undefined when it does not).
  score.tokenZipf = word => zipf.get(word);
  score.isLemma = word => lemmas.has(word);
  score.lemmaParts = word => lemmas.get(word) || null;
  score.modelCounts = {tokens: zipf.size, lemmas: lemmas.size};
  return score;
}
