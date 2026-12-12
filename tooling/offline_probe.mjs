// Observe the app's actual dedicated Worker through CDP, before page scripts run.
// No requests, responses, vocabulary or solver methods are stubbed.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

export function observeWorker() {
  const record = window.__solverCheck = {};
  window.Worker = class extends window.Worker {
    constructor(...args) {
      super(...args);
      if (!String(args[0]).includes('crossword.worker')) return;
      this.addEventListener('error', e => { record.failure = e.message || 'Worker load error'; });
      this.addEventListener('message', ({ data }) => {
        if (data.kind === 'ready') record.ready = data;
        if (data.kind === 'failure') record.failure = data.error;
        const result = data.response;
        if (result?.validation?.valid && result.solution) {
          record.valid = { solution: result.solution, entries: result.validation.entryCount, revision: result.revision };
        }
      });
    }
  };
}

const rows = JSON.parse(readFileSync(new URL('../fixtures/layout-audit.json', import.meta.url))).layouts['original-15-1'].fills[0].rows;
const solution = [...rows.join('').replaceAll('#', '.')];
const across = 'A:0,1,2,3,4,5,6,', down = 'D:0,15,30,45,60,75,90,';
const probe = {
  format: 'crossword-studio', version: 2, lockModel: 1, id: 'offline-probe', title: 'Offline probe',
  size: 15, cells: [...solution], selected: 0, across: true, profile: 'curated', intensityMode: 'quick',
  pangramMode: 'off', duplicationMode: 'off',
  clues: { [across]: { text: 'Raised to the second power', answer: 'SQUARED', source: 'QA' } },
  entryLocks: { [across]: true, [down]: true },
  lockTokens: { [across]: solution.slice(0, 7), [down]: rows.slice(0, 7).map(row => row[0]) }
};
probe.cells[224] = ' ';
const board = `[...document.querySelectorAll('.cw-board .cw-cell')].map(c => c.classList.contains('cw-cell--block') ? '.' : c.querySelector('.cw-cell__letter')?.textContent ?? ' ')`;

export async function checkSaved(page, until) {
  const saved = await until(async () => {
    const p = await page.evaluate('(await idb()).probe');
    return p?.suggested?.[224] === solution[224] ? p : null;
  }, 'the checked suggestion in IndexedDB', 30);
  assert.deepEqual(saved.cells, probe.cells, 'an entered cell changed');
  assert.deepEqual(saved.suggested, solution, 'saved suggestions');
  for (const key of [across, down]) {
    assert.equal(saved.entryLocks[key], true);
    assert.deepEqual(saved.lockTokens[key], probe.lockTokens[key]);
  }
  for (const [field, value] of Object.entries(probe.clues[across])) assert.equal(saved.clues[across][field], value);
  assert.deepEqual(await page.evaluate(board), solution, 'displayed fill');
  assert.ok(await page.evaluate('!!document.querySelector("#cw-cell-224.cw-cell--suggested")'));
}

export async function fillOffline(page, until, step) {
  const trace = await until(async () => {
    // WebView may discard the old execution context just after Page.reload.
    const result = await page.evaluate('window.__solverCheck').catch(e => {
      if (!/execution context|context was destroyed/i.test(e.message)) throw e;
    });
    return result?.ready || result?.failure ? result : null;
  }, 'the application Worker ready event', 120);
  if (trace.failure) throw Error('Worker startup failed: ' + trace.failure);
  assert.equal(trace.ready.entries, 183720);
  assert.ok(trace.ready.familiarEntries > 0);
  step('offline Worker ready', trace.ready);
  await until(() => page.evaluate(`!!find('button','Puzzles')`), 'Puzzles after reload');
  await page.evaluate(`click('button','Puzzles')`);
  await until(() => page.evaluate(`!!dialog('Puzzles')`), 'the import dialog');
  await page.evaluate(`(() => {
    const input = document.querySelector('input[aria-label="Import Android puzzle"]'), transfer = new DataTransfer();
    transfer.items.add(new File([JSON.stringify(${JSON.stringify(probe)})], 'probe.json', {type:'application/json'}));
    input.files = transfer.files;
    input.dispatchEvent(new Event('change', { bubbles:true }));
    return true;
  })()`);
  await until(() => page.evaluate(`!!find('.cw-heading strong','Offline probe')`), 'the synthetic project to open');
  assert.deepEqual(await page.evaluate(board), probe.cells, 'incomplete starting grid');
  const started = Date.now();
  await page.evaluate(`(() => {
    delete window.__solverCheck.valid;
    const button = find('button', 'Fill missing');
    if (button) button.click();
    else window.dispatchEvent(new KeyboardEvent('keydown', {key:'M',ctrlKey:true,shiftKey:true,cancelable:true}));
    return true;
  })()`);
  const valid = await until(async () => {
    const result = await page.evaluate('window.__solverCheck');
    if (result.failure) throw Error('Worker fill failed: ' + result.failure);
    return result.valid;
  }, 'a validated fill from the Worker', 90);
  assert.deepEqual(valid.solution, solution);
  assert.equal(valid.entries, 70);
  await checkSaved(page, until);
  step('offline Fill missing', { validated: valid.entries, revision: valid.revision, elapsedToSaveMs: Date.now() - started,
    cellsCompared: solution.length, locks: 2, authoredClues: 1, suggested: 1 });
  await page.evaluate(`click('.cw-strip--entry button','Words')`);
  await until(() => page.evaluate(`!!dialog('Word alternatives')`), 'checked word list');
  const words = await page.evaluate(`[...document.querySelectorAll('.cw-candidate')].map(el => [el.querySelector('strong').textContent,el.querySelector('span').textContent])`);
  assert.equal(words.length, 40);
  assert.ok(words.every(([word]) => /^S[A-Z]{6}$/.test(word)));
  assert.deepEqual(words[0], ['SQUARED','Checked']);
  assert.equal(words.filter(([, label]) => label === 'Checked').length, 1);
  step('word alternatives', { count: words.length, first: words[0] });
  await page.evaluate(`click('button','Close',dialog('Word alternatives'))`);
}
