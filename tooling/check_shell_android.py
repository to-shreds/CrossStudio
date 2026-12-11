"""The 2.0 shell on a disposable emulator, after tooling/android_smoke.py has driven the 1.x screens.

legacy: on the Android 11 emulator that ran the 1.x upgrade chain. Saves the 1.x data those screens
        wrote (build/device-checks/legacy-1x.tar), and checks that the 2.0 launcher, whose built-in
        WebView is too old for the interface, offers Classic instead of a blank page.
shell:  on a current emulator. Installs the QA APK, restores that 1.x data exactly, runs
        tooling/verify_shell_android.mjs on the real interface, then checks that no 1.x file
        changed, that the migration was noted only in the 2.0 preferences, and that Classic still opens.
"""
import argparse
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
PKG = "com.jon.crosswordstudio.qa"
STUDIO = PKG + "/com.jon.crosswordstudio.StudioActivity"
CLASSIC = PKG + "/com.jon.crosswordstudio.MainActivity"
LEGACY_PATHS = ("files/puzzles", "files/history", "shared_prefs/studio.xml")
PROJECT = re.compile(r"files/puzzles/([A-Za-z0-9-]{1,80})\.json(\.bak)?$")
CHECKPOINT = re.compile(r"files/history/([A-Za-z0-9-]{1,80})/[0-9]{19}-[0-9a-f-]{36}\.(snap|pin)$")


def adb(*args, data=None, binary=False, timeout=120):
    result = subprocess.run([ADB, "-s", SERIAL, *map(str, args)], input=data, capture_output=True, timeout=timeout)
    if result.returncode:
        raise RuntimeError("adb " + " ".join(map(str, args)) + " failed: " + result.stderr.decode(errors="replace"))
    return result.stdout if binary else result.stdout.decode(errors="replace").strip()


def run_as(script, **kw):
    return adb("shell", "run-as", PKG, "sh", "-c", "'" + script + "'", **kw)


def legacy_listing():
    """Every 1.x file with its size, modification time and SHA-256."""
    script = ("for p in " + " ".join(LEGACY_PATHS) + "; do [ -e $p ] && find $p -type f; done | sort | "
              "while read f; do echo \"$(stat -c %s:%Y \"$f\") $(sha256sum \"$f\")\"; done")
    return run_as(script)


def resumed():
    return " ".join(line for line in adb("shell", "dumpsys", "activity", "activities").splitlines() if "ResumedActivity" in line)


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
    adb("shell", "uiautomator", "dump", "/sdcard/shell-ui.xml")
    return list(ET.fromstring(adb("shell", "cat", "/sdcard/shell-ui.xml")).iter("node"))


def tap(text):
    for node in ui_nodes():
        if node.get("text") == text:
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
            adb("shell", "input", "tap", (x1 + x2) // 2, (y1 + y2) // 2)
            return
    raise RuntimeError("Nothing on screen reads " + text)


def webview():
    return next((line.strip() for line in adb("shell", "dumpsys", "webviewupdate").splitlines() if "Current WebView package" in line), "unknown")


def legacy():
    OUT.mkdir(parents=True, exist_ok=True)
    present = [p for p in LEGACY_PATHS if run_as("[ -e " + p + " ] && echo yes || true") == "yes"]
    archive = adb("exec-out", "run-as", PKG, "tar", "-cf", "-", *present, binary=True, timeout=300)
    names = tarfile.open(fileobj=io.BytesIO(archive)).getnames()
    if not any(PROJECT.match(name) for name in names):
        raise RuntimeError("The 1.x screens left no projects to migrate")
    (OUT / "legacy-1x.tar").write_bytes(archive)
    before = legacy_listing()
    version = webview()
    adb("shell", "am", "start", "-W", "-n", STUDIO)
    time.sleep(3)
    texts = [node.get("text") for node in ui_nodes()]
    receipt = {"webview": version, "files": len(before.splitlines())}
    if "Crossword Studio needs a newer Android System WebView" in texts:
        screen("old-webview")
        tap("Open Crossword Studio Classic")
        until(lambda: "MainActivity" in resumed(), "Classic to open from the WebView notice")
        receipt["fallback"] = "Classic opened"
    else:
        receipt["fallback"] = "not shown: this WebView runs the interface"
    if legacy_listing() != before:
        raise RuntimeError("Opening 2.0 changed 1.x files on the old-WebView device")
    adb("shell", "am", "force-stop", PKG)
    print("SHELL_LEGACY_DEVICE_VERIFIED " + json.dumps(receipt), flush=True)


def shell(apk):
    archive = (OUT / "legacy-1x.tar").read_bytes()
    names = [m.name for m in tarfile.open(fileobj=io.BytesIO(archive)).getmembers() if m.isfile()]
    projects = sorted({PROJECT.match(n).group(1) for n in names if PROJECT.match(n)})
    checkpoints = sum(1 for n in names if CHECKPOINT.match(n) and CHECKPOINT.match(n).group(1) in projects)
    version = webview()
    adb("install", "-r", "-g", apk, timeout=300)
    adb("shell", "am", "force-stop", PKG)
    adb("exec-in", "run-as", PKG, "tar", "-xf", "-", data=archive, timeout=300)
    before = legacy_listing()
    if len(before.splitlines()) != len(names):
        raise RuntimeError("The 1.x data was not restored exactly")
    env = dict(os.environ, CROSSWORD_ADB=ADB, SHELL_SERIAL=SERIAL, SHELL_OUT=str(OUT),
               SHELL_EXPECT=json.dumps({"projects": projects, "checkpoints": checkpoints}))
    subprocess.run(["node", "tooling/verify_shell_android.mjs"], cwd=ROOT, env=env, check=True, timeout=1800)
    if legacy_listing() != before:
        raise RuntimeError("2.0 changed a 1.x file")
    noted = run_as("cat shared_prefs/studio2.xml")
    if 'name="legacyMigration" value="1"' not in noted:
        raise RuntimeError("The migration was not noted in the 2.0 preferences: " + noted)
    adb("shell", "am", "start", "-W", "-n", CLASSIC)
    until(lambda: "MainActivity" in resumed(), "Classic to open after the migration")
    time.sleep(3)
    screen("classic-after")
    if "MainActivity" not in resumed():
        raise RuntimeError("Classic did not stay open after the migration")
    print("SHELL_DEVICE_VERIFIED " + json.dumps({"webview": version, "projects": len(projects), "checkpoints": checkpoints,
          "legacyFiles": len(before.splitlines()), "legacyUnchanged": True}), flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("mode", choices=["legacy", "shell"])
    parser.add_argument("--apk", type=Path, help="The QA APK to install (shell mode)")
    args = parser.parse_args()
    if args.mode == "legacy":
        legacy()
    else:
        if not args.apk:
            parser.error("shell needs --apk")
        shell(args.apk)
