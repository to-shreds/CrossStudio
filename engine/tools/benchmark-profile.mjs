import fs from 'node:fs';
import path from 'node:path';
import {createHash} from 'node:crypto';

export function benchmarkProfile(root) {
  const familiarOnly=process.env.CROSSWORD_PROFILE!=='clean';
  const files=['engine/dist/crossword-engine.js','data/wordlist.txt','data/default-exclusions.txt'];
  if(familiarOnly)files.push('data/familiar-tokens.txt','data/familiar-exceptions.txt');
  const contents=Object.fromEntries(files.map(file=>[file,fs.readFileSync(path.join(root,file),'utf8')]));
  const banned=contents['data/default-exclusions.txt'].split(/\r?\n/).map(s=>s.trim()).filter(s=>/^[A-Z]+$/.test(s));
  return {
    name:familiarOnly?'familiar':'clean',
    hashes:Object.fromEntries(files.map(file=>[file,createHash('sha256').update(contents[file]).digest('hex')])),
    banned,
    start:{minScore:50,banned,familiarOnly},
    load:{op:'loadDictionary',text:contents['data/wordlist.txt'],minScore:50,banned,familiarOnly,
      ...(familiarOnly?{familiarTokens:contents['data/familiar-tokens.txt'],familiarExceptions:contents['data/familiar-exceptions.txt']}:{})}
  };
}
