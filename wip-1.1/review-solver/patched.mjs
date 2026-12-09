// Scratch-only variants of the engine sources, used to confirm a diagnosis (never written to the repo).
import fs from 'node:fs';
const REPO='/home/user/CrossStudio';
const fill2=fs.readFileSync(REPO+'/engine/src/fill2.js','utf8');
const bundle=fs.readFileSync(REPO+'/engine/dist/crossword-engine.js','utf8');
// P1: undo the previous candidate before the next one is screened by repeats().
const P1_OLD=`          for(;;){
            const id=this.nextCandidate(frame);
            if(id<0)break;`;
const P1_NEW=`          for(;;){
            this.undo(frame.mark);
            const id=this.nextCandidate(frame);
            if(id<0)break;`;
export function patchP1(src){if(!src.includes(P1_OLD))throw Error('P1 anchor not found');return src.replace(P1_OLD,P1_NEW);}
export const fill2P1=patchP1(fill2);
export const bundleP1=patchP1(bundle);
export {fill2 as fill2Original,bundle as bundleOriginal};
