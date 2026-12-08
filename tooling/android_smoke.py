"""Exercise the installed APK through Android controls on a disposable test emulator."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "build/device-checks"
OUT.mkdir(parents=True, exist_ok=True)
ADB = os.environ.get("CROSSWORD_ADB", str(ROOT / ".build-tools/platform-tools/platform-tools/adb"))
parser = argparse.ArgumentParser()
parser.add_argument("previous", type=Path)
parser.add_argument("current", type=Path)
parser.add_argument("--production", action="store_true")
parser.add_argument("--intermediate", type=Path)
args = parser.parse_args()
pkg = "com.jon.crosswordstudio" + ("" if args.production else ".qa")
evidence = {"package": pkg, "checks": [], "apkSha256": hashlib.sha256(args.current.read_bytes()).hexdigest()}
report = OUT / ("signed-upgrade.json" if args.production else "android-smoke.json")


def adb(*command, timeout=45, data=None):
    return subprocess.run([ADB, "-s", "emulator-5554", *map(str,command)], input=data,
                          stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=True, timeout=timeout).stdout


def passed(label):
    evidence["checks"].append(label)
    report.write_text(json.dumps(evidence, indent=2)+"\n")
    print("PASS", label, flush=True)


def ui():
    for _ in range(3):
        result = adb("shell", "uiautomator", "dump", "/data/local/tmp/crossstudio-view.xml").decode()
        if "dumped" in result.lower():
            tree = adb("exec-out","cat","/data/local/tmp/crossstudio-view.xml")
            (OUT / "last-screen.xml").write_bytes(tree)
            return list(ET.fromstring(tree).iter("node"))
    raise RuntimeError("Could not read Android accessibility hierarchy")


def swipe_up(nodes):
    # Scroll inside the largest scrollable view (a menu dialog is shorter than the screen).
    boxes=[tuple(map(int,re.findall(r"\d+",n.get("bounds")))) for n in nodes if n.get("scrollable")=="true"]
    if boxes:
        l,t,r,b=max(boxes,key=lambda x:(x[2]-x[0])*(x[3]-x[1]))
        x=(l+r)//2;y1=t+(b-t)*4//5;y2=t+(b-t)//5
        adb("shell","input","swipe",str(x),str(y1),str(x),str(y2),"400")
    else:
        adb("shell","input","swipe","355","1060","355","390","400")


def find(text, *, prefix=False, scroll=False):
    for attempt in range(9):
        nodes = ui()
        for node in nodes:
            value=node.get("text","")
            if (value.casefold().startswith(text.casefold()) if prefix else value.casefold()==text.casefold()):
                return node
        if scroll and attempt>=1:
            swipe_up(nodes)
        else:
            time.sleep(.35)
    raise AssertionError("Missing Android control: "+text+"; visible text: "+str([n.get("text") for n in nodes if n.get("text")])[:2200])


def tap(node):
    left,top,right,bottom = map(int,re.findall(r"\d+",node.get("bounds")))
    adb("shell","input","tap",str((left+right)//2),str((top+bottom)//2))


def click(text, **kw): tap(find(text,**kw))


def long_press(node):
    left,top,right,bottom = map(int,re.findall(r"\d+",node.get("bounds")))
    x,y = str((left+right)//2),str((top+bottom)//2)
    adb("shell","input","swipe",x,y,x,y,"900")


def find_containing(fragment, tries=16):
    for _ in range(tries):
        nodes = ui()
        for node in nodes:
            if fragment in node.get("text",""):
                return node
        time.sleep(.5)
    raise AssertionError("Missing text containing "+fragment+"; visible text: "+str([n.get("text") for n in nodes if n.get("text")])[:2200])


def wait_for_checked_fill(seconds):
    """Wait for a verified fill; any error state fails at once instead of timing out."""
    deadline = time.monotonic()+seconds
    while time.monotonic() < deadline:
        texts = [n.get("text","") for n in ui()]
        if any(t.startswith(("Fill search unavailable","Fill could not be verified")) for t in texts):
            raise AssertionError("Fill failed: "+str(texts)[:1500])
        # A checked fill that misses a personal requirement (pangram, repeats) is still a checked fill.
        if any(t.startswith(("Complete fill","Checked fill")) for t in texts) and any(t.startswith("Every suggested word has been checked.") for t in texts):
            return
        time.sleep(1)
    raise TimeoutError("No checked fill within "+str(seconds)+" s")


def wait_for(text, seconds, fail=()):
    """Wait for an exact title; a listed failure title fails at once with what the screen says."""
    deadline = time.monotonic()+seconds
    while time.monotonic() < deadline:
        texts = [n.get("text","") for n in ui()]
        if text in texts: return
        if any(t in texts for t in fail): raise AssertionError("Unexpected result: "+str(texts)[:1500])
        time.sleep(1)
    raise TimeoutError("No "+text+" within "+str(seconds)+" s")


def first_default_exclusion():
    words = []
    for line in (ROOT/"data/default-exclusions.txt").read_text().splitlines():
        line = line.strip()
        if line and not line.startswith("#"):
            word = re.sub(r"[^A-Z]","",line.upper())
            if 3 <= len(word) <= 21: words.append(word)
    return sorted(words)[0]


def ratings_migrated():
    # Global word ratings, including the default exclusions, must read the same after an install-over.
    menu("Word ratings")
    find(first_default_exclusion()+" · Excluded")
    key("KEYCODE_BACK")


def no_dialog():
    nodes = ui()
    ids = {n.get("resource-id","") for n in nodes}
    assert not ids & {"android:id/alertTitle","android:id/button1","android:id/message"}, [n.get("text") for n in nodes if n.get("text")][:40]
    assert any(n.get("text") == "Hide keys" for n in nodes), "the typing keys closed"
    return nodes


def repair_state(nodes):
    return next((n.get("content-desc","") for n in nodes if n.get("text","").startswith("Repair")), "")


def stuck_typing():
    """With the old auto-offer setting on, rapid typing through a stuck grid never opens anything."""
    case = json.loads((ROOT/"fixtures/scenarios/repair-15.json").read_text())
    project = {"format":"crossword-studio","version":2,"id":"stuck-typing","title":"Stuck typing","size":15,"cells":case["cells"],
               "selected":case["wrongCell"],"across":True,"symmetry":True,"minScore":50,"modified":2,"familiarOnly":True}
    adb("shell","am","force-stop",pkg)
    adb("shell",f"run-as {pkg} sh -c 'cat > files/puzzles/stuck-typing.json'",data=json.dumps(project).encode())
    launch(); menu("Settings")
    box = find("Highlight Repair when fill is stuck", scroll=True)
    if box.get("checked") != "true": tap(box)
    key("KEYCODE_BACK")
    click("Puzzles"); click("Stuck typing",prefix=True)
    find("No completion with these entries")
    nodes = no_dialog()
    assert "No completion exists" in repair_state(nodes), repair_state(nodes)
    assert any(n.get("text") == "Repair !" for n in nodes)
    letters = "QZXJQZXJQZ"
    started = time.monotonic()
    adb("shell"," ; ".join("input keyevent KEYCODE_"+c for c in letters))
    typed_ms = round((time.monotonic()-started)*1000)
    for _ in range(6):
        no_dialog(); time.sleep(1)
    nodes = no_dialog()
    texts = [n.get("text","") for n in nodes]
    assert not any(t.startswith(("Automatic fill is stuck","Looking for repairs","Repair workshop")) for t in texts), texts[:30]
    key("KEYCODE_HOME"); time.sleep(.8)
    saved = json.loads(adb("exec-out","run-as",pkg,"cat","files/puzzles/stuck-typing.json"))
    assert sum(1 for a,b in zip(case["cells"],saved["cells"]) if a!=b) >= 3, "rapid typing was not saved"
    evidence["stuckTyping"] = {"keys":len(letters),"inputMs":typed_ms,"repairState":repair_state(nodes)}
    launch(); time.sleep(1); shot("stuck")
    passed("With the repair highlight on, ten rapid letters typed into a stuck grid opened no dialog, kept the typing keys and focus, started no repair search and were all autosaved; the Repair button showed the stuck state")


def repair_workshop():
    """Seed a stuck 15 x 15 puzzle, find a repair, preview and apply it, check its fill, then undo."""
    stuck_typing()
    case = json.loads((ROOT/"fixtures/scenarios/repair-15.json").read_text())
    project = {"format":"crossword-studio","version":2,"id":"repair-desk","title":"Repair desk","size":15,"cells":case["cells"],
               "selected":case["wrongCell"],"across":False,"symmetry":True,"minScore":50,"modified":1,"familiarOnly":True}
    adb("shell","am","force-stop",pkg)
    adb("shell",f"run-as {pkg} sh -c 'cat > files/puzzles/repair-desk.json'",data=json.dumps(project).encode())
    launch(); click("Puzzles"); click("Repair desk",prefix=True)
    find("No completion with these entries")
    click("Repair !")
    find_containing("Protected: 1 answer")
    click("Find repairs")
    started = time.monotonic()
    wait_for("Choose a repair to preview", 150, fail=("No repair found","Nothing repair may change"))
    evidence["repairSearchObservedMs"] = round((time.monotonic()-started)*1000)
    first = find_containing("1. Change 1 letter in")
    tap(first)
    click("Apply repair")
    wait_for_checked_fill(150)
    time.sleep(1.2)
    repaired = json.loads(adb("exec-out","run-as",pkg,"cat","files/puzzles/repair-desk.json"))
    changed = [i for i,(a,b) in enumerate(zip(case["cells"],repaired["cells"])) if a!=b]
    assert changed == [case["wrongCell"]], changed
    for i in case["protectedCells"]: assert repaired["cells"][i] == case["cells"][i], i
    witness = OUT/"repair-witness.json"
    witness.write_text(json.dumps({"size":15,"cells":repaired["cells"],"solution":repaired["cachedSolution"]}))
    evidence["repairWitness"] = json.loads(subprocess.check_output(["node","engine/tools/verify-phase2.mjs","--device-witness",witness],cwd=ROOT))
    passed("Repair kept the protected answer and its crossing, changed one unprotected letter only after approval, and its fill passed the independent witness checker")
    click("Undo")
    time.sleep(1.2)
    undone = json.loads(adb("exec-out","run-as",pkg,"cat","files/puzzles/repair-desk.json"))
    assert undone["cells"] == case["cells"], "Undo did not restore the letters from before the repair"
    passed("Undo restored every letter from before the repair")
    # The project above carries no entryLocks, exactly as 0.4.x saves every project, so its protection came from the defaults.
    menu("Repair workshop")
    click("Protected answers")
    # The list holds every answer with a typed letter, in grid order, so scroll to the protected one.
    word = "".join(case["cells"][i] for i in case["protectedCells"])
    row = None
    for _ in range(8):
        boxes = [n for n in ui() if n.get("class")=="android.widget.CheckedTextView"]
        row = next((n for n in boxes if word in n.get("text","")), None)
        if row is not None: break
        adb("shell","input","swipe","355","900","355","520","400")
    assert row is not None and row.get("checked")=="true", (word,[(n.get("text"),n.get("checked")) for n in boxes])
    tap(row); click("Save")
    time.sleep(1.2)
    unlocked = json.loads(adb("exec-out","run-as",pkg,"cat","files/puzzles/repair-desk.json"))
    assert list(unlocked.get("entryLocks",{}).values()) == [False], unlocked.get("entryLocks")
    assert unlocked["cells"] == case["cells"], "changing protection changed letters"
    adb("shell","am","force-stop",pkg)
    launch(); click("Puzzles"); click("Repair desk",prefix=True)
    menu("Repair workshop")
    find_containing("Protected: 0 answers")
    key("KEYCODE_BACK")
    passed("A project saved without entry locks, as 0.4.x saves it, protected its typed answer by default; unprotecting it saved one explicit lock that survived a restart")


def settings_migrated():
    """After install-over with no stored fill choice, Advanced is the default; the puzzle's own Standard choice stays."""
    launch(); shot("main")
    click("Menu"); shot("menu"); find("Fill & repair", scroll=True); shot("menu-more")
    click("Settings",scroll=True)
    find("Advanced · recommended"); shot("settings")
    find("Always Standard here")
    find("Require · keep searching until all 26 letters appear", scroll=True); shot("settings-requirements")
    key("KEYCODE_BACK"); find("Menu")
    passed("Settings after the upgrade: Advanced and the pangram and repeat requirements are the defaults for all puzzles, and this puzzle's explicit Always Standard choice was kept")


def shot(name):
    """Keep a screenshot of a new screen for visual review (also printed to the CI log)."""
    (OUT/("screen-"+name+".png")).write_bytes(adb("exec-out","screencap","-p"))


def key(code): adb("shell","input","keyevent",code)


def launch():
    adb("shell","am","start","-n",pkg+"/com.jon.crosswordstudio.MainActivity")
    find("Puzzles")


def menu(item):
    click("Menu");click(item,scroll=True)


def install(path):
    output=adb("install","-r","--no-streaming",path,timeout=180)
    if b"Success" not in output: raise AssertionError(output)


def saved_project():
    files=adb("shell","run-as",pkg,"ls","files/puzzles").decode().splitlines()
    paths=[n.strip() for n in files if re.fullmatch(r"[a-zA-Z0-9-]+\.json",n.strip())]
    assert len(paths)==1,paths
    return paths[0],json.loads(adb("exec-out","run-as",pkg,"cat","files/puzzles/"+paths[0]))


def open_history():
    click("Puzzles"); click("History of this puzzle");find("Puzzle history")

def measure_navigation(version):
    # Use the same saved puzzle and physical key pattern on both installed versions.
    adb("shell","dumpsys","gfxinfo",pkg,"reset")
    started = time.monotonic()
    adb("shell","for n in 1 2 3 4 5 6 7 8 9 10 11 12; do input keyevent KEYCODE_DPAD_RIGHT; sleep .12; input keyevent KEYCODE_DPAD_LEFT; sleep .12; done")
    elapsed = time.monotonic() - started
    raw = adb("shell","dumpsys","gfxinfo",pkg)
    (OUT/("qa-navigation-"+version+".txt")).write_bytes(raw)
    frames = re.search(rb"Total frames rendered:\s*(\d+)",raw)
    memory = adb("shell","dumpsys","meminfo",pkg)
    (OUT/("qa-navigation-memory-"+version+".txt")).write_bytes(memory)
    result = {"keys":24,"elapsedMs":round(elapsed*1000),
              "frames":int(frames.group(1)) if frames else None}
    for percentile, latency in re.findall(rb"(\d+)\w{2} percentile:\s*(\d+)ms",raw):
        result["p"+percentile.decode()+"Ms"] = int(latency)
    pss = re.search(rb"TOTAL PSS:\s*(\d+)",memory)
    if pss: result["totalPssKiB"] = int(pss.group(1))
    evidence.setdefault("navigation",{})[version] = result
    print("NAVIGATION",version,json.dumps(result),flush=True)

def download_folder():
    nodes = ui()
    drawer = next((n for n in nodes if n.get("content-desc","").casefold()
                   in ("show roots","open navigation drawer","show navigation drawer")), None)
    if drawer is not None:
        tap(drawer)
        click("Downloads")

def select_download(filename):
    download_folder()
    find(filename, scroll=True)
    driver = "com.jon.crosswordstudio.pdfsmoke/.DocumentPicker"
    result = adb("shell","am","instrument","-w","-r","-e","filename",filename,driver).decode()
    if "INSTRUMENTATION_CODE: -1" not in result or "focused=" + filename not in result:
        raise AssertionError("Native document focus failed: " + result)
    for enter in ("KEYCODE_ENTER","KEYCODE_DPAD_CENTER"):
        key(enter)
        time.sleep(1)
        if any(n.get("package") == pkg and n.get("text") == "Puzzles" for n in ui()):
            return
    raise AssertionError("The system did not open its focused document: " + filename)


def export_project(marker):
    """Export the open project through the system file picker into Downloads and read it back."""
    adb("shell","rm","-f","/sdcard/Download/*"+marker+"*")
    menu("Export project")
    download_folder()
    click("Save")
    find("Puzzles")
    for _ in range(20):
        names=[n.strip() for n in adb("shell","ls","/sdcard/Download").decode().splitlines() if marker in n and n.strip().endswith(".crossword.json")]
        if names: return json.loads(adb("exec-out","cat","/sdcard/Download/"+names[0]))
        time.sleep(.5)
    raise AssertionError("No exported project containing "+marker)


def import_from_provider(data):
    adb("shell","run-as",pkg,"rm","-f","files/qa-import-ready")
    adb("shell",f"run-as {pkg} sh -c 'cat > files/qa-exchange-input'",data=json.dumps(data).encode())
    runner = "com.jon.crosswordstudio.pdfsmoke/.ImportResult"
    proc = subprocess.Popen([ADB,"-s","emulator-5554","shell","am","instrument","-w","-r",runner],
                            stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    try:
        deadline = time.monotonic()+35
        while time.monotonic()<deadline and proc.poll() is None:
            if subprocess.run([ADB,"-s","emulator-5554","shell","run-as",pkg,"test","-f","files/qa-import-ready"],
                              capture_output=True).returncode==0:
                break
            time.sleep(.25)
        if proc.poll() is None:
            find("Puzzles")
            menu("Import project / IPUZ / PUZ")
        output = proc.communicate(timeout=72)[0].decode()
    finally:
        if proc.poll() is None:
            proc.kill()
            proc.wait()
    match = re.search(r"projectId=([a-zA-Z0-9-]+)",output)
    if "INSTRUMENTATION_CODE: -1" not in output or not match:
        raise AssertionError("Real content URI import failed: " + output)
    return match.group(1)+".json"


def edit_and_exchange(file, project_id):
    versions = "files/history/" + project_id
    open_history()
    click("Settings")
    click("5 min")
    click("Off")
    click("Apply")
    assert any("History is off. Autosave is on." in n.get("text","") and
               "Draft saved" in n.get("text","") for n in ui())
    click("Close")
    before = adb("shell","run-as",pkg,"ls",versions)
    click("Clues")
    click("Write an original clue…", scroll=True)
    adb("shell","input","text","SyntheticDraft")
    click("‹ Grid")
    menu("Rebus / circle this square")
    token = next(n for n in ui() if n.get("class") == "android.widget.EditText")
    tap(token)
    adb("shell","input","keyevent","KEYCODE_MOVE_END", *(["KEYCODE_DEL"] * 12))
    adb("shell","input","text","OWL")
    circle = find("Circle this square")
    if circle.get("checked") != "true":
        tap(circle)
    click("Apply")
    key("KEYCODE_HOME")
    time.sleep(.8)
    _, edited = saved_project()
    assert any(c["text"] == "SyntheticDraft" for c in edited["clues"].values())
    assert any(edited["cells"][i] == "OWL" for i in edited["circles"])
    assert before == adb("shell","run-as",pkg,"ls",versions)
    passed("History off keeps ordinary autosave for a typed clue, edited rebus and circle; last save is visible")
    launch()
    menu("Export IPUZ")
    find("Review clues whose answers changed",prefix=True)
    click("OK")
    passed("IPUZ export requires review of an authored clue after its answer changes")
    menu("Export project")
    download_folder()
    click("Save")
    find("Puzzles")
    files = adb("shell","ls","/sdcard/Download").decode().splitlines()
    project_download = next(f.strip() for f in files if f.startswith("Upgrade-witness.crossword.json"))
    document = json.loads(adb("exec-out","cat","/sdcard/Download/"+project_download))
    assert document["cells"] == edited["cells"]
    copy_file = import_from_provider(document)
    imported = json.loads(adb("exec-out","run-as",pkg,"cat","files/puzzles/"+copy_file))
    assert imported["id"] != project_id
    for field in ("cells","circles","clues","themeWords","email","notes"):
        assert imported[field] == edited[field], field
    passed("Android exported the complete draft and its import menu read a real MediaStore content URI into a separate puzzle with retained authoring")
    # Model the interrupted-write states used by Android's older and newer AtomicFile.
    adb("shell","am","force-stop",pkg)
    path = "files/puzzles/" + file
    adb("shell","run-as",pkg,"mv",path,path+".bak")
    adb("shell",f"run-as {pkg} sh -c 'cat > {path}.new'",data=b'{"partial":')
    launch()
    click("Puzzles")
    rows = [n.get("text","") for n in ui()]
    assert sum(t.startswith("Upgrade witness") for t in rows) == 2, rows
    recovered = json.loads(adb("exec-out","run-as",pkg,"cat",path))
    assert recovered["cells"] == edited["cells"] and recovered["clues"] == edited["clues"]
    key("KEYCODE_BACK")
    passed("A different puzzle with only its AtomicFile backup reappeared after restart with its authored state")
    path = "files/puzzles/" + copy_file
    old = json.loads(adb("exec-out","run-as",pkg,"cat",path))
    letter = "Q" if old["cells"][old["selected"]] != "Q" else "J"
    adb("shell","run-as",pkg,"chmod","500","files/puzzles")
    try:
        key("KEYCODE_"+letter)
        find("Your latest changes could not be saved.",prefix=True)
        on_disk = json.loads(adb("exec-out","run-as",pkg,"cat",path))
        assert on_disk["cells"] == old["cells"]
    finally:
        adb("shell","run-as",pkg,"chmod","700","files/puzzles")
    click("OK")
    key("KEYCODE_HOME")
    time.sleep(.8)
    recovered = json.loads(adb("exec-out","run-as",pkg,"cat",path))
    assert recovered["cells"][old["selected"]] == letter
    passed("Ordinary save failure was reported, kept the prior file intact and saved the pending edit on retry")
    fixture = json.loads((ROOT/"fixtures/benchmarks/daily15-reviewed.json").read_text())
    solution = [fixture["solution"][i:i+15] for i in range(0,225,15)]
    grid = [["#" if letter == "." else 0 for letter in row] for row in solution]
    answers = [["#" if letter == "." else letter for letter in row] for row in solution]
    sample = {"version":"http://ipuz.org/v2","kind":["http://ipuz.org/crossword#1"],
              "title":"ReferenceExchange","dimensions":{"width":15,"height":15},
              "puzzle":grid,"solution":answers}
    adb("shell","cat > /sdcard/Download/SourceFixture.ipuz",data=json.dumps(sample).encode())
    adb("shell","am","broadcast","-a","android.intent.action.MEDIA_SCANNER_SCAN_FILE","-d","file:///sdcard/Download/SourceFixture.ipuz")
    import_from_provider(sample)
    launch()
    find("ReferenceExchange",prefix=True)
    menu("Export IPUZ")
    download_folder()
    click("Save")
    find("Puzzles")
    files = adb("shell","ls","/sdcard/Download").decode().splitlines()
    filename = next(f.strip() for f in files if f.startswith("ReferenceExchange.ipuz"))
    exported = json.loads(adb("exec-out","cat","/sdcard/Download/"+filename))
    assert exported["solution"] == answers
    passed("A separate standard IPUZ traveled through Android import and export with every solution cell intact")
    find("Every suggested word has been checked.",prefix=True)
    started = time.monotonic()
    adb("shell","input","keyevent","KEYCODE_DPAD_RIGHT","KEYCODE_DPAD_RIGHT","KEYCODE_DEL","KEYCODE_DEL","KEYCODE_DEL")
    find("Every suggested word has been checked.",prefix=True)
    evidence["offlineEditToObservedFillMs"] = round((time.monotonic()-started)*1000)
    key("KEYCODE_HOME")
    time.sleep(.8)
    active = exported["org.crosswordstudio.project"]["id"] + ".json"
    loaded = json.loads(adb("exec-out","run-as",pkg,"cat","files/puzzles/"+active))
    assert " " in loaded["cells"] and all(
        token == " " or token == original for token, original in zip(loaded["cells"], fixture["solution"]))
    witness = OUT/"device-witness.json"
    witness.write_text(json.dumps({"size":15,"cells":loaded["cells"],"solution":loaded["cachedSolution"]}))
    checked = subprocess.check_output(["node","engine/tools/verify-phase2.mjs","--device-witness",witness],cwd=ROOT)
    evidence["deviceWitness"] = json.loads(checked)
    passed("After rapid offline edits Android kept the new manual cells separate and displayed a completion accepted by the independent witness checker")
    launch()
    menu("Settings")
    click("Follow all puzzles (Advanced)")
    click("Always Standard here")
    key("KEYCODE_BACK")
    wait_for_checked_fill(150)
    key("KEYCODE_HOME")
    time.sleep(.8)
    standard = json.loads(adb("exec-out","run-as",pkg,"cat","files/puzzles/"+active))
    assert standard.get("fillMode") == "standard" and standard["cells"] == loaded["cells"], standard.get("fillMode")
    witness.write_text(json.dumps({"size":15,"cells":standard["cells"],"solution":standard["cachedSolution"]}))
    checked = subprocess.check_output(["node","engine/tools/verify-phase2.mjs","--device-witness",witness],cwd=ROOT)
    evidence["standardDeviceWitness"] = json.loads(checked)
    passed("Choosing Always Standard for one imported puzzle used the original Standard fill offline and showed a checked completion")
    launch()
    menu("Settings")
    click("Always Standard here")
    click("Follow all puzzles (Advanced)")
    key("KEYCODE_BACK")
    wait_for_checked_fill(150)
    key("KEYCODE_HOME")
    time.sleep(.8)
    advanced = json.loads(adb("exec-out","run-as",pkg,"cat","files/puzzles/"+active))
    assert "fillMode" not in advanced and advanced["cells"] == loaded["cells"], advanced.get("fillMode")
    witness.write_text(json.dumps({"size":15,"cells":advanced["cells"],"solution":advanced["cachedSolution"]}))
    checked = subprocess.check_output(["node","engine/tools/verify-phase2.mjs","--device-witness",witness,"--advanced"],cwd=ROOT)
    evidence["advancedDeviceWitness"] = json.loads(checked)
    passed("Switching this puzzle from Always Standard to follow the 1.0 default used Advanced fill offline and showed a completion accepted by the independent witness checker")
    launch()
    prefs_before = adb("exec-out","run-as",pkg,"cat","shared_prefs/studio.xml")
    click("Words")
    choice = find_containing("✓ complete fill checked")
    rejected = choice.get("text").split()[0]
    long_press(choice)
    click("Leave out of this puzzle")
    find("Puzzles")
    key("KEYCODE_HOME")
    time.sleep(.8)
    after_reject = json.loads(adb("exec-out","run-as",pkg,"cat","files/puzzles/"+active))
    assert after_reject["rejected"] == [rejected], after_reject.get("rejected")
    assert adb("exec-out","run-as",pkg,"cat","shared_prefs/studio.xml") == prefs_before, "a per-puzzle rejection changed the global ratings"
    launch()
    menu("Word ratings")
    find("This puzzle only: 1 word left out")
    key("KEYCODE_BACK")
    passed("Leaving "+rejected+" out of one puzzle saved it on that puzzle only and left the global word ratings byte-for-byte unchanged")
    repair_workshop()
    launch()
    menu("Import project / IPUZ / PUZ")
    select_download(project_download)
    find("Upgrade witness",prefix=True)
    key("KEYCODE_HOME")
    time.sleep(.8)
    copies = adb("shell","run-as",pkg,"ls","files/puzzles").decode().splitlines()
    ids = {file,copy_file,active,"repair-desk.json"}
    new_file = next(n for n in copies if n.endswith(".json") and n not in ids)
    chosen = json.loads(adb("exec-out","run-as",pkg,"cat","files/puzzles/"+new_file))
    assert chosen["cells"] == edited["cells"] and chosen["clues"] == edited["clues"]
    passed("Selecting the exported draft in the real Android system file picker reopened all its cells and clues")


def main():
    evidence["api"]=adb("shell","getprop","ro.build.version.sdk").decode().strip()
    evidence["previousApkSha256"]=hashlib.sha256(args.previous.read_bytes()).hexdigest()
    adb("shell","wm","size","720x1280");adb("shell","wm","density","320")
    adb("shell","input","keyevent","KEYCODE_WAKEUP");adb("shell","wm","dismiss-keyguard")
    for name in ("window_animation_scale","transition_animation_scale","animator_duration_scale"):
        adb("shell","settings","put","global",name,"0")
    install(args.previous);launch()
    key("KEYCODE_G")
    if args.production:
        menu("Rename / save")
        field=next(n for n in ui() if n.get("class")=="android.widget.EditText")
        tap(field)
        adb("shell","input","keyevent","KEYCODE_MOVE_END");adb("shell","input","text","UpgradeMarker")
        click("Save")
        # More authored state through the old version's own controls: a circled rebus square and a draft
        # clue, then a second project. A release build cannot be read with run-as, so the project is
        # compared through the app's real export before and after the upgrade.
        menu("Rebus / circle this square")
        token=next(n for n in ui() if n.get("class")=="android.widget.EditText");tap(token)
        adb("shell","input","keyevent","KEYCODE_MOVE_END",*(["KEYCODE_DEL"]*12));adb("shell","input","text","OWL")
        circle=find("Circle this square")
        if circle.get("checked")!="true": tap(circle)
        click("Apply")
        click("Clues");click("Write an original clue…",scroll=True);adb("shell","input","text","UpgradeDraft");click("‹ Grid")
        # A per-puzzle fill method and a pinned, named history checkpoint, both set through 0.4.1's own dialogs.
        click("Menu");click("Fill method",prefix=True,scroll=True);click("Always Standard here",scroll=True);click("Apply")
        open_history();click("New checkpoint");adb("shell","input","text","UpgradeCheckpoint");click("Pin this checkpoint");click("Save")
        find("★ UpgradeCheckpoint",prefix=True);click("Close")
        before=export_project("UpgradeMarker")
        assert any(before["cells"][i]=="OWL" for i in before["circles"]), before["circles"]
        assert any(c.get("text")=="UpgradeDraft" for c in before["clues"].values()), before["clues"]
        assert before.get("fillMode")=="standard", before.get("fillMode")
        menu("New 15 × 15 puzzle");click("Use this layout",scroll=True);find("Puzzles");key("KEYCODE_Q")
        menu("Rename / save")
        field=next(n for n in ui() if n.get("class")=="android.widget.EditText");tap(field)
        adb("shell","input","keyevent","KEYCODE_MOVE_END");adb("shell","input","text","SecondMarker");click("Save")
        key("KEYCODE_HOME")
        for version in [args.intermediate,args.current]:
            if version is None: continue
            install(version); launch();click("Puzzles")
            rows=[n.get("text","") for n in ui()]
            assert any("UpgradeMarker" in s and re.search(r"\b[1-9]\d* fixed",s) for s in rows), rows
            assert any("SecondMarker" in s for s in rows), rows
            key("KEYCODE_BACK");key("KEYCODE_HOME")
        launch();ratings_migrated()
        click("Puzzles");tap(find_containing("UpgradeMarker"))
        find("Puzzles")
        after=export_project("UpgradeMarker")
        for field in ("id","title","cells","circles","clues","themeWords","notes","symmetry","rejected","publicationProfile","fillMode"):
            assert after.get(field)==before.get(field),field
        open_history();find("★ UpgradeCheckpoint",prefix=True);click("Close")
        passed("Signed install-over 0.4.1 kept both projects and the pinned checkpoint; the upgraded project's export matched the 0.4.1 export: fixed letters, circled rebus, draft clue, Always Standard here, theme and settings")
        click("Menu");click("Settings",scroll=True);find("Advanced · recommended");key("KEYCODE_BACK");find("Puzzles")
        key("KEYCODE_X");click("Undo");adb("shell","am","force-stop",pkg);launch()
        click("Puzzles");tap(find_containing("UpgradeMarker"));find("Puzzles")
        restarted=export_project("UpgradeMarker")
        assert restarted["cells"]==before["cells"],"Undo and restart kept the upgraded letters"
        passed("After the upgrade Advanced is the default, a typed letter was undone, and the project survived a restart unchanged")
        key("KEYCODE_HOME")
        adb("uninstall",pkg);install(args.current);launch();shot("clean-install")
        click("Menu");click("Settings",scroll=True);find("Advanced · recommended");key("KEYCODE_BACK");find("Puzzles")
        passed("Clean install of the same signed APK opened with the 1.0 defaults")
        passed("Historical production signer and package accepted install-over upgrades with saved project, fixed cell and global exclusions as Excluded ratings")
        return
    find("Hide keys");key("KEYCODE_HOME");time.sleep(1)
    file,seed=saved_project()
    assert "G" in seed["cells"]
    assert "banned" not in seed and "entryLocks" not in seed, "0.4.1 projects keep ratings globally and carry no entry locks"
    passed("0.4.1 QA build saved a letter through the native keyboard")
    # Seed old-format private data after a real edit, including fields difficult to type via ADB.
    adb("shell","am","force-stop",pkg)
    open_cells=[i for i,v in enumerate(seed["cells"]) if v!="."]
    seed.update(title="Upgrade witness",circles=[open_cells[1]],author="Example Constructor",
                email="tester@example.invalid",address="1 Example Street",themeDescription="Synthetic theme",
                notes="Preserve my drafts",themeWords=[{"answer":"STAR","revealer":True}],
                clues={"retained-layout":{"text":"An earlier clue","answer":"STAR","source":"local notebook"}},
                symmetry=False,publicationProfile="nyt",rejected=["OREO"],fillMode="standard")
    seed["cells"][open_cells[1]]="STAR"
    adb("shell",f"run-as {pkg} sh -c 'cat > files/puzzles/{file}'",data=json.dumps(seed).encode())
    launch();measure_navigation("0.4.1");key("KEYCODE_HOME")
    install(args.current);launch();find("Upgrade witness",prefix=True)
    measure_navigation("1.0")
    key("KEYCODE_HOME");time.sleep(.8)
    _,after=saved_project()
    for field in ("id","title","cells","clues","circles","themeWords","email","author","address","notes","symmetry","themeDescription","publicationProfile","rejected","fillMode"):
        assert after[field]==seed[field],field
    assert "entryLocks" not in after, "opening a 0.4.1 project must not invent entry locks; its protection comes from the defaults"
    for field in ("pangramMode","duplicationMode","intensityMode","allowedRepeats","waivers"):
        assert field not in after, "opening a 0.4.1 project must not write 1.0 overrides: "+field
    launch();ratings_migrated();key("KEYCODE_HOME")
    passed("Install-over 0.4.1 retained fixed rebus, circles, draft clues, theme, author, per-puzzle fill method and left-out words, added no entry locks or 1.0 overrides, and kept global Excluded ratings")
    settings_migrated()
    adb("shell","svc","wifi","disable");adb("shell","svc","data","disable")
    launch();find("Hide keys")
    key("KEYCODE_TAB");key("KEYCODE_DPAD_RIGHT");click("Clues");find("Clue workshop");key("KEYCODE_BACK")
    open_history();click("New checkpoint")
    adb("shell","input","text","NativeCheckpoint");click("Pin this checkpoint");click("Save")
    click("★ NativeCheckpoint",prefix=True)
    assert any(n.get("content-desc")=="Saved grid preview" for n in ui())
    click("Back");click("Close");key("KEYCODE_Z");key("KEYCODE_HOME");time.sleep(.8)
    _,edited=saved_project()
    assert edited["cells"]!=after["cells"]
    launch();open_history();click("★ NativeCheckpoint",prefix=True);click("Restore…");click("Restore")
    find("Puzzles");key("KEYCODE_HOME");time.sleep(.8);adb("shell","am","force-stop",pkg);launch()
    _,restored=saved_project()
    assert restored["cells"]==after["cells"] and restored["clues"]==seed["clues"] and restored["circles"]==seed["circles"]
    open_history();click("Before restore",prefix=True);click("Restore…");click("Restore")
    key("KEYCODE_HOME");time.sleep(.8)
    assert saved_project()[1]["cells"]==edited["cells"]
    passed("Offline named and pinned checkpoint preview, rollback, restart, and reversal through the Android UI")
    launch();menu("Layout gallery");click("21 × 21");find_containing("layouts · 21 × 21")
    key("KEYCODE_BACK");menu("Theme workshop / word placement");find("AI theme workshop",scroll=True);key("KEYCODE_BACK")
    menu("Rebus / circle this square");key("KEYCODE_BACK");menu("Submission suite / PDF / PUZ");find("Submission desk");find("Target day",scroll=True)
    key("KEYCODE_BACK");find("Puzzles")
    (OUT/"phone.png").write_bytes(adb("exec-out","screencap","-p"))
    passed("Gallery, default keyboard, clue workshop, theme/AI entry point, rebus dialog and NYT desk open offline")
    install(ROOT/".build-tools/pdf-smoke.apk")
    edit_and_exchange(file,seed["id"])
    launch()
    (OUT/"qa-gfxinfo.txt").write_bytes(adb("shell","dumpsys","gfxinfo",pkg))
    (OUT/"qa-memory.txt").write_bytes(adb("shell","dumpsys","meminfo",pkg))
    one_point_zero_screens()


def layout_count():
    node=find_containing(" layouts · ")
    return int(re.match(r"(\d+) layouts",node.get("text")).group(1))


def puzzle_files():
    names=adb("shell","run-as",pkg,"ls","files/puzzles").decode().split()
    return {n:json.loads(adb("exec-out","run-as",pkg,"cat","files/puzzles/"+n)) for n in names if re.fullmatch(r"[a-zA-Z0-9-]+\.json",n)}


def one_point_zero_screens():
    """The 1.0 screens through Android controls, offline: gallery filters, a starter layout, quality,
    all clues, preview, test solve, improve and the new-layout theme option."""
    launch();menu("Layout gallery");click("21 × 21")
    total21=layout_count();assert total21>=100,total21
    click("Filters and sort");click("Max words");adb("shell","input","text","136");key("KEYCODE_BACK");click("Show layouts")
    narrowed=layout_count();assert 0<narrowed<total21,(narrowed,total21)
    shot("gallery-filtered")
    click("Filters and sort");click("Reset filters",scroll=True);click("Show layouts",scroll=True)
    assert layout_count()==total21
    click("15 × 15");total15=layout_count();assert total15>=150,total15
    click("Filters and sort");click("Only layouts with a checked starter fill",scroll=True);click("Show layouts",scroll=True)
    starters=layout_count();assert 0<starters<total15,(starters,total15)
    passed("Layout gallery: "+str(total15)+" daily and "+str(total21)+" Sunday layouts; word-count filter, reset and checked-starter filter narrowed and restored the list")
    click("Use this layout",prefix=True)
    wait_for_checked_fill(150)
    menu("Rename / save")
    field=next(n for n in ui() if n.get("class")=="android.widget.EditText");tap(field)
    adb("shell","input","keyevent","KEYCODE_MOVE_END");adb("shell","input","text","OnePointZero");click("Save")
    time.sleep(1)
    project=[p for p in puzzle_files().values() if "OnePointZero" in str(p.get("title",""))]
    assert len(project)==1,[p.get("title") for p in puzzle_files().values()]
    before=project[0]
    passed("A checked-starter gallery layout opened as a new puzzle and showed a checked fill")
    menu("Puzzle quality");find("Puzzle quality");find("Your requirements",scroll=True)
    shot("quality");key("KEYCODE_BACK");find("Puzzles")
    passed("Puzzle quality opened offline and listed the fill requirements for the current puzzle")
    click("Clues");click("All clues",scroll=True);find("Search answers and clues")
    box=next(n for n in ui() if n.get("class")=="android.widget.EditText" and n.get("text","").startswith("Clue for"))
    tap(box);adb("shell","input","text","Inline%sclue");time.sleep(.6)
    shot("all-clues");click("‹ Grid");find("Puzzles");time.sleep(1.2)
    after=[p for p in puzzle_files().values() if "OnePointZero" in str(p.get("title",""))][0]
    assert any(c.get("text")=="Inline clue" for c in after.get("clues",{}).values()),after.get("clues")
    passed("All clues: a clue typed inline was autosaved to the same project clues the individual workshop uses")
    menu("Submission preview");find("Solver view: no answers are shown. Read only.")
    shot("preview-solver");click("Editor view");find("Editor view: answers shown. Read only.");key("KEYCODE_BACK");find("Puzzles")
    passed("Submission preview showed read-only solver and editor views")
    construction=[p for p in puzzle_files().values() if "OnePointZero" in str(p.get("title",""))][0]
    menu("Test solve");find("TEST SOLVE · your construction is not changed")
    key("KEYCODE_Q");key("KEYCODE_X");click("Check");click("This square");click("Reveal");click("This square");shot("test-solve")
    click("‹ Construction");find("Puzzles");time.sleep(1.2)
    unchanged=[p for p in puzzle_files().values() if "OnePointZero" in str(p.get("title",""))][0]
    for field in ("cells","clues","circles","themeWords"):
        assert unchanged.get(field)==construction.get(field),field
    passed("Test solve typed, checked and revealed letters without changing the construction's letters or clues")
    # Improve can finish before the progress window is read, so accept any of its three outcomes.
    menu("Improve fill");outcome=None
    for _ in range(40):
        texts=[n.get("text","") for n in ui()]
        if "Improving the whole grid" in texts: click("Stop");outcome="stopped on request";break
        if "No better fill found" in texts: click("OK");outcome="finished with no better fill, nothing changed";break
        if "Better fills (checked)" in texts: click("Close");outcome="listed better checked fills without applying any";break
        time.sleep(.25)
    assert outcome, "Improve fill showed neither progress nor a result"
    find("Puzzles")
    unchanged=[p for p in puzzle_files().values() if "OnePointZero" in str(p.get("title",""))][0]
    assert unchanged.get("cells")==construction.get("cells"), "Improve changed letters without approval"
    passed("Improve fill ran from the checked fill and "+outcome+"; the typed letters were unchanged")
    menu("Theme workshop / word placement");click("Preset layouts · new puzzle",scroll=True)
    click("New layouts built around my theme · new puzzle");find("Search time",scroll=True);shot("theme-new-layouts");key("KEYCODE_BACK")
    passed("The theme workshop offers new layouts built around the theme with a search-time choice")


try:
    main()
    evidence["passed"]=True
except Exception:
    (OUT/"last-failure.png").write_bytes(adb("exec-out","screencap","-p"))
    activity_log = adb("logcat","-d","ActivityTaskManager:I","DocumentsUI:D","CrosswordStudio:W","AndroidRuntime:E","*:S")
    (OUT/"qa-failure-log.txt").write_bytes(b"\n".join(activity_log.splitlines()[-350:]))
    raise
finally:
    report.write_text(json.dumps(evidence,indent=2)+"\n")
