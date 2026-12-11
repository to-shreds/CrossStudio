// The QA app must be showing Puzzles > Solve puzzles. Exercise its real WebView and native source transport.
import { execFileSync } from 'node:child_process';
import { mkdirSync, writeFileSync } from 'node:fs';
import { setTimeout as delay } from 'node:timers/promises';
const adb = (...args) => execFileSync(process.env.CROSSWORD_ADB || '.build-tools/platform-tools/platform-tools/adb',
  ['-s','emulator-5554',...args],{encoding:'utf8',timeout:30000}).trim();
const pkg = 'com.jon.crosswordstudio.qa';
let pid='';
for(let attempt=0;attempt<45 && !pid;attempt++) {
  try { pid=adb('shell','pidof',pkg).split(' ')[0]; } catch {}
  if(!pid) await delay(1000);
}
if (!/^\d+$/.test(pid)) throw Error('Start the QA solving screen on the disposable emulator.');
const port = adb('forward','tcp:0','localabstract:webview_devtools_remote_'+pid);
const origin = 'https://appassets.androidplatform.net/solving/index.html';
let socket;
const pending = new Map();
try {
  let tab;
  for(let n=0;n<45 && !tab;n++) {
    try {tab=(await (await fetch('http://127.0.0.1:'+port+'/json')).json()).find(page=>page.url===origin);} catch {}
    if(!tab) await delay(1000);
  }
  if(!tab) throw Error('The QA solving WebView did not open.');
  socket = new WebSocket(tab.webSocketDebuggerUrl);
  await new Promise((resolve,reject)=>{socket.onopen=resolve;socket.onerror=reject;});
  socket.onmessage=({data})=>{
    const message=JSON.parse(data), done=pending.get(message.id);
    if(done) {pending.delete(message.id);done(message);}
  };
  let serial=0;
  async function evaluate(expression) {
    const id=++serial;
    const response=new Promise((resolve,reject)=>{
      const timer=setTimeout(()=>reject(Error('Android solving screen timed out')),120000);
      pending.set(id,value=>{clearTimeout(timer);resolve(value);});
    });
    socket.send(JSON.stringify({id,method:'Runtime.evaluate',params:{expression,awaitPromise:true,returnByValue:true}}));
    const result=await response;
    if(result.error || result.result?.exceptionDetails) throw Error(JSON.stringify(result.error || result.result.exceptionDetails));
    return result.result.result.value;
  }
  const ids=await evaluate("import(location.origin+'/solving/sources.js').then(m=>m.sources.map(s=>s.id))");
  const receipts=[], failures=[];
  for (const id of ids) {
    try {
      const receipt=await evaluate(`(async()=>{
        const element=id=>document.getElementById(id);
        const wait=async check=>{
          for(let n=0;n<240;n++){
            const value=check();
            if(value) return value;
            const message=element('message').textContent;
            if(/Unavailable:|source returned|could not|unsupported|do not fit/i.test(message)) throw Error(message);
            await new Promise(r=>setTimeout(r,200));
          }
          throw Error('Timed out on '+document.title+' '+element('message').textContent);
        };
        const {listSaved}=await import(location.origin+'/solving/library.js');
        const id=${JSON.stringify(id)};
        element('archive').click();
        element('source').value=id;
        element('source').dispatchEvent(new Event('change'));
        const row=await wait(()=>{
          const rows=[...element('items').children].filter(r=>r.querySelector('button')?.textContent==='Solve');
          return (id==='greene' && rows.find(r=>r.textContent.includes('Purim 5763'))) || rows[0];
        });
        row.querySelector('button').click();
        await wait(()=>!element('solver').hidden && element('board').children.length);
        const saved=(await listSaved()).find(s=>s.source===id && s.puzzle.title===element('title').textContent);
        if(!saved || !saved.puzzle.entries.length) throw Error('Missing imported puzzle');
        element('back').click();
        return {source:id,title:saved.puzzle.title,width:saved.puzzle.width,height:saved.puzzle.height,entries:saved.puzzle.entries.length};
      })()`);
      receipts.push(receipt);
      console.log(JSON.stringify(receipt));
    } catch(error) {
      const detail=String(error);
      failures.push({source:id,error:detail});
      console.error(id,detail);
    }
  }
  mkdirSync('build/device-checks',{recursive:true});
  writeFileSync('build/device-checks/solving.json',JSON.stringify({passed:!failures.length,liveImports:receipts,failures},null,2)+'\n');
  if (failures.length) throw Error(failures.length+' solving archives failed on Android.');

} finally {
  socket?.close();
  adb('forward','--remove','tcp:'+port);
}
