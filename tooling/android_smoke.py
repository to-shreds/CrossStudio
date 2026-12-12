"""Upgrade check on a disposable test emulator: the 1.0.0 app is given real data through its own
screens, 1.1.0, 1.1.1 and 1.1.2 are installed in place, then the current update (the manifest version) is tested.

QA builds use com.jon.crosswordstudio.qa and allow saved files to be read with run-as. The production
check installs the published original-signed 1.0.0, 1.1.0 and 1.1.1 APKs followed by the signed candidate.
It compares projects through the app's own export. Every step is named in build/device-checks/qa-steps.txt and in the report; a failure
leaves last-screen.xml, last-failure.png and qa-failure-log.txt (failed step, error, logcat).
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time
import traceback
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
CURRENT_VERSION = re.search(r'android:versionName="([^"]+)"', (ROOT/"android/app/src/main/AndroidManifest.xml").read_text()).group(1)
OUT = ROOT / "build/device-checks"
OUT.mkdir(parents=True, exist_ok=True)
ADB = os.environ.get("CROSSWORD_ADB", str(ROOT / ".build-tools/platform-tools/platform-tools/adb"))
parser = argparse.ArgumentParser()
parser.add_argument("previous", type=Path, help="The 1.0.0 APK for the full chain or the signed 1.2.x with --pair-only")
parser.add_argument("current", type=Path, help="The current APK (the manifest version) to install over the existing app")
parser.add_argument("--production", action="store_true")
parser.add_argument("--phase", choices=("all", "online", "offline", "direct", "upgrades"), default="all",
                    help="Run an individual QA phase and write a separate receipt. Signed verification always runs all phases.")
parser.add_argument("--intermediate", type=Path)
parser.add_argument("--patch-base", type=Path)
parser.add_argument("--gallery-base", type=Path)
parser.add_argument("--previous-1-2-0", type=Path, help="Also check the published 1.2.0 directly")
parser.add_argument("--previous-1-2-1", type=Path, help="Also check the signed 1.2.1 (delivered privately) directly")
parser.add_argument("--pair-only", action="store_true", help="Check a single signed 1.2.x update in a separate receipt")
args = parser.parse_args()
chain = (args.intermediate, args.patch_base, args.gallery_base)
if args.previous_1_2_0:
    if not args.production or hashlib.sha256(args.previous_1_2_0.read_bytes()).hexdigest() != "68f7d1d293185113ad570f6cababeff333d98e2a44ed557036b8a3a53a2bd644":
        parser.error("Use the published signed 1.2.0 APK")
if args.previous_1_2_1:
    if not args.production or hashlib.sha256(args.previous_1_2_1.read_bytes()).hexdigest() != "08d7616392718b23470915f88886c44b77e307f1a07bbb3c45164693dab179e8":
        parser.error("Use the signed 1.2.1 APK from its candidate release")
if args.pair_only:
    if bool(args.previous_1_2_0) == bool(args.previous_1_2_1) or args.previous != (args.previous_1_2_0 or args.previous_1_2_1) or any(chain):
        parser.error("The supplemental check requires exactly one signed 1.2.x baseline and the signed update")
elif not all(chain):
    parser.error("The full upgrade chain requires --intermediate, --patch-base and --gallery-base")
if args.production and args.phase != "all":
    parser.error("Signed verification requires the full suite")
pkg = "com.jon.crosswordstudio" + ("" if args.production else ".qa")
evidence = {"package": pkg, "checks": [], "apkSha256": hashlib.sha256(args.current.read_bytes()).hexdigest()}
report = OUT / ("signed-upgrade.json" if args.production else "android-smoke.json")
STEPS = OUT / "qa-steps.txt"
if args.pair_only:
    baseline = "1.2.0" if args.previous_1_2_0 else "1.2.1"
    report = OUT / f"direct-from-{baseline}.json"
    STEPS = OUT / f"direct-from-{baseline}-steps.txt"
elif args.phase != "all":
    evidence["phase"] = args.phase
    report = OUT / f"android-qa-{args.phase}.json"
    STEPS = OUT / f"qa-{args.phase}-steps.txt"
STEPS.write_text("")
# Which app's screens are on the device: the labels differ ("1.0" before the upgrade, "1.1" after).
APP = {"version": "1.0"}


def adb(*command, timeout=45, data=None):
    return subprocess.run([ADB, "-s", "emulator-5554", *map(str,command)], input=data,
                          stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=True, timeout=timeout).stdout


def step(name):
    """Names what runs next, so a failure says where it happened."""
    evidence["step"] = name
    with STEPS.open("a") as log: log.write(time.strftime("%H:%M:%S ") + APP["version"] + " " + name + "\n")
    print("STEP", APP["version"], name, flush=True)


def passed(label):
    evidence["checks"].append(label)
    report.write_text(json.dumps(evidence, indent=2)+"\n")
    print("PASS", label, flush=True)


def ui():
    # uiautomator refuses to dump while the screen never goes idle (a progress animation during a
    # fill search, for example); keep asking for up to a minute before giving up.
    result = ""
    for attempt in range(40):
        result = adb("shell", "uiautomator", "dump", "/data/local/tmp/crossstudio-view.xml").decode(errors="replace")
        if "dumped" in result.lower():
            tree = adb("exec-out","cat","/data/local/tmp/crossstudio-view.xml")
            (OUT / "last-screen.xml").write_bytes(tree)
            return list(ET.fromstring(tree).iter("node"))
        time.sleep(1.5)
    raise RuntimeError("Could not read Android accessibility hierarchy: "+result.strip()[:300])


def visible(nodes):
    return str([n.get("text") or n.get("content-desc") for n in nodes if n.get("text") or n.get("content-desc")])[:2200]


def swipe_up(nodes):
    # Scroll inside the largest scrollable view (a menu dialog is shorter than the screen).
    boxes=[tuple(map(int,re.findall(r"\d+",n.get("bounds")))) for n in nodes if n.get("scrollable")=="true"]
    if boxes:
        l,t,r,b=max(boxes,key=lambda x:(x[2]-x[0])*(x[3]-x[1]))
        x=(l+r)//2;y1=t+(b-t)*4//5;y2=t+(b-t)//5
        adb("shell","input","swipe",str(x),str(y1),str(x),str(y2),"400")
    else:
        adb("shell","input","swipe","355","1060","355","390","400")


def same(value, text):
    """Labels compare without case: Android may draw a button's text in capitals (KEEP FILL)."""
    return (value or "").casefold() == (text or "").casefold()


def matches(node, text, prefix, desc):
    value = node.get("content-desc" if desc else "text", "")
    return value.casefold().startswith(text.casefold()) if prefix else value.casefold()==text.casefold()


def find(text, *, prefix=False, scroll=False, desc=False):
    """A control by its text (or its content description with desc=True)."""
    for attempt in range(9):
        nodes = ui()
        for node in nodes:
            if matches(node, text, prefix, desc): return node
        if scroll and attempt>=1:
            swipe_up(nodes)
        else:
            time.sleep(.35)
    raise AssertionError("Missing Android control: "+text+("" if not desc else " (description)")+"; visible: "+visible(nodes))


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
            if fragment.casefold() in node.get("text","").casefold():
                return node
        time.sleep(.5)
    raise AssertionError("Missing text containing "+fragment+"; visible: "+visible(nodes))


def click_any(*texts, tries=12):
    """Taps whichever of these labels is on screen (a dialog whose button depends on the data)."""
    for _ in range(tries):
        nodes = ui()
        for node in nodes:
            if any(same(node.get("text",""), t) for t in texts): tap(node); return node.get("text")
        time.sleep(.5)
    raise AssertionError("None of "+str(texts)+"; visible: "+visible(nodes))


def edit_field(index=0):
    for _ in range(8):
        nodes = ui()
        fields = [n for n in nodes if n.get("class") == "android.widget.EditText"]
        if len(fields) > index: return fields[index]
        time.sleep(.5)
    raise AssertionError("no text field "+str(index)+"; visible: "+visible(nodes))


def replace_text(field, text):
    tap(field)
    adb("shell","input","keyevent","KEYCODE_MOVE_END",*(["KEYCODE_DEL"]*40))
    adb("shell","input","text",text)


def key(code): adb("shell","input","keyevent",code)


def type_letters(word):
    adb("shell"," ; ".join("input keyevent KEYCODE_"+c for c in word))


def shot(name):
    """Keep a screenshot of a new screen for visual review (also printed to the CI log)."""
    (OUT/("screen-"+name+".png")).write_bytes(adb("exec-out","screencap","-p"))


def anchor():
    # 1.0 has a Puzzles button on the grid screen; 1.1 has none (Puzzles is a menu heading) and its Menu button is always on the grid screen.
    return "Puzzles" if APP["version"] == "1.0" else "Menu"


def launch():
    adb("shell","am","start","-n",pkg+"/com.jon.crosswordstudio.MainActivity")
    find(anchor())


def menu_model():
    """The 1.1 menu as the app builds it: heading of every action, read from MenuModel.java."""
    source = (ROOT/"android/app/src/main/java/com/jon/crosswordstudio/MenuModel.java").read_text(encoding="utf-8")
    groups = re.findall(r'"([^"]*)"', re.search(r'GROUPS\s*=\s*\{(.*?)\};', source, re.S).group(1))
    rows = [re.findall(r'"([^"]*)"', row) for row in re.findall(r'\{([^{}]*)\}', re.search(r'ITEMS\s*=\s*\{(.*?)\n\s*\};', source, re.S).group(1))]
    assert len(groups) == 6 and len(rows) == 6 and "Required words" in rows[1] and "Saved puzzles" in rows[0], (groups, rows)
    return {item: groups[i] for i, row in enumerate(rows) for item in row}


HEADING = menu_model()


def default_profile():
    """The word list a fresh install starts on (Puzzle.DEFAULT_PROFILE), as Settings names it."""
    source = (ROOT/"android/app/src/main/java/com/jon/crosswordstudio/Puzzle.java").read_text(encoding="utf-8")
    constant = re.search(r"DEFAULT_PROFILE\s*=\s*(\w+);", source).group(1)
    return {"CURATED": "Curated", "FAMILIAR": "Familiar", "CLEAN": "Clean", "BROADER": "Broader"}[constant]


def menu(item):
    click("Menu")
    if APP["version"] == "1.1":
        # The accordion opens with every heading closed: open the action's heading first.
        click(HEADING[item])
    click(item, scroll=True)


def install(path):
    output=adb("install","-r","--no-streaming",path,timeout=180)
    if b"Success" not in output: raise AssertionError(output)


def wait_fill(seconds, after=None):
    """Wait for a checked fill on the grid screen; an error state fails at once. after(nodes) adds a condition."""
    deadline = time.monotonic()+seconds
    while time.monotonic() < deadline:
        nodes = ui(); texts = [n.get("text","") for n in nodes]
        if APP["version"] == "1.0":
            if any(t.startswith(("Fill search unavailable","Fill could not be verified")) for t in texts):
                raise AssertionError("Fill failed: "+str(texts)[:1500])
            # A checked fill that misses a personal requirement (pangram, repeats) is still a checked fill.
            if any(t.startswith(("Complete fill","Checked fill")) for t in texts) and any(t.startswith("Every suggested word has been checked.") for t in texts):
                return
        else:
            # The state indicator: its text shortens on a narrow screen, its description does not.
            states = [n.get("content-desc","") for n in nodes if n.get("content-desc","").startswith((
                "Checked fill on screen.","The fill search is unavailable.","Searching for a fill.","No fill","The grid needs adjusting."))]
            if any(s.startswith("The fill search is unavailable.") for s in states):
                raise AssertionError("Fill failed: "+str(states))
            if any(s.startswith("Checked fill on screen.") for s in states) and (after is None or after(nodes)):
                return
        time.sleep(1)
    raise TimeoutError("No checked fill within "+str(seconds)+" s; visible: "+visible(ui()))


def wait_for(text, seconds, fail=()):
    """Wait for an exact title; a listed failure title fails at once with what the screen says."""
    deadline = time.monotonic()+seconds
    while time.monotonic() < deadline:
        texts = [n.get("text","") for n in ui()]
        if any(same(t, text) for t in texts): return
        if any(same(t, f) for t in texts for f in fail): raise AssertionError("Unexpected result: "+str(texts)[:1500])
        time.sleep(1)
    raise TimeoutError("No "+text+" within "+str(seconds)+" s")


def compact_setting_values(groups):
    values = {}
    for group, labels in groups:
        click(group + ", collapsed", desc=True, scroll=True)
        for label in labels:
            values[label] = spinner_value(label)
    return values


def spinner_value(description):
    """The value a drop-down shows, found by its content description (scrolling to it)."""
    # A row found at the very edge of the screen is in the hierarchy without its value; scroll it in.
    for attempt in range(4):
        node = find(description, desc=True, scroll=True)
        values = [d.get("text","") for d in node.iter("node") if d is not node and d.get("text")]
        if values: return values[0]
        swipe_up(ui()); time.sleep(.6)
    raise AssertionError("drop-down "+description+" shows no value")


def choose(description, option):
    """Opens a drop-down by its content description and picks an option."""
    tap(find(description, desc=True, scroll=True))
    click(option)


def first_default_exclusion():
    words = []
    for line in (ROOT/"data/default-exclusions.txt").read_text().splitlines():
        line = line.strip()
        if line and not line.startswith("#"):
            word = re.sub(r"[^A-Z]","",line.upper())
            if 3 <= len(word) <= 21: words.append(word)
    return sorted(words)[0]


def download_folder():
    nodes = ui()
    drawer = next((n for n in nodes if n.get("content-desc","").casefold()
                   in ("show roots","open navigation drawer","show navigation drawer")), None)
    if drawer is not None:
        tap(drawer)
        click("Downloads")


def export_project(marker, *, restart_in_picker=False):
    """Export the open project through the system file picker into Downloads and read it back."""
    adb("shell","rm","-f","/sdcard/Download/*"+marker+"*")
    menu("Export project")
    if restart_in_picker:
        assert wait_picker(), "The system file picker did not open for the restart check"
        for _ in range(24):
            records = re.split(r"(?m)^\s*\* Hist #\d+: ", adb("shell", "dumpsys", "activity", "-a", "activities").decode())
            if any(pkg + "/" in record.splitlines()[0] and "havestate=true" in record.lower()
                   and "state=stopped" in record.lower() for record in records[1:]):
                break
            time.sleep(.5)
        else:
            raise AssertionError("Android did not save the exporting activity before process reclamation")
        original_pid = adb("shell", "pidof", pkg).decode().strip()
        assert original_pid.isdigit(), original_pid
        adb("shell", "am", "kill", pkg)
        for _ in range(20):
            probe = subprocess.run([ADB, "-s", "emulator-5554", "shell", "pidof", pkg], capture_output=True, timeout=10)
            if original_pid not in probe.stdout.decode().split():
                break
            time.sleep(.5)
        else:
            raise AssertionError("Android kept the exporting process alive during the restart check")
    download_folder()
    click("Save")
    find(anchor())
    last_error = "The document did not appear"
    for _ in range(20):
        names=[n.strip() for n in adb("shell","ls","/sdcard/Download").decode().splitlines() if marker in n and n.strip().endswith(".crossword.json")]
        if names:
            try:
                return json.loads(adb("exec-out","cat","/sdcard/Download/"+names[0]))
            except (json.JSONDecodeError, UnicodeDecodeError) as error:
                last_error = str(error)
        time.sleep(.5)
    raise AssertionError(f"No complete exported project containing {marker}. {last_error}")


def saved_row(marker):
    """The Saved puzzles row of a project ("TITLE · 15 × 15\nN entered letters · date"), not the title strip."""
    for _ in range(16):
        nodes = ui()
        for node in nodes:
            text = node.get("text","")
            if marker in text and re.search(r"\d+ (?:entered|fixed) letters", text): return node
        swipe_up(nodes)
        time.sleep(.3)
    raise AssertionError("No saved puzzle row for "+marker+"; visible: "+visible(nodes))


def open_saved(marker):
    menu("Saved puzzles")
    tap(saved_row(marker))
    find(anchor())


def open_history():
    if APP["version"] == "1.0": click("Puzzles"); click("History of this puzzle")
    else: menu("Puzzle history / checkpoints")
    find("Puzzle history")


def move_to_unlocked(doc):
    """Typing into a square of a locked answer first asks to unlock it (MainActivity.enterLetter). Press
    Entry ›, which selects the first square of the next answer in the current direction (Puzzle.nextEntry),
    until the selected square of this saved or exported project is in no locked answer. Returns it."""
    found = entries(doc)
    held = {i for k, run in found.items() if k in doc.get("lockTokens", {}) for i in run}
    order = [run for k, run in found.items() if k.startswith("A:" if doc.get("across", True) else "D:")]
    cell = doc.get("selected", 0)
    position = next((i for i, run in enumerate(order) if cell in run), -1)
    for _ in range(len(order) + 1):
        if cell not in held and doc["cells"][cell] != ".": return cell
        click("Entry ›")
        position = (position + 1) % len(order); cell = order[position][0]
    raise AssertionError("every answer is locked")


def protect_rows():
    """The rows of the 1.0 Protected answers dialog ("Protect these answers"), in grid order."""
    find("Protect these answers")
    rows = [n for n in ui() if n.get("class") == "android.widget.CheckedTextView"]
    assert rows, "no answers listed: "+visible(ui())
    return rows


# ---------------------------------------------------------------------------------------------
# The lock migration of 1.1 (Puzzle.migrateLocks; decision D7 of wip-1.1/README.md in commit b9591ea), restated from the saved data
# so the device result can be compared with what the documented rule says.

def entries(doc):
    size, cells = doc["size"], doc["cells"]
    out = {}
    for i, token in enumerate(cells):
        if token == ".": continue
        x, y = i % size, i // size
        if x == 0 or cells[i-1] == ".":
            run = []; j = i
            while j < size*size and j // size == y and cells[j] != ".": run.append(j); j += 1
            out["A:"+"".join(str(c)+"," for c in run)] = run
        if y == 0 or cells[i-size] == ".":
            run = []; j = i
            while j < size*size and cells[j] != ".": run.append(j); j += size
            out["D:"+"".join(str(c)+"," for c in run)] = run
    return out


def migrated(doc):
    """entryLocks, lockTokens and themePlacements a 1.0 project has once 1.1 has read it."""
    cells, found = doc["cells"], entries(doc)
    locks = dict(doc.get("entryLocks", {})); tokens = {}; placed = {}
    for key, value in list(locks.items()):
        if not value: continue
        run = found.get(key)
        held = [cells[i] if cells[i] != " " else None for i in run] if run else []
        # A lock on an answer that no longer exists, or that has no letters, protected nothing in 1.0.
        if not any(t is not None for t in held): del locks[key]
        else: tokens[key] = held
    seen = set()
    for theme in doc.get("themeWords", []):
        word = re.sub(r"[^A-Z]", "", str(theme.get("answer", "")).upper())
        if not word or word in seen: continue
        seen.add(word)
        hits = [k for k, run in found.items() if all(cells[i] != " " for i in run) and "".join(cells[i] for i in run) == word]
        if len(hits) != 1: continue
        placed[hits[0]] = word
        if hits[0] not in locks: tokens[hits[0]] = [cells[i] for i in found[hits[0]]]
    return locks, tokens, placed


def same_project(before, after, what):
    """No letter, clue, setting or authoring field of a 1.0 project may change on the upgrade."""
    for field in ("id","title","size","cells","circles","themeWords","notes","symmetry","rejected","fillMode",
                  "minScore","familiarOnly","waivers","acceptedWords","pangramMode","duplicationMode","intensityMode",
                  "allowedRepeats","publicationProfile","author","email","themeDescription"):
        assert after.get(field) == before.get(field), (what, field, before.get(field), after.get(field))
    assert set(after.get("clues", {})) == set(before.get("clues", {})), (what, "clue keys")
    for k, clue in before.get("clues", {}).items():
        for part in ("text", "answer"):
            assert after["clues"][k].get(part) == clue.get(part), (what, "clue", k, part)
    assert "profile" not in after, (what, "a 1.0 project must keep its own vocabulary, not become Curated")
    locks, tokens, placed = migrated(before)
    assert after.get("lockModel") == 1, (what, "lockModel", after.get("lockModel"))
    assert after.get("entryLocks", {}) == locks, (what, "entryLocks", locks, after.get("entryLocks"))
    assert after.get("lockTokens", {}) == tokens, (what, "lockTokens", tokens, after.get("lockTokens"))
    assert after.get("themePlacements", {}) == placed, (what, "themePlacements", placed, after.get("themePlacements"))
    return {"entryLocks": locks, "lockTokens": tokens, "themePlacements": placed}


# ---------------------------------------------------------------------------------------------
# 1.0.0: real data through its own screens. Labels from v1.0.0 sources (MainActivity, SettingsScreen,
# ThemePlannerView, HistoryDialog); those also used after the 0.4.1 upgrade were proven on a device
# by the 1.0.0 release run.

def seed_one_point_zero():
    seeded = {}
    step("1.0: first fill of the default puzzle")
    wait_fill(150)
    step("1.0: rename the puzzle UpgradeMarker")
    menu("Rename / save")
    replace_text(edit_field(), "UpgradeMarker"); click("Save")
    find("Puzzles")
    step("1.0: keep the entire suggested fill")
    menu("Keep entire suggested fill")
    # "Keep fill", or "Keep anyway" when the fill misses a requirement (that also records a waiver).
    seeded["keepButton"] = click_any("Keep fill", "Keep anyway")
    find("Puzzles")
    step("1.0: explicit unlocks (1 Across, 1 Down) and the word of 2 Down")
    menu("Protected answers")
    rows = protect_rows()
    assert rows[0].get("text","").startswith("1 Across") and rows[1].get("text","").startswith("1 Down") and rows[2].get("text","").startswith("2 Down"), [r.get("text") for r in rows[:4]]
    assert rows[0].get("checked") == "true" and rows[1].get("checked") == "true", "kept answers are protected by default in 1.0"
    theme = re.sub(r"[^A-Z]", "", rows[2].get("text","").split("  ")[1].upper())
    assert 3 <= len(theme) <= 21, rows[2].get("text")
    seeded["theme"] = theme
    tap(rows[0]); tap(rows[1]); click("Save")
    find("Puzzles")
    step("1.0: explicit lock on 1 Across")
    menu("Protected answers")
    rows = protect_rows()
    assert rows[0].get("checked") == "false" and rows[1].get("checked") == "false", [(r.get("text"), r.get("checked")) for r in rows[:3]]
    tap(rows[0]); click("Save")
    find("Puzzles")
    passed("1.0.0: kept the whole fill (" + seeded["keepButton"] + "), unprotected 1 Across and 1 Down, then protected 1 Across again, through its Protected answers dialog")
    step("1.0: a clue for 1 Across")
    click("Clues"); click("Write an original clue…", scroll=True)
    adb("shell","input","text","UpgradeDraft"); click("‹ Grid")
    find("Puzzles")
    step("1.0: rebus OWL and a circle in the first square (makes the clue a stale draft)")
    menu("Rebus / circle this square")
    replace_text(edit_field(), "OWL")
    circle = find("Circle this square")
    if circle.get("checked") != "true": tap(circle)
    click("Apply")
    find("Puzzles")
    step("1.0: theme answer " + theme)
    menu("Theme workshop / word placement")
    tap(edit_field(0)); adb("shell","input","text",theme)
    time.sleep(.6); click("‹ Grid")
    find("Puzzles")
    step("1.0: this puzzle Always Standard and Clean, all puzzles Pangram Prefer")
    menu("Settings")
    click("Follow all puzzles (Advanced)"); click("Always Standard here")
    click("Wordlist for this puzzle:", prefix=True, scroll=True); click("Clean source list · more unusual entries")
    click("Require · keep searching until all 26 letters appear", scroll=True); click("Prefer · favor fills with all 26 letters")
    key("KEYCODE_BACK"); find("Puzzles")
    step("1.0: a pinned named checkpoint")
    open_history(); click("New checkpoint")
    adb("shell","input","text","UpgradeCheckpoint"); click("Pin this checkpoint"); click("Save")
    find("★ UpgradeCheckpoint",prefix=True); click("Close")
    step("1.0: global rating ZEBRA Preferred")
    menu("Word ratings"); click("＋ Rate a word or phrase")
    tap(edit_field()); adb("shell","input","text","ZEBRA"); click("Next")
    click("Preferred · try first")
    find("Puzzles")
    step("1.0: export the first project")
    first = export_project("UpgradeMarker")
    assert first.get("fillMode") == "standard" and first.get("minScore") == 50 and first.get("familiarOnly") is False, (first.get("fillMode"), first.get("minScore"), first.get("familiarOnly"))
    assert any(first["cells"][i] == "OWL" for i in first.get("circles", [])), first.get("circles")
    assert any(c.get("text") == "UpgradeDraft" for c in first.get("clues", {}).values()), first.get("clues")
    assert any(w.get("answer","").upper() == theme for w in first.get("themeWords", [])), first.get("themeWords")
    assert list(first.get("entryLocks", {}).values()).count(True) == 1 and list(first.get("entryLocks", {}).values()).count(False) == 1, first.get("entryLocks")
    assert " " not in first["cells"], "Keep entire fill left an open square"
    passed("1.0.0 project 1 through its own screens: kept fill, explicit lock and unlock, theme answer, rebus and circle, a clue made stale by the rebus, Always Standard and Clean here, Pangram Prefer for all puzzles, a pinned checkpoint, ZEBRA Preferred")

    step("1.0: second project from the layout gallery")
    menu("New 15 × 15 puzzle"); click("Use this layout",scroll=True); find("Puzzles")
    wait_fill(150)
    menu("Rename / save")
    replace_text(edit_field(), "SecondMarker"); click("Save"); find("Puzzles")
    step("1.0: leave the checked answer out of this puzzle (Words list)")
    click("Words")
    choice = find_containing("✓ complete fill checked")
    left_out = choice.get("text").split()[0]
    long_press(choice); click("Leave out of this puzzle")
    find("Puzzles")
    step("1.0: a typed letter and an explicit lock on a partly typed answer")
    key("KEYCODE_Q"); time.sleep(.8)
    menu("Protected answers")
    rows = protect_rows()
    assert rows[0].get("checked") == "false", "a partly typed answer is not protected by default in 1.0"
    tap(rows[0]); click("Save")
    find("Puzzles")
    second = export_project("SecondMarker")
    assert second.get("rejected") == [left_out], (second.get("rejected"), left_out)
    assert list(second.get("entryLocks", {}).values()) == [True], second.get("entryLocks")
    assert "Q" in second["cells"], "the typed Q was not saved"
    passed("1.0.0 project 2: a gallery layout, " + left_out + " left out of this puzzle only, a typed Q and an explicit lock on its partly typed answer")
    key("KEYCODE_HOME"); time.sleep(.8)
    seeded.update(first=first, second=second, leftOut=left_out)
    evidence["seeded"] = {"theme": theme, "leftOut": left_out, "keepButton": seeded["keepButton"],
                          "firstEntryLocks": first.get("entryLocks"), "secondEntryLocks": second.get("entryLocks")}
    return seeded


# ---------------------------------------------------------------------------------------------
# 1.1.0 over it. Labels from the 1.1 sources and the host renders (see NOTES-android.md).

def check_upgrade(seeded):
    step("1.1: both projects are listed")
    menu("Saved puzzles")
    marker=saved_row("UpgradeMarker").get("text","")
    assert re.search(r"\b[1-9]\d* entered letters", marker), marker
    key("KEYCODE_BACK"); find("Menu")
    menu("Saved puzzles"); saved_row("SecondMarker")
    key("KEYCODE_BACK"); find("Menu")
    step("1.1: the second project after the upgrade")
    open_saved("SecondMarker")
    second = export_project("SecondMarker")
    locks2 = same_project(seeded["second"], second, "second project")
    assert list(locks2["lockTokens"].values())[0].count(None) >= 1, "the partly typed lock covers only its typed square"
    menu("Word ratings")
    find("This puzzle only: 1 left out")
    find("ZEBRA · Preferred", scroll=True)
    find(first_default_exclusion()+" · Excluded", scroll=True)
    key("KEYCODE_BACK"); find("Menu")
    passed("Second project after install-over: letters, clues, left-out word and settings unchanged; the explicit lock on a partly typed answer holds only its typed square; ZEBRA Preferred and the default exclusions are still global ratings")
    step("1.1: the first project after the upgrade")
    open_saved("UpgradeMarker")
    first = export_project("UpgradeMarker")
    locks1 = same_project(seeded["first"], first, "first project")
    explicit = [k for k, v in seeded["first"]["entryLocks"].items() if v]
    assert set(locks1["lockTokens"]) == set(explicit) | set(locks1["themePlacements"]), locks1
    assert len(locks1["lockTokens"]) < len(entries(first)) // 4, "ordinary kept fill must not become locked"
    evidence["lockMigration"] = {"first": locks1, "second": locks2}
    passed("First project after install-over: every letter, the rebus, circle, clue and stale draft unchanged; 1 Across stays locked with its rebus token, the explicit unlock of 1 Down stays, the theme answer " + seeded["theme"] + " became a locked placement, and the rest of the kept fill is unlocked")
    step("1.1: settings kept")
    menu("Settings")
    values = compact_setting_values([("Fill & search", ["Word scoring, this puzzle"]), ("Word lists & ratings", ["Word list, this puzzle"]), ("Pangram & repeats", ["Pangram"])])
    assert values == {"Word scoring, this puzzle": "Standard", "Word list, this puzzle": "Clean", "Pangram": "Prefer"}, values
    click("‹ Grid"); find("Menu")
    evidence["settingsAfterUpgrade"] = values
    step("1.1: the pinned checkpoint")
    open_history(); find("★ UpgradeCheckpoint", prefix=True); click("Close")
    passed("Settings after install-over: this puzzle Standard and Clean, Pangram Prefer for all puzzles; the pinned checkpoint is listed")
    step("1.1: a typed letter undone, then a restart")
    cell = move_to_unlocked(first)
    letter = "X" if first["cells"][cell] != "X" else "J"
    key("KEYCODE_" + letter)
    # Opening a saved puzzle clears Undo, so an enabled Undo shows the letter was taken.
    for _ in range(12):
        undo = next((n for n in ui() if same(n.get("text"), "Undo")), None)
        if undo is not None and undo.get("enabled") == "true": break
        time.sleep(.5)
    else: raise AssertionError("typing " + letter + " in square " + str(cell) + " made no Undo step")
    tap(undo); time.sleep(1.5)
    adb("shell","am","force-stop",pkg); launch()
    restarted = export_project("UpgradeMarker")
    assert restarted["cells"] == seeded["first"]["cells"], "Undo and restart kept the upgraded letters"
    assert restarted.get("lockTokens") == first.get("lockTokens"), "a restart kept the locks"
    passed("After the upgrade a typed letter was undone and the project survived a restart with the same letters and locks")
    return first


def clean_install():
    step("1.1: clean install defaults")
    key("KEYCODE_HOME")
    adb("uninstall",pkg); install(args.current); launch(); shot("clean-install")
    wait_fill(150)
    menu("Settings")
    values = compact_setting_values([("Fill & search", ["Word scoring"]), ("Word lists & ratings", ["Word list, this puzzle"]), ("Pangram & repeats", ["Pangram", "Repeated words"])])
    expected = {"Word list, this puzzle": default_profile(), "Word scoring": "Advanced", "Pangram": "Require", "Repeated words": "Require"}
    assert values == expected, (values, expected)
    click("‹ Grid"); find("Menu")
    evidence["cleanInstallSettings"] = values
    passed("Clean install of the same APK: " + values["Word list, this puzzle"] + " word list, Advanced scoring, Pangram and Repeated words Require, and a checked fill")


def tour():
    """The new 1.1 screens on the device, on the clean install's default puzzle."""
    step("1.1 tour: the accordion menu opens and closes a heading")
    click("Menu"); click("Construction"); find("Rebus / circle this square"); shot("menu-open")
    click("Construction")
    for _ in range(6):
        nodes = ui()
        if not any(same(n.get("text"), "Rebus / circle this square") for n in nodes) and any(n.get("content-desc") == "Construction, collapsed" for n in nodes): break
        time.sleep(.5)
    else: raise AssertionError("Construction did not close: "+visible(nodes))
    click("Close"); find("Menu")
    passed("Accordion menu: Construction opened with its actions and closed again")
    step("1.1 tour: New fill from the toolbar")
    undo = find("Undo"); assert undo.get("enabled") == "false", "Undo before New fill"
    click("New fill")
    wait_fill(180, after=lambda nodes: any(same(n.get("text"), "Undo") and n.get("enabled") == "true" for n in nodes)
              and not any("New fill search running" in n.get("content-desc","") for n in nodes))
    shot("new-fill")
    passed("New fill from the toolbar ended in a checked fill applied as one Undo step")
    step("1.1 tour: Puzzle quality")
    menu("Puzzle quality"); find("Puzzle quality"); find_containing("Theme and Required Words"); shot("quality")
    click("‹ Grid"); find("Menu")
    passed("Puzzle quality opened with the Theme and Required Words row")
    step("1.1 tour: All clues")
    click("Clues")
    if not any(n.get("content-desc","") == "Search answers and clues" for n in ui()): click("All clues")
    find("Search answers and clues", desc=True)
    box = find("Clue for 1 Across", desc=True); tap(box)
    adb("shell","input","text","Inline%sclue"); time.sleep(.8); shot("all-clues")
    click("‹ Grid"); find("Menu")
    passed("All clues opened and took a clue typed inline")
    step("1.1 tour: Test solve")
    wait_fill(150)
    menu("Test solve"); find("TEST SOLVE")
    key("KEYCODE_Q"); click("Check"); click("This square"); click("Reveal"); click("This square"); shot("test-solve")
    click("‹ Construction"); find("Menu")
    passed("Test solve: typed, checked and revealed a square and returned to the construction")
    step("1.1 tour: gallery, theme workshop, submission desk")
    menu("Layout gallery"); click("21 × 21")
    catalog = json.loads((ROOT / "fixtures/layout-catalog.json").read_text())["templates"]
    audit = json.loads((ROOT / "fixtures/layout-audit.json").read_text())
    sundays = [item for item in catalog if item["size"] == 21]
    profile = audit["profiles"].index(default_profile().lower())
    verified = sum(audit["layouts"][item["id"]]["s"][profile] in ("q", "f") for item in sundays)
    find_containing(f"{len(sundays)} layouts · 21 × 21 · 0 hidden")
    click("Verified only")
    filtered = find_containing("· 21 × 21").get("text", "")
    count = re.match(r"^(\d+) layouts? · 21 × 21", filtered)
    assert count and int(count.group(1)) == verified, (filtered, verified)
    assert str(len(sundays) - verified) + " hidden" in filtered, filtered
    click("Show all")
    find_containing(f"{len(sundays)} layouts · 21 × 21")
    click("Verified only"); find_containing(filtered)
    click("Show all"); click("15 × 15"); click("Filters and sort")
    choose("Target publication", "New York Times"); choose("Puzzle type", "Themeless")
    click("Hide filters"); find_containing("36 layouts · 15 × 15 · 0 hidden · Curated list · New York Times · themeless")
    click("Verified only"); find_containing("23 layouts · 15 × 15 · 13 hidden")
    click("Show all"); find_containing("36 layouts · 15 × 15 · 0 hidden")
    shot("recovered-nyt-gallery")
    click("‹ Grid"); find("Menu")
    passed("Curated NYT themeless shows all 36 structural matches, 23 with checked starters, with the same 72-entry limit")
    menu("Theme workshop / word placement"); find("AI theme workshop", scroll=True); key("KEYCODE_BACK"); find("Menu")
    menu("Submission suite / PDF / PUZ"); find("Submission desk"); find("Target day", scroll=True); key("KEYCODE_BACK"); find("Menu")
    passed("Layout gallery, theme workshop and submission desk open offline")
    step("1.1 tour: Keep word, then Delete word")
    # Keep word needs a shown fill and an answer with letters not yet entered (MainActivity.refreshSelection).
    wait_fill(150, after=lambda nodes: any(same(n.get("text"), "Keep word") and n.get("enabled") == "true" for n in nodes))
    def selected_entry():
        nodes = ui()
        for node in nodes:
            match = re.fullmatch(r"(\d+ (?:Across|Down)) · \d+ squares", node.get("text", ""))
            if match:
                return match.group(1)
        raise AssertionError("The grid did not expose its selected entry: " + visible(nodes))
    selected_before = selected_entry()
    click("Keep word"); time.sleep(.8)
    assert selected_entry() != selected_before, "Keep word did not advance"
    key("KEYCODE_DEL"); time.sleep(.8)
    find("Partial draft.", prefix=True, desc=True)
    click("Fill missing"); wait_fill(150)
    click("Undo"); find("Partial draft.", prefix=True, desc=True)
    click("Redo"); wait_fill(150)
    passed("The toolbar accepted and advanced, erased one suggested square, filled the hole, and restored the partial and complete states via Undo and Redo")
    if any(same(n.get("text"),"Show keys") for n in ui()): click("Show keys")
    click("‹ Entry"); assert selected_entry() == selected_before
    click("Delete word"); time.sleep(.8)
    menu("Word ratings"); find_containing("1 deleted this session"); key("KEYCODE_BACK"); find("Menu")
    passed("Delete word cleared the kept answer and declined it for this session only")
    step("1.1 tour: Required words accepts a word")
    menu("Required words"); find("Required words")
    tap(edit_field()); adb("shell","input","text","JUKEBOX")
    # The count line (RequiredWords.countLine): "1 of 40", plus " · 1 custom" when the word is outside
    # the puzzle's word list; " · 1 to fix" would mean it was not accepted.
    deadline = time.monotonic() + 40
    while True:
        counts = [n.get("text","") for n in ui() if re.fullmatch(r"1 of \d+(?: · 1 custom)?", n.get("text",""))]
        if counts: break
        if time.monotonic() > deadline: raise AssertionError("JUKEBOX was not counted as a ready required word: " + visible(ui()))
        time.sleep(1)
    evidence["requiredWordsCount"] = counts[0]; shot("required-words")
    # Clear the list again: every later search would have to place the word.
    tap(edit_field()); adb("shell","input","keyevent","KEYCODE_MOVE_END",*(["KEYCODE_DEL"]*12)); time.sleep(1)
    click("‹ Grid"); find("Menu")
    passed("Required words opened and counted JUKEBOX as a ready word: " + counts[0])
    menu("Button layout"); click("Customize")
    tap(edit_field()); adb("shell", "input", "text", "PatchRows"); click("Save")
    find("PatchRows", prefix=True); click("Apply"); find("Menu")
    key("KEYCODE_HOME"); adb("shell", "am", "force-stop", pkg); launch()
    menu("Button layout"); find("PatchRows", prefix=True); click("Reset"); click("Apply")
    menu("Autoclue"); find("Clues to fill"); find("Fill empty clues only"); find("Allow nearest difficulty", scroll=True); click("Cancel")
    passed("The native activity saved a named layout, reopened it after restart, reset it, and opened the offline Autoclue controls")



# ---------------------------------------------------------------------------------------------
# QA build only: what 1.0's device check proved and 1.1 still has, with run-as file reads.

def saved_files():
    names=adb("shell","run-as",pkg,"ls","files/puzzles").decode().split()
    return {n:json.loads(adb("exec-out","run-as",pkg,"cat","files/puzzles/"+n)) for n in names if re.fullmatch(r"[a-zA-Z0-9-]+\.json",n)}


def file_of(marker):
    found = [(n, p) for n, p in saved_files().items() if marker in str(p.get("title",""))]
    assert len(found) == 1, (marker, [p.get("title") for p in saved_files().values()])
    return found[0]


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


def wait_picker(seconds=20):
    """True once the system document picker (DocumentsUI) is in front."""
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if any("documentsui" in n.get("package","") for n in ui()): return True
        time.sleep(1)
    return False


def focus_picker_row(name):
    find(name, scroll=True)
    driver = "com.jon.crosswordstudio.pdfsmoke/.DocumentPicker"
    result = adb("shell", "am", "instrument", "-w", "-r", "-e", "filename", name, driver).decode()
    if "INSTRUMENTATION_CODE: -1" not in result or "focused=" + name not in result:
        raise AssertionError("Native document focus failed: " + result)


def select_download(filename, open_picker=None, ready=None):
    # The picker can take a moment to come up; reading the screen before it does found the app and
    # no Downloads root (fourth device run). Wait for it, and ask once more if it never appeared.
    if open_picker is not None and not wait_picker():
        shot("picker-missing"); evidence["pickerRetried"] = True
        find(anchor()); open_picker()
        if not wait_picker(): raise AssertionError("The system file picker did not open; visible: " + visible(ui()))
    # Every document staged or exported by this check is in the physical Download directory.
    # Recent may contain many similarly named exports or omit a newly pushed document.
    nodes = ui()
    if any(same(n.get("text"), "Recent") for n in nodes) or not any(same(n.get("text"), filename) for n in nodes):
        tap(find("Show roots", desc=True))
        model = adb("shell", "getprop", "ro.product.model").decode().strip().casefold()
        for attempt in range(12):
            nodes = ui()
            volumes = [n for n in nodes if n.get("text", "").casefold() in (model, "internal storage", "internal shared storage")
                       or n.get("text", "").lower().startswith("sdk_")]
            if volumes:
                tap(volumes[0]); break
            time.sleep(.25)
        else:
            raise AssertionError("No local storage root in DocumentsUI: " + visible(nodes))
        # A coordinate tap can select a directory while leaving the volume root on screen.
        # Activate the folder's actual DocumentsUI row, as we do for individual documents.
        for activation in ("KEYCODE_ENTER", "KEYCODE_DPAD_CENTER"):
            focus_picker_row("Download")
            key(activation)
            nodes = ui()
            # The volume root still has a folder row named Download. Inside, that name is a heading.
            if not any(n.get("resource-id", "").endswith(":id/item_root") and
                       any(same(child.get("text"), "Download") for child in n.iter("node")) for n in nodes):
                break
    shot("picker")
    focus_picker_row(filename)
    for enter in ("KEYCODE_ENTER","KEYCODE_DPAD_CENTER"):
        key(enter)
        time.sleep(1)
        if any(n.get("package") == pkg and same(n.get("text"), ready or anchor()) for n in ui()):
            return
    raise AssertionError("The system did not open its focused document: " + filename)


def allow_nearest():
    check = find("Allow nearest difficulty", scroll=True)
    if check.get("checked") != "true":
        tap(check)


def online_autoclue_fixture(fixtures):
    step("No-file Autoclue on a cold 70-entry native project")
    source = json.loads((fixtures/"AutoclueCheck.crossword.json").read_text())
    source.update(id="online-reference-test", title="OnlineAutoclueCheck")
    staged = fixtures/"OnlineAutoclueCheck.crossword.json"
    staged.write_text(json.dumps(source))
    adb("push",str(staged),"/sdcard/Download/"+staged.name)
    adb("shell","am","broadcast","-a","android.intent.action.MEDIA_SCANNER_SCAN_FILE","-d","file:///sdcard/Download/"+staged.name)
    menu("Import project / IPUZ / PUZ"); assert wait_picker(); select_download(staged.name)
    adb("shell","run-as",pkg,"rm","-f","files/qa-online-ready","files/qa-online-done","files/qa-online-continue")
    driver = "com.jon.crosswordstudio.pdfsmoke/.CluePreview"
    process = subprocess.Popen([ADB,"-s","emulator-5554","shell","am","instrument","-w","-r",driver],stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    try:
        for attempt in range(120):
            if process.poll() is not None:
                raise AssertionError("Controlled clue transport ended before startup: "+process.stdout.read().decode()[-600:])
            ready = subprocess.run([ADB,"-s","emulator-5554","shell","run-as",pkg,"test","-f","files/qa-online-ready"],capture_output=True)
            if ready.returncode == 0:
                break
            time.sleep(.25)
        else:
            raise AssertionError("Controlled native clue transport did not start")
        menu("Autoclue"); find_containing("Autoclue sends eligible answers"); allow_nearest(); click("Find clues")
        find_containing("Checking clue history · 0 / 70")
        adb("shell","run-as",pkg,"touch","files/qa-online-continue")
        find_containing("35 exact · 35 nearest",tries=180)
        shot("autoclue-cold-online"); click("Done")
        result = export_project("OnlineAutoclueCheck")
        assert len(result["clues"]) == 70 and all(c.get("historyText") and c.get("historyYear")==2020 for c in result["clues"].values())
        # Selecting the active puzzle must leave the single batch undo available.
        open_saved("OnlineAutoclueCheck")
        click("Undo"); assert not export_project("OnlineAutoclueCheck")["clues"]
        click("Redo"); assert export_project("OnlineAutoclueCheck")["clues"] == result["clues"]
    finally:
        adb("shell","run-as",pkg,"touch","files/qa-online-done")
        output = process.communicate(timeout=30)[0].decode()
        (OUT/"qa-controlled-transport.txt").write_text(output)
    assert "INSTRUMENTATION_CODE: -1" in output and "requests=70" in output, output[-1500:]
    peak = int(re.search(r"maxConcurrent=(\d+)",output).group(1))
    elapsed = int(re.search(r"elapsedMs=(\d+)",output).group(1))
    assert peak == 10 and 0 <= elapsed < 60000, (peak, elapsed)
    launch(); assert export_project("OnlineAutoclueCheck")["clues"] == result["clues"]
    evidence["autoclueEmptyCacheOnline"] = {"source":"controlled single-answer transport","entries":70,"requests":70,"maxConcurrent":peak,"elapsedMs":elapsed,"exact":35,"nearest":35,"undoRedoRestart":True}
    passed("File-free native Autoclue fetched 70 distinct answers from an empty cache with ten concurrent requests. All clues survived Apply, Undo, Redo and restart.")


def direct_update(baseline, version, receipt):
    """Install the update over a published baseline without removing its saved project."""
    step(f"Direct install of {CURRENT_VERSION} over {version}")
    install(baseline); install(ROOT/".build-tools/pdf-smoke.apk"); launch()
    assert installed_version()==version
    subprocess.run([sys.executable, str(ROOT/"tests/fixtures/autoclue-1.1.2/generate.py")], check=True)
    fixtures=ROOT/"build/autoclue-fixtures"
    source=json.loads((fixtures/"AutoclueCheck.crossword.json").read_text())
    marker={"1.2.0":"HopFrom120","1.2.1":"HopFrom121"}.get(version,"DirectHop")
    source.update(id="direct-hop-test",title=marker)
    first_block = next(i for i, token in enumerate(source["cells"][:source["size"]]) if token in ("#", "."))
    first_across = "A:" + "".join(f"{i}," for i in range(first_block))
    authored = {
        "text": "Child in a blended family",
        "answer": "".join(source["cells"][:first_block]),
        "source": "Constructor notebook",
    }
    source["clues"] = {first_across: authored}
    document=fixtures/(marker+".crossword.json")
    document.write_text(json.dumps(source))
    adb("push",str(document),"/sdcard/Download/"+document.name)
    adb("shell","am","broadcast","-a","android.intent.action.MEDIA_SCANNER_SCAN_FILE","-d","file:///sdcard/Download/"+document.name)
    menu("Import project / IPUZ / PUZ"); assert wait_picker(); select_download(document.name)
    click("Clues")
    if not any(n.get("content-desc","") == "Search answers and clues" for n in ui()): click("All clues")
    assert find("Clue for 1 Across",desc=True).get("text") == authored["text"]
    click("‹ Grid"); find("Menu")
    before=export_project(marker)
    baseline_clue = before["clues"][first_across]
    assert {field: baseline_clue.get(field) for field in authored} == authored, f"{version} lost the authored clue or its source"
    key("KEYCODE_HOME")
    install(args.current); launch()
    assert installed_version()==CURRENT_VERSION
    open_saved(marker); after=export_project(marker); compare_authored(marker,before,after)
    assert after["clues"][first_across]==baseline_clue
    menu("Autoclue"); find_containing("Autoclue sends eligible answers"); click("Cancel")
    evidence[receipt]={"previousApkSha256":hashlib.sha256(baseline.read_bytes()).hexdigest(),
        "previousVersion":version,"currentVersion":installed_version(),
        "currentApkSha256":evidence["apkSha256"],"publishedBaseline":args.production,"authoredFieldsCompared":True,"savedClue":True}
    passed(f"Direct {version} to {CURRENT_VERSION} update preserved the completed puzzle and its authored clue")
    # Only this independent test project exists. Release this disposable installation before the 1.0 history fixture is seeded.
    key("KEYCODE_HOME"); adb("uninstall",pkg)


def cold_clue_file():
    step("Autoclue from an empty cache using a local reference file")
    subprocess.run([sys.executable, str(ROOT/"tests/fixtures/autoclue-1.1.2/generate.py")], check=True)
    fixtures = ROOT / "build/autoclue-fixtures"
    if not args.production and args.phase != "offline":
        online_autoclue_fixture(fixtures)
        if args.phase == "online":
            return
    step("Offline Autoclue with a selected historical clue file")
    for name in ("AutoclueCheck.crossword.json", "AutoclueCheck.cluedata"):
        name_on_device = "ReferenceSample.cluedata" if name.endswith(".cluedata") else name
        adb("push", str(fixtures/name), "/sdcard/Download/"+name_on_device)
        adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", "file:///sdcard/Download/"+name_on_device)
    menu("Import project / IPUZ / PUZ"); assert wait_picker(); select_download("AutoclueCheck.crossword.json")
    key("KEYCODE_HOME"); adb("shell", "am", "force-stop", pkg); launch()
    prior_wifi = adb("shell","settings","get","global","wifi_on").decode().strip()
    prior_data = adb("shell","settings","get","global","mobile_data").decode().strip()
    adb("shell","svc","wifi","disable"); adb("shell","svc","data","disable")
    try:
        menu("Autoclue"); find_containing("Autoclue sends eligible answers"); click("Find clues")
        # The first wave attempts ten distinct answers. The five- and two-wide
        # retries revisit those same answers. The other sixty were never sent.
        find_containing("Autoclue finished", tries=90)
        summary = find_containing("unavailable").get("text","")
        assert summary == "0 exact · 0 nearest · 0 preserved · 60 unavailable · 10 failed", summary
        click("Done")
        offline = export_project("AutoclueCheck")
        original = json.loads((fixtures/"AutoclueCheck.crossword.json").read_text())
        assert offline["cells"] == ["." if c=="#" else c for c in original["cells"]] and not offline["clues"]
        evidence["offlineAutoclue"] = {"summary":summary, "puzzleUnchanged":True}
        passed("Offline Autoclue left all 70 entries unchanged after ten distinct failures")
    finally:
        if prior_wifi != "0": adb("shell","svc","wifi","enable")
        if prior_data != "0": adb("shell","svc","data","enable")
    menu("Autoclue"); click("Clue file…"); assert wait_picker(); select_download("ReferenceSample.cluedata", ready="Review clues before applying")
    find_containing("Uses your Ginsberg clue file"); allow_nearest(); click("Review clues before applying"); click("Preview")
    find_containing("30 exact · 40 nearest"); shot("autoclue-cold-file"); click("Apply"); click("Done")
    # Export a different filename marker so that the input clue file is never removed.
    result = export_project("AutoclueCheck")
    assert len(result["clues"]) == 70 and all(v.get("historyText") and v.get("historyDay") in (2,3) for v in result["clues"].values())
    click("Undo"); assert not export_project("AutoclueCheck")["clues"]
    click("Redo"); key("KEYCODE_HOME"); adb("shell", "am", "force-stop", pkg); launch()
    reopened = export_project("AutoclueCheck", restart_in_picker=True); assert reopened["clues"] == result["clues"]
    menu("Autoclue"); find_containing("Uses your Ginsberg clue file"); click("Cancel")
    evidence["autoclueEmptyCache"] = {"entries":70,"exact":30,"nearest":40,"source":"controlled local Ginsberg file", "undoRedoRestart":True,"exportAfterProcessRestart":True}
    passed("Autoclue on an empty cache read one local reference file for 70 entries, preserved provenance, and passed native Undo, Redo and restart")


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
            find(anchor())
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


def qa_checks(seeded):
    """History off, export and real content-URI import, interrupted-write recovery, save failure,
    a standard IPUZ through import and export, offline edits checked by the independent witness checker,
    and the system file picker. Runs offline on the upgraded data."""
    adb("shell","svc","wifi","disable");adb("shell","svc","data","disable")
    step("1.1 QA: history off keeps autosave")
    launch(); open_saved("UpgradeMarker")
    file, edited0 = file_of("UpgradeMarker")
    versions = "files/history/" + edited0["id"]
    open_history(); click("Settings"); click("5 min"); click("Off"); click("Apply")
    find_containing("· history off"); click("Close")
    before = adb("shell","run-as",pkg,"ls",versions)
    # The next Across answer has no clue yet; write one in the clue workshop.
    click("Entry ›"); click("Clues")
    if not any(same(n.get("text",""), "Clue workshop") for n in ui()): click("One clue")
    click("Write an original clue…", scroll=True)
    adb("shell","input","text","SyntheticDraft"); click("‹ Grid"); find("Menu")
    key("KEYCODE_HOME"); time.sleep(.8)
    _, saved = file_of("UpgradeMarker")
    assert any(c.get("text") == "SyntheticDraft" for c in saved["clues"].values()), "the typed clue was not autosaved"
    assert before == adb("shell","run-as",pkg,"ls",versions), "history off wrote a checkpoint"
    launch()
    passed("History off: a typed clue was autosaved and no checkpoint was written")
    step("1.1 QA: IPUZ export needs the stale clue reviewed")
    menu("Export IPUZ")
    find("Review clues whose answers changed",prefix=True); click("OK")
    passed("IPUZ export requires review of the clue whose answer the 1.0 rebus changed")
    step("1.1 QA: project export and real content-URI import")
    _, edited = file_of("UpgradeMarker")
    document = export_project("UpgradeMarker")
    assert document["cells"] == edited["cells"]
    project_download = next(f.strip() for f in adb("shell","ls","/sdcard/Download").decode().splitlines() if "UpgradeMarker" in f and f.strip().endswith(".crossword.json"))
    copy_file = import_from_provider(document)
    imported = json.loads(adb("exec-out","run-as",pkg,"cat","files/puzzles/"+copy_file))
    assert imported["id"] != edited["id"]
    for field in ("cells","circles","clues","themeWords","lockTokens","themePlacements"):
        assert imported.get(field) == edited.get(field), field
    passed("Android exported the upgraded project and its import menu read a real MediaStore content URI into a separate puzzle with its locks, theme placement and clues")
    step("1.1 QA: interrupted write recovery")
    adb("shell","am","force-stop",pkg)
    path = "files/puzzles/" + file
    adb("shell","run-as",pkg,"mv",path,path+".bak")
    adb("shell",f"run-as {pkg} sh -c 'cat > {path}.new'",data=b'{"partial":')
    launch()
    menu("Saved puzzles")
    # Find both copies together, including on compact screens below the new controls.
    for _ in range(6):
        nodes = ui()
        rows = [n.get("text","") for n in nodes]
        if sum(t.startswith("UpgradeMarker") for t in rows) >= 2: break
        swipe_up(nodes)
    assert sum(t.startswith("UpgradeMarker") for t in rows) == 2, rows
    assert sum(p["title"].startswith("UpgradeMarker") for p in saved_files().values()) == 2
    recovered = json.loads(adb("exec-out","run-as",pkg,"cat",path))
    assert recovered["cells"] == edited["cells"] and recovered["clues"] == edited["clues"]
    key("KEYCODE_BACK"); find("Menu")
    passed("A puzzle with only its AtomicFile backup reappeared after restart with its letters, clues and locks")
    step("1.1 QA: an ordinary save failure")
    path = "files/puzzles/" + copy_file
    old = json.loads(adb("exec-out","run-as",pkg,"cat",path))
    cell = move_to_unlocked(old); time.sleep(.8)
    letter = "Q" if old["cells"][cell] != "Q" else "J"
    adb("shell","run-as",pkg,"chmod","500","files/puzzles")
    try:
        key("KEYCODE_"+letter)
        find("Your latest changes could not be saved.",prefix=True)
        on_disk = json.loads(adb("exec-out","run-as",pkg,"cat",path))
        assert on_disk["cells"] == old["cells"]
    finally:
        adb("shell","run-as",pkg,"chmod","700","files/puzzles")
    click("OK")
    key("KEYCODE_HOME"); time.sleep(.8)
    retried = json.loads(adb("exec-out","run-as",pkg,"cat",path))
    assert retried["cells"][cell] == letter, "the pending edit was saved on retry"
    passed("An ordinary save failure was reported, kept the prior file intact and saved the pending edit on retry")
    step("1.1 QA: a standard IPUZ through import and export")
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
    find("Menu")
    files = adb("shell","ls","/sdcard/Download").decode().splitlines()
    filename = next(f.strip() for f in files if f.startswith("ReferenceExchange.ipuz"))
    exported = json.loads(adb("exec-out","cat","/sdcard/Download/"+filename))
    assert exported["solution"] == answers
    passed("A separate standard IPUZ traveled through Android import and export with every solution cell intact")
    step("1.1.1 QA: rapid offline edits on a currently verified Familiar starter")
    audit = json.loads((ROOT/"fixtures/layout-audit.json").read_text())
    starter = next(f for f in audit["layouts"]["open-15-2"]["fills"] if "familiar" in f["valid"])
    template = next(t for t in json.loads((ROOT/"fixtures/layout-catalog.json").read_text())["templates"] if t["id"] == "open-15-2")
    rows = template["referenceSolutionRows"] if starter.get("catalog") else starter["rows"]
    assert [[c == "#" for c in row] for row in rows] == [[c == "#" for c in row] for row in grid]
    expected_solution = ["." if c == "#" else c for row in rows for c in row]
    editable = dict(sample, title="CheckedEditingExample", solution=[list(row) for row in rows])
    active = import_from_provider(editable)
    launch(); wait_fill(150)
    started = time.monotonic()
    adb("shell","input","keyevent","KEYCODE_DPAD_RIGHT","KEYCODE_DPAD_RIGHT","KEYCODE_DEL","KEYCODE_DEL","KEYCODE_DEL")
    find("Partial draft.", prefix=True, desc=True)
    click("Fill missing"); wait_fill(150)
    evidence["offlineEditToObservedFillMs"] = round((time.monotonic()-started)*1000)
    key("KEYCODE_HOME")
    time.sleep(.8)
    loaded = json.loads(adb("exec-out","run-as",pkg,"cat","files/puzzles/"+active))
    assert " " in loaded["cells"] and all(
        token == " " or token == original for token, original in zip(loaded["cells"], expected_solution))
    witness = OUT/"device-witness.json"
    witness.write_text(json.dumps({"size":15,"cells":loaded["cells"],"solution":loaded["cachedSolution"]}))
    checked = subprocess.check_output(["node","engine/tools/verify-phase2.mjs","--device-witness",witness],cwd=ROOT)
    evidence["deviceWitness"] = json.loads(checked)
    passed("After rapid offline edits Android kept the remaining entered cells and displayed a completion accepted by the independent witness checker")
    step("1.1 QA: the system file picker opens the exported project")
    known = set(saved_files())
    launch()
    menu("Import project / IPUZ / PUZ")
    select_download(project_download, open_picker=lambda: menu("Import project / IPUZ / PUZ"))
    key("KEYCODE_HOME")
    time.sleep(.8)
    new_files = [n for n in saved_files() if n not in known]
    assert len(new_files) == 1, new_files
    chosen = json.loads(adb("exec-out","run-as",pkg,"cat","files/puzzles/"+new_files[0]))
    assert chosen["cells"] == edited["cells"] and chosen["clues"] == edited["clues"]
    passed("Selecting the exported project in the real Android system file picker reopened all its cells and clues")
    adb("shell","svc","wifi","enable");adb("shell","svc","data","enable")


def installed_version():
    return adb("shell", "dumpsys", "package", pkg).decode().split("versionName=")[1].splitlines()[0].strip()


def compare_authored(marker, before, after):
    keys = (set(before) | set(after)) - {"modified", "cachedSolution"}
    changed = [key for key in keys if before.get(key) != after.get(key)]
    assert not changed, (marker, "authored fields changed on upgrade", changed)


def main():
    evidence["api"]=adb("shell","getprop","ro.build.version.sdk").decode().strip()
    evidence["previousApkSha256"]=hashlib.sha256(args.previous.read_bytes()).hexdigest()
    if args.phase != "all" and "package:" + pkg in adb("shell", "pm", "list", "packages", pkg).decode().splitlines():
        adb("uninstall", pkg)
    adb("shell","wm","size","720x1280");adb("shell","wm","density","320")
    adb("shell","input","keyevent","KEYCODE_WAKEUP");adb("shell","wm","dismiss-keyguard")
    for name in ("window_animation_scale","transition_animation_scale","animator_duration_scale"):
        adb("shell","settings","put","global",name,"0")
    if args.previous_1_2_0 or args.pair_only:
        if "package:" + pkg in adb("shell", "pm", "list", "packages", pkg).decode().splitlines():
            raise RuntimeError("Use a clean disposable emulator for the signed upgrade check")
    if args.previous_1_2_0:
        APP["version"]="1.1"
        direct_update(args.previous_1_2_0, "1.2.0", "directFromOneTwoZero")
        APP["version"]="1.0"
        if args.pair_only:
            return
    if args.previous_1_2_1:
        APP["version"]="1.1"
        direct_update(args.previous_1_2_1, "1.2.1", "directFromOneTwoOne")
        APP["version"]="1.0"
        if args.pair_only:
            return
    if args.production or args.phase == "direct":
        APP["version"]="1.1"; direct_update(args.patch_base, "1.1.1", "directFromOneOneOne"); APP["version"]="1.0"
        if args.phase == "direct":
            return
    if not args.production and args.phase != "upgrades":
        # Fail fast on the real picker before seeding the disposable QA upgrade chain.
        # The signed gate runs the same test after verifying the actual published install-over.
        APP["version"] = "1.1"; install(args.current); install(ROOT/".build-tools/pdf-smoke.apk"); launch()
        cold_clue_file(); key("KEYCODE_HOME"); adb("uninstall",pkg)
        if args.phase != "all":
            return
        APP["version"] = "1.0"
    step("install 1.0.0")
    install(args.previous); launch()
    seeded = seed_one_point_zero()
    if not args.production:
        step("1.0: navigation timing")
        launch(); measure_navigation("1.0.0"); key("KEYCODE_HOME")
    if args.intermediate:
        step("Install 1.1.0 over the seeded projects and create 1.1-specific data")
        evidence["intermediateApkSha256"] = hashlib.sha256(args.intermediate.read_bytes()).hexdigest()
        if args.production and args.intermediate.name == "Crossword-Studio-1.1.0.apk":
            assert evidence["intermediateApkSha256"] == "c75a4a8316a9f2721941b995fde48186d369070b66014aee7cbab218bdd544ee"
        install(args.intermediate)
        APP["version"] = "1.1"
        launch()
        assert installed_version() == "1.1.0"
        open_saved("SecondMarker")
        menu("Required words")
        tap(edit_field()); adb("shell","input","text","ZEBRA")
        find_containing("1 of 40"); click("‹ Grid"); find("Menu")
        open_history(); click("New checkpoint"); adb("shell","input","text","PatchCheckpoint")
        click("Pin this checkpoint"); click("Save"); find("★ PatchCheckpoint",prefix=True); click("Close")
        prior = {}
        for marker in ("UpgradeMarker","SecondMarker"):
            open_saved(marker); prior[marker] = export_project(marker)
        assert prior["SecondMarker"].get("requiredText","").strip() == "ZEBRA"
        key("KEYCODE_HOME")
    step("Install the 1.1.1 patch over the two saved projects")
    evidence["onePointOneOneApkSha256"] = hashlib.sha256(args.patch_base.read_bytes()).hexdigest()
    if args.production and args.patch_base.name == "Crossword-Studio-1.1.1.apk":
        assert evidence["onePointOneOneApkSha256"] == "451475b838efbc380c6be8e5a45b0918f8516c1f2c8e5cc7cf4230c11a5911d9"
    install(args.patch_base); launch()
    assert installed_version() == "1.1.1"
    # Compare the same full and partial records on both migration hops. Take the immediate
    # baseline from 1.1.1 itself, including settings and clue provenance.
    for marker, previous in list(prior.items()):
        open_saved(marker); now = export_project(marker)
        compare_authored(marker, previous, now)
        prior[marker] = now
    open_history(); find("★ PatchCheckpoint",prefix=True); click("Close")
    open_saved("UpgradeMarker")
    menu("Layout gallery"); click("Use this layout",scroll=True); find("Menu"); wait_fill(150)
    menu("Rename / save"); replace_text(edit_field(),"HotfixDraft"); click("Save"); find("Menu")
    click("Clues")
    if not any(n.get("content-desc","") == "Search answers and clues" for n in ui()): click("All clues")
    tap(find("Clue for 1 Across",desc=True)); adb("shell","input","text","Saved%sclue"); time.sleep(.8)
    click("‹ Grid"); find("Menu"); wait_fill(150); click("Keep word"); time.sleep(.8)
    key("KEYCODE_DEL"); find("Partial draft.",prefix=True,desc=True)
    prior["HotfixDraft"] = export_project("HotfixDraft")
    draft = prior["HotfixDraft"]; gray = draft["draftSuggestions"]
    retained = [cell if cell != " " else letter for cell, letter in zip(draft["cells"],gray)]
    assert retained.count(" ") == 1 and any(letter.isalpha() for letter in gray), "expected one hole in a retained gray draft"
    assert any("Saved clue" in str(clue) for clue in draft["clues"].values())
    key("KEYCODE_HOME")
    step("Install the 1.1.2 gallery hotfix over three saved projects")
    evidence["installOverApkSha256"] = hashlib.sha256(args.gallery_base.read_bytes()).hexdigest()
    install(args.gallery_base); launch()
    evidence["beforeUpgradeVersion"] = installed_version()
    assert evidence["beforeUpgradeVersion"] == "1.1.2"
    for marker, previous in prior.items():
        open_saved(marker); current_record=export_project(marker)
        compare_authored(marker, previous, current_record)
        prior[marker]=current_record
    open_saved("SecondMarker"); open_history(); find("★ PatchCheckpoint",prefix=True); click("Close")
    key("KEYCODE_HOME")
    step(f"Install the {CURRENT_VERSION} update over the existing app: " + args.current.name)
    install(args.current)
    APP["version"] = "1.1"
    launch()
    if args.intermediate:
        assert installed_version() == CURRENT_VERSION
        for marker, previous in prior.items():
            open_saved(marker); now = export_project(marker)
            compare_authored(marker, previous, now)
        open_saved("HotfixDraft"); find("Partial draft.",prefix=True,desc=True)
        click("Fill missing"); wait_fill(150); completed = export_project("HotfixDraft")
        assert all(cell==" " or cell==after for cell,after in zip(retained,completed["cachedSolution"]))
        assert completed["clues"] == draft["clues"] and completed["cells"] == draft["cells"]
        click("Undo"); find("Partial draft.",prefix=True,desc=True)
        assert export_project("HotfixDraft")["draftSuggestions"] == gray
        passed("The third project kept its 1.1.1 gray partial draft and authored clue; Fill missing restored its only hole and Undo returned the draft")
        open_saved("SecondMarker"); open_history(); find("★ PatchCheckpoint",prefix=True); click("Close")
        passed("Both exported projects kept every authoring field over 1.1.0, 1.1.1 and 1.1.2, including entered cells, draft clues with signatures and source notes, locks, circles, rebus and the 1.1 required list. The pinned 1.1 checkpoint reopened.")
    check_upgrade(seeded)
    if not args.production:
        step("1.1: navigation timing")
        launch(); measure_navigation(CURRENT_VERSION); key("KEYCODE_HOME")
        install(ROOT/".build-tools/pdf-smoke.apk")
        step("Open published puzzles through the Android solving library")
        adb("shell","svc","wifi","enable"); adb("shell","svc","data","enable")
        launch(); menu("Solve puzzles")
        subprocess.run(["node",ROOT/"tooling/verify_solving_android.mjs"],cwd=ROOT,check=True)
        key("KEYCODE_BACK"); find(anchor())
        passed("All enabled solving archives returned a puzzle in the native solving screen")
        qa_checks(seeded)
        launch()
        (OUT/"qa-gfxinfo.txt").write_bytes(adb("shell","dumpsys","gfxinfo",pkg))
        (OUT/"qa-memory.txt").write_bytes(adb("shell","dumpsys","meminfo",pkg))
    clean_install()
    tour()
    if args.production:
        install(ROOT/".build-tools/pdf-smoke.apk"); cold_clue_file()
        passed("Historical production signer and package accepted the install-over upgrade from the installed 1.1.2 with both projects, their locks, settings and ratings")

def small_puzzle_smoke():
    step(f"{CURRENT_VERSION}: small construction sizes and personal print entry point")
    for size in (5,9,11):
        menu("New small puzzle"); click(f"{size} × {size}"); find("Menu")
        marker=f"MiniParity{size}"
        menu("Rename / save"); replace_text(edit_field(),marker); click("Save"); find("Menu")
        record=export_project(marker)
        assert record["size"]==size and len(record["cells"])==size*size
        assert record["publicationProfile"]=="general"
        if size==5: assert record["pangramMode"]=="prefer"
        key("KEYCODE_HOME"); adb("shell","am","force-stop",pkg); launch()
        open_saved(marker)
        restored=export_project(marker)
        for field in ("id","size","cells","publicationProfile","pangramMode"):
            assert restored.get(field)==record.get(field), (marker,field)
        menu("Print puzzle / PDF"); find("Puzzle and clues"); find("Solution"); click("Cancel")
        evidence.setdefault("smallConstruction",[]).append(size)
    passed("All three small construction sizes opened, exported and survived restart with their print settings")

try:
    main()
    if args.phase=="all" and not args.pair_only: small_puzzle_smoke()
    evidence["passed"]=True
except BaseException as failure:
    evidence["passed"]=False
    evidence["failedStep"]=evidence.get("step")
    evidence["error"]="".join(traceback.format_exception_only(type(failure), failure)).strip()[:4000]
    lines = ["Failed step: " + str(evidence.get("step")), "App screens: " + APP["version"], "", traceback.format_exc(), ""]
    for name, action in (("screen", lambda: ui()), ("screenshot", lambda: (OUT/"last-failure.png").write_bytes(adb("exec-out","screencap","-p")))):
        try: action()
        except Exception as error: lines.append("Could not save the " + name + ": " + repr(error))
    try:
        log = adb("logcat","-d","ActivityTaskManager:I","DocumentsUI:D","CrosswordStudio:W","AndroidRuntime:E","*:S").decode(errors="replace")
        lines.append("logcat (last 350 lines):"); lines.extend(log.splitlines()[-350:])
    except Exception as error:
        lines.append("Could not read logcat: " + repr(error))
    (OUT/"qa-failure-log.txt").write_text("\n".join(str(line) for line in lines))
    print("FAILED STEP:", evidence.get("step"), flush=True)
    raise
finally:
    report.write_text(json.dumps(evidence,indent=2)+"\n")
