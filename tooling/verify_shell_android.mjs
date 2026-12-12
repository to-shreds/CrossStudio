// The 2.0 interface in the QA app on a disposable emulator, driven through its real WebView (Chrome
// DevTools protocol over adb). Run by tooling/check_shell_android.py, which prepares the device with
// 1.x data and passes what it expects in SHELL_EXPECT (JSON). Prints SHELL_ANDROID_VERIFIED.
import { checkSaved, fillOffline, observeWorker } from './offline_probe.mjs';
import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';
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
// CompleteJobStore allows 64 MiB. Node's default 1 MiB truncated a valid checkpoint
// after clue lookups in run 48934844136. Never print captured state on an ADB error.
const jobState = id => {
  try {
    return JSON.parse(execFileSync(ADB, ['-s', SERIAL, 'exec-out', 'run-as', PKG, 'cat', 'files/complete-jobs/' + id + '.json'],
      { encoding: 'utf8', timeout: 60000, maxBuffer: 64 * 1024 * 1024 }));
  } catch (error) { throw Error('Unable to read service checkpoint: ' + (error.code ?? error.name)); }
};
// Native screens (the system file picker), read with uiautomator.
const uiNodes = () => { adb('shell', 'uiautomator', 'dump', '/sdcard/shell-ui.xml'); return [...adb('shell', 'cat', '/sdcard/shell-ui.xml').matchAll(/<node [^>]*>/g)].map(match => match[0]); };
const attr = (node, name) => (new RegExp(' ' + name + '="([^"]*)"').exec(node) ?? [])[1] ?? '';
const findNode = pattern => uiNodes().find(node => pattern.test(attr(node, 'text')) || pattern.test(attr(node, 'content-desc')));
const tapNode = node => { const [x1, y1, x2, y2] = attr(node, 'bounds').match(/\d+/g).map(Number); adb('shell', 'input', 'tap', String((x1 + x2) >> 1), String((y1 + y2) >> 1)); };
/** Picks a file in the system picker: where the app opened it (Downloads), or through its list of places. */
async function pickDocument(name) {
  const exact = new RegExp('^' + name.replace(/\./g, '\\.') + '$');
  let node = await until(() => findNode(exact), name + ' in the picker', 20).catch(() => null);
  if (!node) {
    tapNode(await until(() => findNode(/^Show roots$/i), 'the picker’s list of places', 20));
    tapNode(await until(() => findNode(/^Downloads?$/), 'Downloads in the picker', 20));
    node = await until(() => findNode(exact), name + ' in Downloads', 20);
  }
  screenshot('clue-picker');
  tapNode(node);
}
/** A clue file in the local binary (Ginsberg) format, with one clue for each answer given (as tests/browser/autoclue.mjs in CrossWeb). */
function ginsberg(answers) {
  const bytes = [], int = n => bytes.push(n & 255, n >>> 8 & 255, n >>> 16 & 255, n >>> 24 & 255);
  const small = n => bytes.push(n & 255, n >>> 8 & 255);
  const text = value => { bytes.push(value.length); for (const c of value) bytes.push(c.charCodeAt(0)); };
  int(answers.length); answers.forEach(text); int(answers.length);
  answers.forEach((_, i) => { text('Kept clue ' + i); int(0); });
  answers.forEach((_, i) => { int(i); small(2); small(6); small(2024); bytes.push(0, 8); int(i); });
  return Buffer.from(bytes);
}

const focus = () => adb('shell', 'dumpsys', 'window').split('\n').filter(line => /mCurrentFocus/.test(line)).join(' ').trim();
/** Answers "System UI isn't responding" with Wait, as calm() in check_shell_android.py does; a dialog naming this app is a fault. */
async function answerSystemDialog() {
  const now = focus();
  if (!/Not Responding/.test(now)) return;
  if (now.includes(PKG)) throw Error('The app stopped responding: ' + now);
  console.log('SYSTEM_DIALOG ' + now.slice(0, 300));
  try { const wait = findNode(/^Wait$/i); if (wait) tapNode(wait); } catch (error) { console.log('SYSTEM_DIALOG_NOT_ANSWERED ' + error.message.slice(0, 200)); }
  await delay(3000);
}
/** What held the focus and the processor when the page did not answer (QA run 48917730505). */
function diagnose() {
  try { console.log('FOCUS ' + focus()); console.log(adb('shell', 'cat', '/proc/loadavg')); console.log(adb('shell', 'top', '-b', '-n', '1', '-m', '15')); }
  catch (error) { console.log('No diagnostics: ' + error.message); }
}

/**
 * The page connection. A WebView whose renderer is starved (a freshly booted emulator, System UI not
 * responding) can accept the DevTools socket and leave Runtime.enable unanswered; the connection is then
 * made again, up to five times, after answering any system dialog.
 */
async function connect() {
  await answerSystemDialog();
  for (let attempt = 1; ; attempt++) {
    try { return await connectOnce(); }
    catch (error) {
      if (attempt === 5 || !/Runtime\.enable timed out/.test(error.message)) { diagnose(); throw error; }
      console.log('PAGE_RECONNECT ' + attempt + ' ' + error.message);
      diagnose();
      await answerSystemDialog();
    }
  }
}

/** One page connection: Runtime.evaluate with a small DOM helper, plus console errors and CSP reports. */
async function connectOnce() {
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
  const send = (method, params = {}, timeout = 120000) => new Promise((resolve, reject) => {
    const id = ++serial, timer = setTimeout(() => reject(Error(method + ' timed out')), timeout);
    pending.set(id, value => { clearTimeout(timer); value.error ? reject(Error(JSON.stringify(value.error))) : resolve(value.result); });
    socket.send(JSON.stringify({ id, method, params }));
  });
  const close = () => { socket.close(); try { adb('forward', '--remove', 'tcp:' + port); } catch { /* gone */ } };
  try { await send('Runtime.enable', {}, 45000); await send('Log.enable'); } catch (error) { close(); throw error; }
  const evaluate = async expression => {
    const result = await send('Runtime.evaluate', { expression: '(async()=>{' + HELPERS + 'return (' + expression + ');})()', awaitPromise: true, returnByValue: true });
    if (result.exceptionDetails) throw Error(result.exceptionDetails.exception?.description ?? result.exceptionDetails.text);
    return result.result.value;
  };
  return { evaluate, problems, close, send };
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
  const probe = projects.find(p => p.id === 'offline-probe');
  return { probe: probe && JSON.parse(probe.body).puzzle, projects: projects.map(p => p.id).sort(), checkpoints: checkpoints.map(c => c.puzzleId),
    marker: settings.find(s => s.id === 'migration:android-1x')?.value ?? null, jobs: settings.filter(s => s.id.startsWith('job:')).map(s => s.id.slice(4)) };
};
`;

let page = null;
try {
  console.log('WebView ' + adb('shell', 'dumpsys', 'webviewupdate').split('\n').find(line => /Current WebView package/.test(line))?.trim());
  adb('shell', 'cmd', 'connectivity', 'airplane-mode', 'enable');
  adb('shell', 'svc', 'wifi', 'disable');
  adb('shell', 'svc', 'data', 'disable');
  await until(() => adb('shell', 'settings', 'get', 'global', 'airplane_mode_on') === '1', 'airplane mode', 15);
  const network = () => adb('shell', 'dumpsys', 'connectivity').split('\n').find(line => /Active default network/.test(line))?.trim();
  await until(() => !/Active default network: \d+/.test(network()), 'network disconnection', 30);
  step('airplane mode', { enabled: true, connectivity: network() });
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
  const problems = [...page.problems];
  await page.evaluate(`(() => {
    const key = 'org.crossweb.preferences.v1';
    localStorage.setItem(key,JSON.stringify({...JSON.parse(localStorage.getItem(key) || '{}'),backgroundFill:false}));
    return true;
  })()`);
  await page.send('Page.enable');
  await page.send('Page.addScriptToEvaluateOnNewDocument', { source: '(' + observeWorker.toString() + ')()' });
  await page.send('Page.reload', { ignoreCache: true });
  await fillOffline(page, until, step);
  screenshot('solved');
  problems.push(...page.problems);
  page.close(); page = null;
  adb('shell', 'am', 'force-stop', PKG);
  const reopenAt = Date.now();
  adb('shell', 'am', 'start', '-W', '-n', STUDIO);
  page = await connect();
  await until(() => page.evaluate(`!!find('.cw-heading strong','Offline probe')`), 'reopened offline project', 120);
  await checkSaved(page, until);
  step('offline reopen', { coldToVerifiedMs: Date.now() - reopenAt, cells: 225, locks: 2, authoredClues: 1, memory: adb('shell', 'dumpsys', 'meminfo', PKG).split('\n').find(l => /TOTAL PSS/.test(l))?.trim() });
  const layout = await page.evaluate(`(() => {
    const root = document.scrollingElement;
    const box = sel => document.querySelector(sel).getBoundingClientRect();
    const grid = box('.cw-board'), clues = box('.cw-header .cw-screen-switch');
    const keyboard = document.querySelector('.cw-keypad');
    const first = document.querySelector('.cw-cell--selected').dataset.index;
    return { width: innerWidth, height: innerHeight, page: [root.scrollWidth, root.scrollHeight], first,
      board: [grid.width, grid.height], keys: keyboard ? keyboard.querySelectorAll('.cw-key').length : 0,
      fits: grid.left >= 0 && grid.right <= innerWidth && grid.top >= 0 && grid.bottom <= innerHeight &&
        (!keyboard || keyboard.getBoundingClientRect().bottom <= innerHeight + 0.5) &&
        clues.top < 24 && clues.right > innerWidth - 24 };
  })()`);
  if (!layout.fits || layout.width !== layout.page[0] || layout.height !== layout.page[1])
    throw Error('Unexpected puzzle overflow: ' + JSON.stringify(layout));
  screenshot('reopened');
  await page.evaluate(`click('.cw-header .cw-screen-switch', 'Clues')`);
  await until(() => page.evaluate(`!!find('.cw-editor-full .cw-clue-list-row.cw-current input', /Clue for/)`), 'selected answer in All Clues');
  screenshot('all-clues');
  adb('shell', 'input', 'keyevent', '4');
  await until(() => page.evaluate(`!document.querySelector('.cw-editor-full')`), 'Back from All Clues');
  if (await page.evaluate(`document.querySelector('.cw-cell--selected').dataset.index`) !== layout.first)
    throw Error('Back from All Clues lost the selected square');
  step('puzzle fits and Clues returns', layout);
  adb('shell', 'cmd', 'connectivity', 'airplane-mode', 'disable');
  adb('shell', 'svc', 'data', 'enable');
  adb('shell', 'svc', 'wifi', 'enable');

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
  const openEditor = async () => {
    if (!await page.evaluate(`!!find('section', 'Clue editor')`)) {
      await page.evaluate(`click('.cw-header .cw-screen-switch', 'Clues')`);
    }
    await until(() => page.evaluate(`!!find('section', 'Clue editor')`), 'the clue editor');
  };
  await openEditor();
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
  const notification = await until(() => adb('shell', 'dumpsys', 'notification', '--noredact').split('\n').find(
    line => line.includes('NotificationRecord') && line.includes(PKG) && /id=4101|[|]4101[|]/.test(line)), 'progress notification 4101', 30);
  step('complete puzzle started', { job, status: first.status, notification: 4101 });
  problems.push(...page.problems);
  screenshot('job-running');

  // The WebView is destroyed: Home, then the app swiped away in Recents (am stack remove removes the task the
  // same way). Writing "Don't keep activities" with settings put does nothing until Android restarts (it is
  // read at boot; QA run 48929134851), and Android keeps a process that runs a foreground service.
  page.close(); page = null;
  adb('shell', 'input', 'keyevent', '3');
  const task = await until(() => (/com\.jon\.crosswordstudio\.qa\/com\.jon\.crosswordstudio\.StudioActivity t(\d+)/.exec(adb('shell', 'dumpsys', 'activity', 'activities')) ?? [])[1], 'the interface task', 30);
  adb('shell', 'am', 'stack', 'remove', task);
  // The task, and with it the activity and its WebView, is gone from Android's list of tasks. (The whole activity
  // dump still named StudioActivity afterwards in QA run 48929946133, though the home screen showed.)
  await until(() => !new RegExp('taskId=' + task + ':').test(adb('shell', 'am', 'stack', 'list')), 'the interface task to be removed', 30);
  const service = adb('shell', 'dumpsys', 'activity', 'services', PKG);
  const serviceMemory = adb('shell', 'dumpsys', 'meminfo', PKG).split('\n').find(l => /TOTAL PSS/.test(l))?.trim();
  await delay(15000);
  const later = jobState(job);
  const progressed = later.status !== 'running' || later.updatedAt > first.updatedAt;
  step('runs without the interface', { serviceRunning: /CompleteJobService/.test(service), progressNotification: !!notification, serviceMemory, before: first.status, after: later.status, progressed });
  if (first.status === 'running' && !/CompleteJobService/.test(service) && later.status === 'running') throw Error('The service is not running the search');
  if (!progressed) throw Error('The search made no progress without the interface');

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
  problems.push(...page.problems);
  page.close(); page = null;

  // 5. Offline: the interface and its engine load from the APK alone.
  adb('shell', 'cmd', 'connectivity', 'airplane-mode', 'enable');
  adb('shell', 'svc', 'wifi', 'disable');
  adb('shell', 'svc', 'data', 'disable');
  await until(() => !/Active default network: \d+/.test(network()), 'network disconnection', 30);
  adb('shell', 'am', 'force-stop', PKG);
  adb('shell', 'am', 'start', '-W', '-n', STUDIO);
  page = await connect();
  await until(() => page.evaluate(`!!document.querySelector('[role=grid]')`), 'the grid offline', 120);
  await checkSaved(page, until);
  const offline = await page.evaluate(`({ online: navigator.onLine, resources: performance.getEntriesByType('resource').map(e => e.name) })`);
  const foreign = offline.resources.filter(name => !name.startsWith(ORIGIN + '/') && !name.startsWith('blob:') && !name.startsWith('data:'));
  if (foreign.length) throw Error('The interface requested other hosts: ' + foreign.join(', '));
  screenshot('offline');
  step('offline', { online: offline.online, resources: offline.resources.length });

  // 6. Print or PDF: the solution is laid out offline in a separate page and Android printing opens.
  const openPrint = async () => {
    await page.evaluate(`click('button', 'Menu')`);
    await until(() => page.evaluate(`!!find('.cw-menu-group', 'Files & submission')`), 'the menu accordion');
    await page.evaluate(`click('.cw-menu-group', 'Files & submission')`);
    await until(() => page.evaluate(`!!find('.cw-dropmenu button', 'Print or PDF')`), 'the open Files group');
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

  // 7. The Ginsberg clue file (K6): chosen in the system picker, the app keeps it as 1.x did. After a
  // restart, still offline, it is still chosen, the page reads its exact bytes from the app's own
  // route, and Autoclue clues from it. Disconnecting stops keeping it. The grid is complete (step 6).
  const openAutoclue = async () => {
    await openEditor();
    await page.evaluate(`!!find('section', 'Autoclue') || click('button', 'Autoclue', find('section', 'Clue editor'))`);
    await until(() => page.evaluate(`!!find('section', 'Autoclue')`), 'the Autoclue bar');
    await page.evaluate(`(() => { const source = find('section', 'Autoclue').querySelector('details.cw-clue-source-details'); source.open = true; return true; })()`);
  };
  const answers = await page.evaluate(`(() => {
    const cells = [...document.querySelectorAll('[role=grid].cw-board [role=gridcell]')].map(cell => {
      const label = cell.getAttribute('aria-label') ?? '', at = /row (\\d+), column (\\d+), ([^,]+)/.exec(label);
      return at ? { row: +at[1], column: +at[2], value: at[3] } : null; }).filter(Boolean);
    const size = Math.max(...cells.map(c => c.row)), grid = new Map(cells.map(c => [(c.row - 1) * size + c.column - 1, c.value]));
    const letter = index => { const value = grid.get(index); return /^[A-Z]$/.test(value ?? '') ? value : null; };
    const open = index => grid.has(index) && grid.get(index) !== 'black square';
    const found = [];
    for (let index = 0; index < size * size; index++) for (const [step, first] of [[1, index % size === 0 || !open(index - 1)], [size, index < size || !open(index - size)]]) {
      if (!open(index) || !first) continue;
      let word = '', at = index, whole = true;
      while (at < size * size && open(at) && (step === size || Math.floor(at / size) === Math.floor(index / size))) { const l = letter(at); if (!l) whole = false; word += l ?? '?'; at += step; }
      if (whole && word.length >= 3) found.push(word);
    }
    return found; })()`);
  if (!answers.length) throw Error('The grid has no complete answers to clue from the kept file');
  const clueBytes = ginsberg(answers);
  writeFileSync(OUT + '/k6.cluedata', clueBytes);
  adb('push', OUT + '/k6.cluedata', '/sdcard/Download/k6.cluedata');
  try { adb('shell', 'content', 'call', '--uri', 'content://media', '--method', 'scan_volume', '--arg', 'external_primary'); } catch { /* the picker lists the folder itself */ }
  await openAutoclue();
  if (await page.evaluate(`!!find('section', 'Autoclue').querySelector('input[type=file]')`)) throw Error('The app offers a page file input instead of the system picker');
  await page.evaluate(`click('button', 'Choose clue file', find('section', 'Autoclue'))`);
  await until(() => /documentsui/i.test(resumed()), 'the system file picker', 30);
  await pickDocument('k6.cluedata');
  await until(() => /StudioActivity/.test(resumed()), 'the interface after choosing', 30);
  await until(() => page.evaluate(`!!find('.cw-clue-filename', 'k6.cluedata')`), 'the chosen file in Autoclue', 30);
  const keptPref = adb('shell', 'run-as', PKG, 'cat', 'shared_prefs/studio2.xml');
  if (!/name="clueFile">content:\/\//.test(keptPref)) throw Error('The choice was not kept in the 2.0 preferences: ' + keptPref);
  screenshot('clue-chosen');
  problems.push(...page.problems);
  page.close(); page = null;
  adb('shell', 'am', 'force-stop', PKG);
  adb('shell', 'am', 'start', '-W', '-n', STUDIO);
  page = await connect();
  await until(() => page.evaluate(`!!document.querySelector('[role=grid]')`), 'the grid after the restart', 120);
  await openAutoclue();
  await until(() => page.evaluate(`!!find('.cw-clue-filename', 'k6.cluedata')`), 'the kept file after the restart', 30);
  const readBack = await page.evaluate(`(async () => {
    const response = await fetch('/api/clue-file', { cache: 'no-store' });
    const digest = new Uint8Array(await crypto.subtle.digest('SHA-256', await response.arrayBuffer()));
    return response.status + ':' + [...digest].map(b => b.toString(16).padStart(2, '0')).join(''); })()`);
  if (readBack !== '200:' + createHash('sha256').update(clueBytes).digest('hex')) throw Error('The kept file read back differs: ' + readBack);
  await page.evaluate(`(() => {
    const bar = find('section', 'Autoclue'), set = (select, value) => {
      Object.getOwnPropertyDescriptor(HTMLSelectElement.prototype, 'value').set.call(select, value); select.dispatchEvent(new Event('change', { bubbles: true })); };
    if (find('input[type=radio]', 'Standard Autoclue', bar)) click('input[type=radio]', 'Standard Autoclue', bar);
    set(bar.querySelector('select[aria-label="Autoclue difficulty"]'), '2');
    set(bar.querySelector('select[aria-label="Clues to fill"]'), 'empty');
    return true; })()`);
  await page.evaluate(`click('button', 'Run Autoclue', find('section', 'Autoclue'))`);
  const summary = await until(() => page.evaluate(`(() => { const text = find('[role=status]', 'Autoclue results')?.textContent ?? '';
    return /Autoclue (finished|stopped early)\\. \\d+ clues? applied/.test(text) ? text : null; })()`), 'Autoclue from the kept file', 120);
  const applied = Number(/(\d+) clues? applied/.exec(summary)[1]);
  if (answers.length !== 70 || applied !== 69 || /Unreadable|truncated|invalid/i.test(summary)) throw Error('Autoclue did not clue from the kept file: ' + summary);
  await openAutoclue();
  screenshot('clue-kept');
  await page.evaluate(`click('button', 'Disconnect file', find('section', 'Autoclue'))`);
  await until(() => /name="clueFile"(\s*\/>|><\/string>)/.test(adb('shell', 'run-as', PKG, 'cat', 'shared_prefs/studio2.xml')), 'the app to stop keeping the file', 30);
  await until(() => page.evaluate(`!!find('button', 'Choose clue file', find('section', 'Autoclue'))`), 'Choose clue file after disconnecting', 30);
  step('kept clue file', { answers: answers.length, applied, bytes: clueBytes.length, restartedOffline: true, readBack: 'same SHA-256', disconnected: true });
  // With the 69 local clues and the constructor's clue already in place,
  // a service job can validate and finish offline without a clue lookup.
  await page.evaluate(`click('input[type=radio]', 'Complete Puzzle', find('section', 'Autoclue'))`);
  await until(() => page.evaluate(`!!find('button','Start Complete Puzzle') && !find('button','Start Complete Puzzle').disabled`), 'the second job');
  await page.evaluate(`click('button','Start Complete Puzzle')`);
  const completed = await until(() => jobFiles().find(name => name !== job + '.json')?.replace(/\.json$/, ''), 'the second service job', 30);
  const final = await until(() => {
    const state = jobState(completed);
    return state.status !== 'running' ? state : null;
  }, 'native completion with local clues', 120);
  const best = final.best?.summary;
  step('native completion', { status: final.status, elapsedMs: final.elapsedMs, clued: best?.clued, answers: best?.answers, hardOk: best?.hardOk });
  if (final.status !== 'complete' || !best?.hardOk || !best.complete || best.clued !== 70 || best.answers !== 70)
    throw Error('Native job did not complete the checked grid: ' + final.message);
  problems.push(...page.problems);
  adb('shell', 'cmd', 'connectivity', 'airplane-mode', 'disable');
  if (problems.length) throw Error('Page problems: ' + problems.join(' | '));
  writeFileSync(OUT + '/shell-receipt.json', JSON.stringify(receipt, null, 1) + '\n');
  console.log('SHELL_ANDROID_VERIFIED ' + JSON.stringify(receipt.steps.map(s => s.name)));
} catch (error) {
  try { console.log('PAGE_STATUS ' + await page?.evaluate('status() + " " + document.body.innerText.slice(0, 600)')); } catch { /* disconnected */ }
  try { screenshot('failure'); } catch { /* no screen */ }
  if (page?.problems.length) console.log('PAGE_PROBLEMS ' + page.problems.join(' | ').slice(0, 4000));
  writeFileSync(OUT + '/shell-receipt.json', JSON.stringify({ ...receipt, error: String(error?.stack ?? error) }, null, 1) + '\n');
  throw error;
} finally {
  page?.close();
  try {
    adb('shell', 'cmd', 'connectivity', 'airplane-mode', 'disable');
    adb('shell', 'svc', 'data', 'enable');
    adb('shell', 'svc', 'wifi', 'enable');
  } catch { /* best effort */ }
}
