"""The 2.0 shell on a disposable emulator, after tooling/android_smoke.py has driven the 1.x screens.

legacy: on the Android 11 emulator that ran the 1.x upgrade chain. Saves the 1.x data those screens
        wrote (build/device-checks/legacy-1x.tar), and checks that the 2.0 launcher, whose built-in
        WebView is too old for the interface, offers Classic instead of a blank page.
shell:  on a current emulator. Installs the QA APK, restores that 1.x data exactly, runs
        tooling/verify_shell_android.mjs on the real interface, then checks that no 1.x file
        changed, that the migration was noted only in the 2.0 preferences, and that Classic still opens.
upgrade: on a current emulator, with no file access, so it runs the same for the signed release. Installs
        the previous APK (the real signed 1.2.1 in the release gate), makes a puzzle on its own screens,
        installs the 2.0 APK over it and checks that the 2.0 interface brings that puzzle in and that
        Classic still opens.
"""
import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import re
import subprocess
import tarfile
import time
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "build/device-checks"
ADB = os.environ.get("CROSSWORD_ADB", str(ROOT / ".build-tools/platform-tools/platform-tools/adb"))
SERIAL = os.environ.get("SHELL_SERIAL", "emulator-5554")
RELEASE = "com.jon.crosswordstudio"
PKG = RELEASE + ".qa"


def activity(name):
    return PKG + "/com.jon.crosswordstudio." + name
LEGACY_PATHS = ("files/puzzles", "files/history", "shared_prefs/studio.xml")
PROJECT = re.compile(r"files/puzzles/([A-Za-z0-9-]{1,80})\.json(\.bak)?$")
CHECKPOINT = re.compile(r"files/history/([A-Za-z0-9-]{1,80})/[0-9]{19}-[0-9a-f-]{36}\.(snap|pin)$")


def adb(*args, data=None, binary=False, timeout=120):
    result = subprocess.run([ADB, "-s", SERIAL, *map(str, args)], input=data, capture_output=True, timeout=timeout)
    if result.returncode:
        raise RuntimeError("adb " + " ".join(map(str, args)) + " failed: " + result.stderr.decode(errors="replace"))
    return result.stdout if binary else result.stdout.decode(errors="replace").strip()


def install(*args):
    """
    adb install, tried again once Android's package manager answers when it was not running: an emulator
    can report sys.boot_completed and then restart its system server (QA run 48910712210 met
    "cmd: Can't find service: package" at the first install after boot). An install either completes or
    leaves nothing, so a retry is safe.
    """
    for attempt in range(1, 4):
        try:
            return adb("install", *args, timeout=300)
        except RuntimeError as failed:
            if attempt == 3 or not re.search(r"Can't find service|Failure calling service|device offline|closed", str(failed)):
                raise
            print("INSTALL_RETRY " + str(attempt) + " " + str(failed).splitlines()[-1][:300], flush=True)
            package_manager()


def package_manager(seconds=180):
    """Waits until the package manager has answered three times in a row."""
    answered, deadline = 0, time.monotonic() + seconds
    while time.monotonic() < deadline:
        try:
            answered = answered + 1 if "package:" in adb("shell", "pm", "path", "android", timeout=30) else 0
        except (RuntimeError, subprocess.TimeoutExpired):
            answered = 0
        if answered >= 3:
            return
        time.sleep(3)
    raise TimeoutError("Android's package manager did not answer within " + str(seconds) + " seconds")


def run_as(script, **kw):
    return adb("shell", "run-as", PKG, "sh", "-c", "'" + script + "'", **kw)


def legacy_listing():
    """Every 1.x file with its size, modification time and SHA-256."""
    script = ("for p in " + " ".join(LEGACY_PATHS) + "; do [ -e $p ] && find $p -type f; done | sort | "
              "while read f; do echo \"$(stat -c %s:%Y \"$f\") $(sha256sum \"$f\")\"; done")
    return run_as(script)


def by_path(listing):
    """A legacy_listing() line for each file path ("size:mtime sha256  path")."""
    return {line.split()[-1]: line for line in listing.splitlines() if line.strip()}


def resumed():
    return " ".join(line for line in adb("shell", "dumpsys", "activity", "activities").splitlines() if "ResumedActivity" in line)


def focused():
    """The window that has input focus, as the window manager reports it."""
    return " ".join(line.strip() for line in adb("shell", "dumpsys", "window").splitlines() if "mCurrentFocus" in line)


def calm(seconds=300):
    """
    Waits out the busy period after boot and answers a system "isn't responding" dialog. A freshly booted
    Android 15 emulator with software rendering showed "System UI isn't responding" over the app under
    test (QA run 48917730505, 03:10), and the page under test never answered. Wait keeps System UI
    running. A dialog that names this app is a real fault, so the check stops there instead. The load
    average must first fall below the core count (at most four minutes, then the check goes on), and
    the focus must then stay clear of such dialogs for 15 seconds.
    """
    cores, deadline = max(1, int(adb("shell", "nproc") or "1")), time.monotonic() + 240
    while time.monotonic() < deadline:
        load = float(adb("shell", "cat", "/proc/loadavg").split()[0])
        if load < cores:
            break
        time.sleep(10)
    print("DEVICE_LOAD " + adb("shell", "cat", "/proc/loadavg") + " cores " + str(cores), flush=True)
    clear, deadline = 0, time.monotonic() + seconds
    while time.monotonic() < deadline:
        focus = focused()
        if "Not Responding" in focus:
            if PKG in focus:
                raise RuntimeError("The app stopped responding: " + focus)
            clear = 0
            print("SYSTEM_DIALOG " + focus[:300], flush=True)
            try:
                tap("Wait")
            except (RuntimeError, ET.ParseError, subprocess.TimeoutExpired) as failed:
                print("SYSTEM_DIALOG_NOT_ANSWERED " + str(failed).splitlines()[0][:200], flush=True)
        else:
            clear += 1
            if clear >= 5:
                return
        time.sleep(3)
    raise TimeoutError("A system dialog kept returning: " + focused())


def until(check, what, seconds=60):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        value = check()
        if value:
            return value
        time.sleep(1)
    raise TimeoutError("Timed out waiting for " + what)


def screen(name):
    (OUT / ("screen-shell-" + name + ".png")).write_bytes(adb("exec-out", "screencap", "-p", binary=True))


def ui_nodes():
    # After a density change, Android can return no root while the WebView
    # is attaching. Repeat only the read, never an install, key, or assertion.
    path = "/sdcard/shell-ui.xml"

    def snapshot():
        message = adb("shell", "uiautomator", "dump", path)
        if "ERROR:" in message:
            raise RuntimeError(message)
        return list(ET.fromstring(adb("shell", "cat", path)).iter("node"))

    try:
        return snapshot()
    except (RuntimeError, ET.ParseError) as failed:
        print("UI_SNAPSHOT_RETRY", str(failed)[:180], flush=True)
        time.sleep(2)
        return snapshot()


def tap(text):
    # Android may draw a button's label in capitals.
    for node in ui_nodes():
        if (node.get("text") or "").casefold() == text.casefold():
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
            adb("shell", "input", "tap", (x1 + x2) // 2, (y1 + y2) // 2)
            return
    raise RuntimeError("Nothing on screen reads " + text)


def webview():
    return next((line.strip() for line in adb("shell", "dumpsys", "webviewupdate").splitlines() if "Current WebView package" in line), "unknown")


def leave_classic():
    """
    Ends the 1.x screens the smoke test left open the way a person leaves them: Home, so Classic saves
    its open puzzle on pause as 1.x always does, then a stop once its files have stopped changing. The
    snapshot that follows is then 1.x's own last word, and anything that changes after it was 2.0's.
    """
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    previous, deadline = None, time.monotonic() + 30
    while time.monotonic() < deadline:
        listing = legacy_listing()
        if listing == previous:
            break
        previous = listing
        time.sleep(2)
    adb("shell", "am", "force-stop", PKG)


def legacy():
    OUT.mkdir(parents=True, exist_ok=True)
    leave_classic()
    present = [p for p in LEGACY_PATHS if run_as("[ -e " + p + " ] && echo yes || true") == "yes"]
    archive = adb("exec-out", "run-as", PKG, "tar", "-cf", "-", *present, binary=True, timeout=300)
    names = tarfile.open(fileobj=io.BytesIO(archive)).getnames()
    if not any(PROJECT.match(name) for name in names):
        raise RuntimeError("The 1.x screens left no projects to migrate")
    (OUT / "legacy-1x.tar").write_bytes(archive)
    before = legacy_listing()
    version = webview()
    adb("shell", "am", "start", "-W", "-n", activity("StudioActivity"))
    time.sleep(3)
    texts = [node.get("text") for node in ui_nodes()]
    receipt = {"webview": version, "files": len(before.splitlines())}
    # 2.0 itself must leave every 1.x file as it was. Classic is the 1.x app: once it runs it saves its
    # open puzzle as 1.x always did, so after it opens the check is only that no 1.x file is gone.
    opened = by_path(legacy_listing())
    changed = sorted(name for name in set(opened) | set(by_path(before)) if opened.get(name) != by_path(before).get(name))
    if changed:
        lines = ["before: " + (by_path(before).get(name) or "(none)") + " | after: " + (opened.get(name) or "(none)") for name in changed]
        raise RuntimeError("Opening 2.0 changed 1.x files on the old-WebView device: " + ", ".join(changed) + "\n" + "\n".join(lines))
    if "Crossword Studio needs a newer Android System WebView" in texts:
        screen("old-webview")
        tap("Open Crossword Studio Classic")
        until(lambda: "MainActivity" in resumed(), "Classic to open from the WebView notice")
        time.sleep(3)
        after = by_path(legacy_listing())
        lost = sorted(set(by_path(before)) - set(after))
        if lost:
            raise RuntimeError("1.x files were missing after Classic opened: " + ", ".join(lost))
        receipt["fallback"] = "Classic opened"
        receipt["classicSaved"] = sorted(name for name, line in after.items() if by_path(before).get(name) != line)
    else:
        receipt["fallback"] = "not shown: this WebView runs the interface"
    adb("shell", "am", "force-stop", PKG)
    print("SHELL_LEGACY_DEVICE_VERIFIED " + json.dumps(receipt), flush=True)


def restore(archive, names):
    """
    Puts the archived 1.x files in the freshly installed app's storage. The app has never run, so its
    files and shared_prefs folders may not exist yet; tar runs where its exit status and messages come
    back (adb exec-in reports neither), and a difference names the files.
    """
    run_as("mkdir -p files shared_prefs")
    staged = "/data/local/tmp/legacy-1x.tar"
    local = OUT / "legacy-1x.tar"
    adb("push", str(local), staged, timeout=300)
    said = adb("shell", "cat " + staged + " | run-as " + PKG + " tar -xf - 2>&1; echo TAR_EXIT=$?", timeout=300)
    adb("shell", "rm", "-f", staged)
    listed = set(by_path(legacy_listing()))
    missing, extra = sorted(set(names) - listed), sorted(listed - set(names))
    if "TAR_EXIT=0" not in said or missing or extra:
        raise RuntimeError("The 1.x data was not restored exactly: " + str(len(names)) + " archived, " + str(len(listed)) + " present"
                           + "\nmissing: " + ", ".join(missing[:20]) + "\nunexpected: " + ", ".join(extra[:20]) + "\ntar: " + said[-2000:])


def shell(apk):
    archive = (OUT / "legacy-1x.tar").read_bytes()
    names = [m.name for m in tarfile.open(fileobj=io.BytesIO(archive)).getmembers() if m.isfile()]
    projects = sorted({PROJECT.match(n).group(1) for n in names if PROJECT.match(n)})
    checkpoints = sum(1 for n in names if CHECKPOINT.match(n) and CHECKPOINT.match(n).group(1) in projects)
    version = webview()
    package_manager()
    calm()
    install("-r", "-g", apk)
    adb("shell", "am", "force-stop", PKG)
    restore(archive, names)
    before = legacy_listing()
    env = dict(os.environ, CROSSWORD_ADB=ADB, SHELL_SERIAL=SERIAL, SHELL_OUT=str(OUT),
               SHELL_EXPECT=json.dumps({"projects": projects, "checkpoints": checkpoints}))
    calm()
    try:
        subprocess.run(["node", "tooling/verify_shell_android.mjs"], cwd=ROOT, env=env, check=True, timeout=900)
    finally:
        unchanged = legacy_listing() == before
        (OUT / "legacy-comparison.json").write_text(json.dumps({"files": len(before.splitlines()), "unchanged": unchanged}) + "\n")
        if not unchanged:
            raise RuntimeError("2.0 changed a 1.x file")
    noted = run_as("cat shared_prefs/studio2.xml")
    if 'name="legacyMigration" value="1"' not in noted:
        raise RuntimeError("The migration was not noted in the 2.0 preferences: " + noted)
    adb("shell", "am", "start", "-W", "-n", activity("MainActivity"))
    until(lambda: "MainActivity" in resumed(), "Classic to open after the migration")
    time.sleep(3)
    screen("classic-after")
    if "MainActivity" not in resumed():
        raise RuntimeError("Classic did not stay open after the migration")
    print("SHELL_DEVICE_VERIFIED " + json.dumps({"webview": version, "projects": len(projects), "checkpoints": checkpoints,
          "legacyFiles": len(before.splitlines()), "legacyUnchanged": True}), flush=True)


def texts():
    return [value for node in ui_nodes() for value in (node.get("text"), node.get("content-desc")) if value]


def find_text(pattern, what, seconds=60):
    """The first text on screen (a native control or a node of the WebView) that matches."""
    def look():
        seen = texts()
        if any(re.search(r"isn.t responding", t, re.I) for t in seen):
            calm()
            return None
        return next((t for t in seen if re.search(pattern, t, re.I)), None)
    return until(look, what, seconds)


def scroll_menu():
    """Scrolls the largest scrollable view (the menu) up by most of its height."""
    boxes = [tuple(map(int, re.findall(r"\d+", n.get("bounds")))) for n in ui_nodes() if n.get("scrollable") == "true"]
    if boxes:
        l, t, r, b = max(boxes, key=lambda x: (x[2] - x[0]) * (x[3] - x[1]))
        adb("shell", "input", "swipe", (l + r) // 2, t + (b - t) * 4 // 5, (l + r) // 2, t + (b - t) // 5, 400)


def classic_menu(item):
    """Opens a Classic menu action: the menu opens with every heading closed."""
    source = (ROOT / "android/app/src/main/java/com/jon/crosswordstudio/MenuModel.java").read_text(encoding="utf-8")
    groups = re.findall(r'"([^"]*)"', re.search(r'GROUPS\s*=\s*\{(.*?)\};', source, re.S).group(1))
    rows = [re.findall(r'"([^"]*)"', row) for row in
            re.findall(r'\{([^{}]*)\}', re.search(r'ITEMS\s*=\s*\{(.*?)\n\s*\};', source, re.S).group(1))]
    heading = next(groups[i] for i, row in enumerate(rows) if item in row)
    find_text("^Menu$", "the Classic grid screen")
    tap("Menu")
    find_text("^" + re.escape(heading) + "$", "the menu heading " + heading)
    tap(heading)
    for attempt in range(4):
        try:
            find_text("^" + re.escape(item) + "$", "the menu action " + item, 8)
            break
        except TimeoutError:
            scroll_menu()
    tap(item)


def installed_version():
    return adb("shell", "dumpsys", "package", PKG).split("versionName=")[1].splitlines()[0].strip()


def navigation(version):
    """Same 24 keys as the Android 11 baseline. Report samples, never infer user-visible paint from gfxinfo."""
    adb("shell", "dumpsys", "gfxinfo", PKG, "reset")
    adb("shell", "for n in 1 2 3 4 5 6 7 8 9 10 11 12; do input keyevent KEYCODE_DPAD_RIGHT; sleep .12; input keyevent KEYCODE_DPAD_LEFT; sleep .12; done")
    gfx = adb("shell", "dumpsys", "gfxinfo", PKG)
    memory = adb("shell", "dumpsys", "meminfo", PKG)
    (OUT / ("qa-navigation-" + version + ".txt")).write_text(gfx)
    (OUT / ("qa-navigation-memory-" + version + ".txt")).write_text(memory)
    metrics = {"keys": 24}
    for percentile, latency in re.findall(r"(\d+)\w{2} percentile:\s*(\d+)ms", gfx):
        metrics["p" + percentile + "Ms"] = int(latency)
    for key, pattern, raw in [("frames", r"Total frames rendered:\s*(\d+)", gfx), ("pssKiB", r"TOTAL PSS:\s*(\d+)", memory)]:
        if match := re.search(pattern, raw):
            metrics[key] = int(match.group(1))
    print("NAVIGATION", version, json.dumps(metrics), flush=True)
    return metrics


def installed_code():
    return int(re.search(r"versionCode=(\d+)", adb("shell", "dumpsys", "package", PKG)).group(1))


def studio_upgrade(previous, apk):
    """An install-over from the last signed Studio. Both builds display 2.0.0."""
    old = installed_code()
    # Leave room to tap the previous build's on-screen keyboard without scrolling.
    adb("shell", "wm", "size", "800x1660")
    adb("shell", "wm", "density", "160")
    adb("shell", "am", "start", "-W", "-n", activity("StudioActivity"))
    def press(label):
        def bounds():
            return next((n.get("bounds") for n in ui_nodes() if label in
                         (n.get("content-desc"), n.get("text")) and n.get("bounds")), None)
        rect = until(bounds, label, 90)
        x, y, right, bottom = map(int, re.findall(r"\d+", rect))
        adb("shell", "input", "tap", (x + right) // 2, (y + bottom) // 2)

    press("Enter W")
    pattern = r"row \d+, column \d+, W,.*entered"
    entered = find_text(pattern, "entered W in the earlier 2.0 build")
    same_cell = re.escape(entered.split("W,")[0]) + r"W,.*entered"
    screen("studio-before")
    adb("shell", "am", "force-stop", PKG)
    adb("shell", "wm", "size", "reset")
    adb("shell", "wm", "density", "reset")
    install("-r", "-g", apk)
    new = installed_code()
    if new <= old or installed_version() != "2.0.0":
        raise RuntimeError("The signed Studio update did not advance the version code")
    adb("shell", "am", "start", "-W", "-n", activity("StudioActivity"))
    find_text(same_cell, "the letter saved by the previous 2.0 build", 90)
    screen("studio-updated")
    press("Clues")
    find_text(r"^Puzzle$", "the return button in All Clues")
    screen("studio-clues")
    press("Puzzle")
    find_text(same_cell, "the same letter after returning from Clues")
    adb("shell", "am", "force-stop", PKG)
    adb("shell", "am", "start", "-W", "-n", activity("StudioActivity"))
    find_text(same_cell, "the same letter after cold start", 90)
    receipt = {"package": PKG, "previousCode": old, "currentCode": new, "webview": webview(),
               "previousApkSha256": hashlib.sha256(Path(previous).read_bytes()).hexdigest(),
               "currentApkSha256": hashlib.sha256(Path(apk).read_bytes()).hexdigest(),
               "entered": entered, "cluesRoundTrip": True, "reopened": True, "passed": True}
    (OUT / "studio-update.json").write_text(json.dumps(receipt, indent=2) + "\n")
    print("STUDIO_UPDATE_VERIFIED " + json.dumps(receipt), flush=True)


def upgrade(previous, apk, package):
    global PKG
    PKG = package
    if "package:" + PKG in adb("shell", "pm", "list", "packages", PKG).splitlines():
        if PKG == RELEASE:
            raise RuntimeError("Use a clean disposable emulator for the signed update check")
        adb("uninstall", PKG)
    package_manager()
    calm()
    install("-g", previous)
    before = installed_version()
    if before == "2.0.0":
        return studio_upgrade(previous, apk)
    adb("shell", "am", "start", "-W", "-n", activity("MainActivity"))
    marker = "UpdateProbe" + str(int(time.time()) % 100000)
    # The small-puzzle chooser first shipped in 1.2.1. On 1.2.0 use
    # the initial 15 x 15 that the app creates on a fresh installation.
    if before == "1.2.1":
        classic_menu("New small puzzle")
        find_text("^5 × 5$", "the small sizes")
        tap("5 × 5")
    find_text("^Menu$", "the previous editor before typing")
    adb("shell", "input", "keyevent", "KEYCODE_W")
    classic_menu("Rename / save")
    # An ElementTree leaf tests false even when the EditText exists.
    bounds = until(lambda: next((n.get("bounds") for n in ui_nodes() if n.get("class") == "android.widget.EditText"), None), "the name field")
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", bounds))
    adb("shell", "input", "tap", (x1 + x2) // 2, (y1 + y2) // 2)
    adb("shell", "input", "keyevent", "KEYCODE_MOVE_END", *(["KEYCODE_DEL"] * 40))
    adb("shell", "input", "text", marker)
    find_text(marker, "the typed puzzle name")
    tap("Save")
    find_text("^Menu$", "the grid after saving")
    screen("update-before")
    old_metrics = navigation(before)
    adb("shell", "am", "force-stop", PKG)
    install("-r", "-g", apk)
    after = installed_version()
    if after == before:
        raise RuntimeError("The update did not change the installed version")
    # The migration notice lives in the sidebar, which is hidden on phones.
    # Check the notice with the sidebar visible, then return to phone size.
    adb("shell", "wm", "size", "1280x1600")
    adb("shell", "wm", "density", "160")
    adb("shell", "am", "start", "-W", "-n", activity("StudioActivity"))
    notice = find_text(r"Imported \d+ puzzles? from Crossword Studio 1\.x", "the 2.0 migration notice", 240)
    find_text(marker, "the 1.x puzzle open in 2.0", 60)
    entered = find_text(r"row \d+, column \d+, W,.*entered", "the migrated entered letter", 60)
    screen("update-after")
    adb("shell", "am", "force-stop", PKG)
    adb("shell", "wm", "size", "reset")
    adb("shell", "wm", "density", "reset")
    adb("shell", "am", "start", "-W", "-n", activity("StudioActivity"))
    find_text(marker, "the same project after a cold restart", 90)
    find_text(re.escape(entered.split("W,")[0]) + "W,.*entered", "the same entered letter after a cold restart", 60)
    screen("update-reopened")
    new_metrics = navigation(after)
    adb("shell", "am", "start", "-W", "-n", activity("MainActivity"))
    until(lambda: "MainActivity" in resumed(), "Classic to open after the update")
    find_text("^Menu$", "the Classic grid after the update")
    receipt = {"package": PKG, "previousVersion": before, "currentVersion": after, "webview": webview(),
               "previousApkSha256": hashlib.sha256(Path(previous).read_bytes()).hexdigest(),
               "currentApkSha256": hashlib.sha256(Path(apk).read_bytes()).hexdigest(),
               "navigation": {before: old_metrics, after: new_metrics},
               "puzzle": marker, "notice": notice, "entered": entered, "reopened": True, "classicOpens": True, "passed": True}
    (OUT / ("shell-update-" + before + ".json")).write_text(json.dumps(receipt, indent=2) + "\n")
    print("SHELL_UPDATE_VERIFIED " + json.dumps(receipt), flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("mode", choices=["legacy", "shell", "upgrade"])
    parser.add_argument("--apk", type=Path, help="The 2.0 APK to install (shell and upgrade modes)")
    parser.add_argument("--previous", type=Path, help="The earlier APK to install first (upgrade mode)")
    parser.add_argument("--package", default=PKG, choices=[PKG, RELEASE], help="The package both APKs use (upgrade mode)")
    args = parser.parse_args()
    if args.mode == "legacy":
        legacy()
    elif not args.apk:
        parser.error(args.mode + " needs --apk")
    elif args.mode == "shell":
        shell(args.apk)
    elif not args.previous:
        parser.error("upgrade needs --previous")
    else:
        try:
            upgrade(args.previous, args.apk, args.package)
        except Exception:
            try:
                screen("update-failure")
                (OUT / "update-failure.xml").write_text(adb("shell", "cat", "/sdcard/shell-ui.xml"))
            finally:
                raise
