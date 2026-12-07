// Verify the active in-memory intersection without distributing a merged list.
import fs from 'node:fs';
import vm from 'node:vm';
import path from 'node:path';
import crypto from 'node:crypto';
const root = path.resolve(import.meta.dirname, '../..');
const read = name => fs.readFileSync(path.join(root, name), 'utf8');
vm.runInThisContext(read('scripts/data/familiarity.js'));
const gate = createFamiliarityGate(read('data/familiar-tokens.txt'), read('data/familiar-exceptions.txt'));
const bans = new Set(read('data/default-exclusions.txt').split(/\r?\n/).filter(w => /^[A-Z]+$/.test(w)));
const entries = read('data/wordlist.txt').trim().split(/\r?\n/).map(l => l.split(';'));
const admitted = entries.filter(([w, s]) => Number(s) >= 50 && !bans.has(w) && gate(w));
if (process.argv.includes('--words')) {
  // IPC for fixture validation only. Do not persist or package this intersection.
  process.stdout.write(JSON.stringify(admitted.map(([w]) => w)));
} else {
  const rejectedExamples = ['ANKUSES', 'TANTARA', 'DHAMPIR', 'ETALIA', 'STYLETS', 'ARECAS',
    'AUREOLES', 'ESPIES', 'RETSINAS', 'HOMIEST', 'TINSELS', 'ALOST', 'NENES', 'ATEETER',
    'TOASTEE', 'IMARET', 'CARIOLE', 'EOLITHS', 'NAIADES', 'PEIGNOIRS', 'SANGAREE', 'SEERESS'];
  for (const word of rejectedExamples) if (gate(word)) throw Error('Unexpected admission: ' + word);
  const acceptedExamples = ['MINARI', 'ANORA', 'OLUO', 'GETARAISE', 'SPREADYOURSELFTOOTHIN'];
  for (const word of acceptedExamples) if (!gate(word)) throw Error('Unexpected rejection: ' + word);
  const metadata = {
    profile: 'Familiar', minimumSourceScore: 50, defaultExclusions: bans.size,
    eligibleEntries: admitted.length, originalScore50BeforeBans: entries.filter(([, s]) => Number(s) >= 50).length,
    sourceCleanAfterBans: entries.filter(([w, s]) => Number(s) >= 50 && !bans.has(w)).length,
    sourceBroaderAfterBans: entries.filter(([w, s]) => Number(s) >= 40 && !bans.has(w)).length,
    modelCounts: gate.modelCounts,
    byClassification: admitted.reduce((m, [w]) => { const k = gate.classify(w).kind; m[k] = (m[k] || 0) + 1; return m; }, {}),
    byLength: admitted.reduce((m, [w]) => { m[w.length] = (m[w.length] || 0) + 1; return m; }, {}),
    rejectedExamples, acceptedExamples: acceptedExamples.map(word => ({ word, ...gate.classify(word) })),
    policySha256: crypto.createHash('sha256').update(read('scripts/data/familiarity.js')).digest('hex'),
    note: 'Aggregate verification only. The separate licensed datasets are intersected at runtime; no combined word list is distributed.'
  };
  fs.writeFileSync(path.join(root, 'data/familiarity-validation.json'), JSON.stringify(metadata, null, 2) + '\n');
  console.log(JSON.stringify(metadata, null, 2));
}
