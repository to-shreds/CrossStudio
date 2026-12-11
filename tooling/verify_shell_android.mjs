// The 2.0 interface in the QA app on a disposable emulator, driven through its real WebView (Chrome
// DevTools protocol over adb). Run by tooling/check_shell_android.py, which prepares the device with
// 1.x data and passes what it expects in SHELL_EXPECT (JSON). Prints SHELL_ANDROID_VERIFIED.
import { execFileSync } from 'node:child_process';
import { writeFileSync } from 'node:fs';
import { setTimeout as delay } from 'node:timers/promises';

const ADB = process.env.CROSSWORD_ADB || '.build-tools/platform-tools/platform-tools/adb';
const SERIAL = process.env.SHELL_SERIAL || 'emulator-5554';
const OUT = process.env.SHELL_OUT || 'build/device-checks';
const PKG = 'com.jon.crosswordstudio.qa';
const STUDIO = PKG + '/com.jon.crosswordstudio.StudioActivity';
const ORIGIN = 'https://appassets.androidplatform.net';
const EXPECT = JSON.parse(process.env.SHELL_EXPECT || '{}');
const adb = (...args) => execFileSync(ADB, ['-s', SERIAL, ...args], { encoding: 'utf8', timeout: 60000 }).trim();
const receipt = { steps: [] };
const step = (name, detail = {}) => { receipt.steps.push({ name, ...detail }); console.log('STEP ' + name + ' ' + JSON.stringify(detail)); };
const screenshot = name => { writeFileSync(OUT + '/screen-shell-' + name + '.png', execFileSync(ADB, ['-s', SERIAL, 'exec-out', 'screencap', '-p'], { timeout: 60000 })); };
async function until(check, what, seconds = 60) {
  for (let i = 0; i < seconds * 2; i++) { const value = await check(); if (value) return value; await delay(500); }
  throw Error('Timed out waiting for ' + what);
}
const resumed = () => adb('shell', 'dumpsys', 'activity', 'activities').split('\n').filter(line => /ResumedActivity/.test(line)).join(' ');
const jobFiles = () => { try { return adb('shell', 'run-as', PKG, 'ls', 'files/complete-jobs').split(/\s+/).filter(name => /\.json$/.test(name)); } catch { return []; } };
const jobState = id => JSON.parse(adb('shell', 'run-as', PKG, 'cat', 'files/complete-jobs/' + id + '.json'));

/** One page connection: Runtime.evaluate with a small DOM helper, plus console errors and CSP reports. */
async function connect() {
  const pid = await until(() => { try { return adb('shell', 'pidof', PKG).split(' ')[0]; } catch { return ''; } }, 'the app process');
  const port = adb('forward', 'tcp:0', 'localabstract:webview_devtools_remote_' + pid);
  const tab = await until(async () => {
    try { return (await (await fetch('http://127.0.0.1:' + port + '/json')).json()).find(page => page.type === 'page' && (page.url === ORIGIN + '/' || page.url.startsWith(ORIGIN + '/?'))); } catch { return null; }
  }, 'the interface page in the WebView', 90);
  const socket = new WebSocket(tab.webSocketDebuggerUrl);
  await new Promise((resolve, reject) => { socket.onopen = resolve; socket.onerror = reject; });
  const pending = new Map(), problems = [];
  let serial = 0;
  socket.onmessage = ({ data }) => {
    const message = JSON.parse(data);
    if (message.id && pending.has(message.id)) { pending.get(message.id)(message); pending.delete(message.id); return; }
    if (message.method === 'Runtime.exceptionThrown') problems.push('exception: ' + (message.params.exceptionDetails.exception?.description ?? message.params.exceptionDetails.text));
    if (message.method === 'Log.entryAdded' && /Content Security Policy|Refused to/i.test(message.params.entry.text)) problems.push('csp: ' + message.params.entry.text);
    if (message.method === 'Runtime.consoleAPICalled' && message.params.type === 'error') problems.push('console: ' + message.params.args.map(a => a.value ?? a.description).join(' '));
  };
  const send = (method, params = {}) => new Promise((resolve, reject) => {
    const id = ++serial, timer = setTimeout(() => reject(Error(method + ' timed out')), 120000);
    pending.set(id, value => { clearTimeout(timer); value.error ? reject(Error(JSON.stringify(value.error))) : resolve(value.result); });
    socket.send(JSON.stringify({ id, method, params }));
  });
  await send('Runtime.enable'); await send('Log.enable');
  const evaluate = async expression => {
    const result = await send('Runtime.evaluate', { expression: '(async()=>{' + HELPERS + 'return (' + expression + ');})()', awaitPromise: true, returnByValue: true });
    if (result.exceptionDetails) throw Error(result.exceptionDetails.exception?.description ?? result.exceptionDetails.text);
    return result.result.value;
  };
  return { evaluate, problems, close: () => { socket.close(); try { adb('forward', '--remove', 'tcp:' + port); } catch { /* gone */ } } };
}

// Accessible names the way the browser tests address controls (aria-label, labelledby, label, legend, text).
const HELPERS = `
const nameOf = el => {
  const label = el.getAttribute('aria-label'); if (label) return label.trim();
  const by = el.getAttribute('aria-labelledby'); if (by) return by.split(/\\s+/).map(id => document.getElementById(id)?.textContent ?? '').join(' ').trim();
  if (el.tagName === 'INPUT' && el.closest('label')) return el.closest('label').textContent.trim();
  return (el.textContent ?? '').trim();
};
const shown = el => { const r = el.getBoundingClientRect(), s = getComputedStyle(el); return r.width > 0 && r.height > 0 && s.visibility !== 'hidden' && s.display !== 'none'; };
const find = (selector, name, root = document) => [...root.querySelectorAll(selector)].find(el => shown(el) && (name instanceof RegExp ? name.test(nameOf(el)) : nameOf(el) === name));
const click = (selector, name, root) => { const el = find(selector, name, root); if (!el) throw Error('Not found: ' + selector + ' ' + name); if (el.disabled) throw Error('Disabled: ' + name); el.click(); return true; };
const dialog = name => find('[role=dialog], dialog[open]', name);
const status = () => [...document.querySelectorAll('.cw-status')].map(el => el.textContent).join(' ');
const idb = async () => {
  const db = await new Promise((ok, fail) => { const r = indexedDB.open('crossweb-local'); r.onsuccess = () => ok(r.result); r.onerror = () => fail(r.error); });
  const all = store => new Promise((ok, fail) => { const r = db.transaction(store).objectStore(store).getAll(); r.onsuccess = () => ok(r.result); r.onerror = () => fail(r.error); });
  const [projects, checkpoints, settings] = [await all('projects'), await all('checkpoints'), await all('settings')];
  db.close();
  return { projects: projects.map(p => p.id).sort(), checkpoints: checkpoints.map(c => c.puzzleId),
    marker: settings.find(s => s.id === 'migration:android-1x')?.value ?? null, jobs: settings.filter(s => s.id.startsWith('job:')).map(s => s.id.slice(4)) };
};
`;

let page = null;
try {
  console.log('WebView ' + adb('shell', 'dumpsys', 'webviewupdate').split('\n').find(line => /Current WebView package/.test(line))?.trim());
  adb('shell', 'am', 'start', '-W', '-n', STUDIO);
  page = await connect();
  await until(() => page.evaluate(`!!document.querySelector('[role=grid]')`), 'the construction grid', 120);

  // 1. Migration from the 1.x data written by the real 1.x screens.
  const stored = await until(async () => { const s = await page.evaluate('idb()'); return s.marker ? s : null; }, 'the 1.x migration', 180);
  const report = stored.marker;
  step('migration', { imported: report.imported.length, existing: report.existing.length, failed: report.failed, checkpoints: report.checkpoints,
    unreadable: report.unreadableCheckpoints, words: report.words, notice: await page.evaluate('status()') });
  const legacyIds = [...(EXPECT.projects ?? [])].sort();
  if (JSON.stringify([...report.imported, ...report.existing].sort()) !== JSON.stringify(legacyIds)) throw Error('Not every 1.x project was brought in: ' + JSON.stringify({ legacyIds, report }));
  if (report.failed.length) throw Error('1.x projects failed: ' + JSON.stringify(report.failed));
  for (const id of legacyIds) if (!stored.projects.includes(id)) throw Error('Missing project ' + id);
  if (report.checkpoints + report.unreadableCheckpoints !== (EXPECT.checkpoints ?? 0)) throw Error('Checkpoints: ' + JSON.stringify({ expected: EXPECT.checkpoints, report }));
  if (stored.checkpoints.length !== report.checkpoints) throw Error('Stored checkpoints differ from the report');
  if (!/Imported \d+ puzzles? from Crossword Studio 1\.x/.test(await page.evaluate('status()'))) throw Error('No migration notice');
  screenshot('migrated');

  // 2. Back closes the open dialog, then leaves the app.
  await page.evaluate(`click('button', 'Puzzles')`);
  await until(() => page.evaluate(`!!dialog('Puzzles')`), 'the Puzzles dialog');
  screenshot('puzzles');
  adb('shell', 'input', 'keyevent', '4');
  await until(() => page.evaluate(`!dialog('Puzzles')`), 'back to close the dialog');
  if (!/StudioActivity/.test(resumed())) throw Error('Back with a dialog open left the app: ' + resumed());
  step('back closes dialog');

  // 3. Export goes through the system save dialog; cancelling it returns to the interface.
  await page.evaluate(`click('button', 'Puzzles')`);
  await until(() => page.evaluate(`!!dialog('Puzzles')`), 'the Puzzles dialog');
  await page.evaluate(`click('button', /Export Android project/)`);
  await until(() => /documentsui/i.test(resumed()), 'the system save dialog', 30);
  screenshot('save-dialog');
  adb('shell', 'input', 'keyevent', '4');
  await until(() => /StudioActivity/.test(resumed()), 'the interface after cancelling', 30);
  step('system save dialog');

  // 4. Complete Puzzle runs in the foreground service and keeps running without the WebView.
  if (await page.evaluate(`!!dialog('Puzzles')`)) { adb('shell', 'input', 'keyevent', '4'); await until(() => page.evaluate(`!dialog('Puzzles')`), 'the dialog to close'); }
  await page.evaluate(`(() => {
    let editor = find('section', 'Clue editor');
    if (!editor) { click('button[title="More tools"]', /.*/); click('.cw-dropmenu button', 'Clues'); }
    return true; })()`);
  await until(() => page.evaluate(`!!find('section', 'Clue editor')`), 'the clue editor');
  await page.evaluate(`click('button', 'Autoclue', find('section', 'Clue editor'))`);
  await until(() => page.evaluate(`!!find('section', 'Autoclue')`), 'the Autoclue bar');
  await page.evaluate(`(() => {
    const bar = find('section', 'Autoclue');
    click('input[type=radio]', 'Complete Puzzle', bar);
    const day = bar.querySelector('select[aria-label="Autoclue difficulty"]');
    if (Number(day.value) < 0) { Object.getOwnPropertyDescriptor(HTMLSelectElement.prototype, 'value').set.call(day, '0'); day.dispatchEvent(new Event('change', { bubbles: true })); }
    return true; })()`);
  await until(() => page.evaluate(`!!find('button', 'Start Complete Puzzle') && !find('button', 'Start Complete Puzzle').disabled`), 'Start Complete Puzzle');
  await page.evaluate(`click('button', 'Start Complete Puzzle')`);
  await until(() => page.evaluate(`!!document.querySelector('.cw-job-pill')`), 'the job pill');
  const workers = await page.evaluate(`performance.getEntriesByType('resource').map(e => e.name).filter(n => n.includes('complete.worker'))`);
  if (workers.length) throw Error('A page Worker ran the search the service should run');
  const job = await until(() => jobFiles()[0]?.replace(/\.json$/, ''), 'the search in the service store', 30);
  const first = jobState(job);
  step('complete puzzle started', { job, status: first.status });
  screenshot('job-running');

  // The WebView is destroyed: "Don't keep activities", then Home.
  adb('shell', 'settings', 'put', 'global', 'always_finish_activities', '1');
  page.close(); page = null;
  adb('shell', 'input', 'keyevent', '3');
  await until(() => !/StudioActivity/.test(adb('shell', 'dumpsys', 'activity', 'activities')), 'the interface activity to be destroyed', 30);
  const service = adb('shell', 'dumpsys', 'activity', 'services', PKG);
  const notification = adb('shell', 'dumpsys', 'notification', '--noredact').split('\n').filter(line => line.includes(PKG)).length;
  await delay(15000);
  const later = jobState(job);
  const progressed = later.status !== 'running' || later.updatedAt > first.updatedAt;
  step('runs without the interface', { serviceRunning: /CompleteJobService/.test(service), notificationLines: notification, before: first.status, after: later.status, progressed });
  if (first.status === 'running' && !/CompleteJobService/.test(service) && later.status === 'running') throw Error('The service is not running the search');
  if (!progressed) throw Error('The search made no progress without the interface');
  adb('shell', 'settings', 'put', 'global', 'always_finish_activities', '0');

  // Opening from the notification reattaches: the same search, never a second one.
  adb('shell', 'am', 'start', '-W', '-n', STUDIO, '--es', 'com.jon.crosswordstudio.complete.OPEN_JOB', job);
  page = await connect();
  await until(() => page.evaluate(`!!dialog('Complete Puzzle searches')`), 'the searches dialog opened from the notification', 60);
  screenshot('job-reattached');
  const files = jobFiles();
  if (files.length !== 1) throw Error('Reopening started another search: ' + files.join(','));
  const after = jobState(job);
  if (after.createdAt !== undefined && after.createdAt !== first.createdAt) throw Error('The search was restarted');
  if ((after.elapsedMs ?? 0) < (first.elapsedMs ?? 0)) throw Error('The search lost its progress');
  if (after.status === 'running') {
    await page.evaluate(`click('button', 'Stop and keep best', dialog('Complete Puzzle searches'))`);
    await until(() => jobState(job).status !== 'running', 'the search to stop', 60);
  }
  step('reattached', { files: files.length, status: jobState(job).status, elapsedMs: jobState(job).elapsedMs });
  adb('shell', 'input', 'keyevent', '4');
  await until(() => page.evaluate(`!dialog('Complete Puzzle searches')`), 'back to close the searches dialog');
  adb('shell', 'input', 'keyevent', '4');
  await until(() => !/StudioActivity/.test(resumed()), 'back to leave the app', 30);
  step('back leaves the app');
  const problems = [...page.problems];
  page.close(); page = null;

  // 5. Offline: the interface and its engine load from the APK alone.
  adb('shell', 'cmd', 'connectivity', 'airplane-mode', 'enable');
  adb('shell', 'am', 'force-stop', PKG);
  adb('shell', 'am', 'start', '-W', '-n', STUDIO);
  page = await connect();
  await until(() => page.evaluate(`!!document.querySelector('[role=grid]')`), 'the grid offline', 120);
  const offline = await until(async () => {
    const value = await page.evaluate(`({ online: navigator.onLine, resources: performance.getEntriesByType('resource').map(e => e.name) })`);
    return value.resources.some(name => name.endsWith('/wordlist.txt') || name.includes('/wordlist.txt?')) ? value : null;
  }, 'the vocabulary to load offline', 60);
  const foreign = offline.resources.filter(name => !name.startsWith(ORIGIN + '/') && !name.startsWith('blob:') && !name.startsWith('data:'));
  if (foreign.length) throw Error('The interface requested other hosts: ' + foreign.join(', '));
  screenshot('offline');
  step('offline', { online: offline.online, resources: offline.resources.length });

  // 6. Print or PDF: the solution is laid out offline in a separate page and Android printing opens.
  const openPrint = async () => {
    await page.evaluate(`click('button', 'Menu ☰')`);
    await page.evaluate(`click('button', 'Print or PDF')`);
    await until(() => page.evaluate(`!!dialog('Print or PDF')`), 'the print dialog');
    await page.evaluate(`click('input', 'Solution', dialog('Print or PDF'))`);
    return page.evaluate(`!/Finish the grid/.test(dialog('Print or PDF').textContent)`);
  };
  let filledForPrint = false;
  if (!(await openPrint())) {
    // The migrated puzzle is unfinished: Fill missing (offline, on the device) finishes it first.
    await page.evaluate(`click('button', 'Cancel', dialog('Print or PDF'))`);
    await page.evaluate(`click('button', 'Fill missing')`);
    await until(() => page.evaluate(`![...document.querySelectorAll('[role=gridcell]')].some(cell => /, empty(,|$)/.test(cell.getAttribute('aria-label') ?? ''))`), 'Fill missing to finish the grid', 180);
    filledForPrint = true;
    if (!(await openPrint())) throw Error('The finished grid still cannot be printed');
  }
  await page.evaluate(`click('button', 'Print', dialog('Print or PDF'))`);
  await until(() => /printspooler/i.test(resumed()), 'Android printing', 60);
  await new Promise(resolve => setTimeout(resolve, 3000));
  screenshot('print');
  adb('shell', 'input', 'keyevent', '4');
  await until(() => /StudioActivity/.test(resumed()), 'the interface after closing printing', 30);
  step('print', { filledForPrint, printing: 'com.android.printspooler' });
  problems.push(...page.problems);
  adb('shell', 'cmd', 'connectivity', 'airplane-mode', 'disable');
  if (problems.length) throw Error('Page problems: ' + problems.join(' | '));
  writeFileSync(OUT + '/shell-receipt.json', JSON.stringify(receipt, null, 1) + '\n');
  console.log('SHELL_ANDROID_VERIFIED ' + JSON.stringify(receipt.steps.map(s => s.name)));
} catch (error) {
  try { screenshot('failure'); } catch { /* no screen */ }
  writeFileSync(OUT + '/shell-receipt.json', JSON.stringify({ ...receipt, error: String(error?.stack ?? error) }, null, 1) + '\n');
  throw error;
} finally {
  page?.close();
  try { adb('shell', 'settings', 'put', 'global', 'always_finish_activities', '0'); adb('shell', 'cmd', 'connectivity', 'airplane-mode', 'disable'); } catch { /* best effort */ }
}
