// Crossword Studio familiarity policy, version 1. Original project code.
// The token model has its own CC BY-SA 4.0 attribution and is kept separate
// from the CC BY-NC-SA crossword dictionary. No frequency is a source score.
function createFamiliarityGate(tokenText, exceptionText, reviewed, approved) {
  const whole = new Set(), components = new Set(), exceptions = new Set();
  for (const raw of String(tokenText || '').split(/\r?\n/)) {
    const line = raw.trim();
    if (!line || line.startsWith('#')) continue;
    const [word, kind] = line.split(';');
    if (!/^[A-Z]{3,21}$/.test(word) || !['W', 'C'].includes(kind)) {
      throw new Error('Invalid familiarity token model.');
    }
    whole.add(word);
    if (kind === 'C') components.add(word);
  }
  for (const raw of String(exceptionText || '').split(/\r?\n/)) {
    const line = raw.trim();
    if (!line || line.startsWith('#')) continue;
    if (!/^[A-Z]{3,21}$/.test(line)) throw new Error('Invalid familiarity exception.');
    exceptions.add(line);
  }
  if (!whole.size || !components.size) throw new Error('Familiarity model is empty.');
  // These are whole function words, never arbitrary one/two-letter fragments.
  const shortWords = new Set('A I AN AS AT BY IN IS IT ME MY NO OF ON OR SO TO UP US WE'.split(' '));
  function classify(word) {
    if (!/^[A-Z]{3,21}$/.test(word)) return null;
    if (exceptions.has(word) || (approved && approved.has(word))) return { kind: 'editorial', parts: [word] };
    if (whole.has(word)) return { kind: 'whole', parts: [word] };
    // The archived 1.1.1 policy required a reviewed whole expression. Normal Familiar also
    // recognizes multiword entries made of familiar components, as it did in 1.1.0.
    if (reviewed) return reviewed.has(word) ? { kind: 'editorial', parts: [word] } : null;
    if (word.length < 6) return null;
    const maxSegments = word.length >= 16 ? 5 : 4;
    const seen = new Set();
    function segment(pos, count, contentCount, shortCount, parts) {
      if (pos === word.length) return count >= 2 && contentCount >= 2 ? parts : null;
      if (count >= maxSegments) return null;
      const key = [pos, count, contentCount, shortCount].join(':');
      if (seen.has(key)) return null;
      seen.add(key);
      // Prefer longer whole components, so the diagnostic is deterministic.
      for (let end = word.length; end > pos; end--) {
        const part = word.slice(pos, end);
        const content = part.length >= 3 && components.has(part);
        const small = part.length <= 2 && shortWords.has(part) && shortCount < 2;
        if (!content && !small) continue;
        const result = segment(end, count + 1, contentCount + Number(content),
          shortCount + Number(small), parts.concat(part));
        if (result) return result;
      }
      return null;
    }
    const parts = segment(0, 0, 0, 0, []);
    return parts ? { kind: 'segmented', parts } : null;
  }
  const accepts = word => classify(word) !== null;
  accepts.classify = classify;
  accepts.modelCounts = { whole: whole.size, components: components.size, exceptions: exceptions.size };
  return accepts;
}
