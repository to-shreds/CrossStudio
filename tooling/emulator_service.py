#!/usr/bin/env python3
"""Run emulator and adb in one process namespace for native smoke testing.

An optional JSON command in .build-tools/emulator-command.json contains an id,
an adb argument list, and (for binary output) a project-relative output path.
Results are written to .build-tools/emulator-result-<id>.json. A command with
shutdown=true stops the service. This is a development tool, never an APK asset.
"""
import json
import os
from pathlib import Path
import subprocess
import time

ROOT = Path(__file__).resolve().parents[1]
CACHE = ROOT / ".build-tools"
ADB = CACHE / "platform-tools/platform-tools/adb"
EMULATOR = CACHE / "emulator/emulator/emulator"
STATUS = CACHE / "emulator-service.json"
COMMAND = CACHE / "emulator-command.json"


def atomic_json(path, value):
    temp = path.with_suffix(".writing")
    temp.write_text(json.dumps(value, indent=2) + "\n")
    temp.replace(path)


def adb(args, timeout=30):
    return subprocess.run([str(ADB), "-s", "emulator-5554", *args],
                          capture_output=True, timeout=timeout)


def main():
    env = os.environ.copy()
    env.update(ANDROID_AVD_HOME=str(CACHE / "avds"),
               ANDROID_USER_HOME=str(CACHE / "android-user"),
               ANDROID_SDK_ROOT=str(CACHE / "sdk"), ANDROID_I_WANT_MY_TCG="yes")
    subprocess.run([str(ADB), "start-server"], env=env, check=True)
    log = open(CACHE / "emulator.log", "wb")
    process = subprocess.Popen([str(EMULATOR), "-avd", "Crossword", "-port", "5554",
                                "-read-only",
                                "-no-window", "-no-audio", "-no-boot-anim", "-no-snapshot",
                                "-no-metrics", "-gpu", "swiftshader", "-accel", "off",
                                "-memory", "2048", "-cores", "2", "-feature", "-Vulkan"],
                               env=env, stdout=log, stderr=subprocess.STDOUT)
    start = time.monotonic()
    ready = False
    try:
        while process.poll() is None:
            if not ready:
                try:
                    result = adb(["shell", "getprop", "sys.boot_completed"], timeout=8)
                    ready = result.stdout.strip() == b"1"
                except subprocess.TimeoutExpired:
                    pass
                atomic_json(STATUS, {"ready": ready, "softwareCpu": True,
                                     "elapsedSeconds": round(time.monotonic() - start)})
                if ready:
                    print("Android API 30 software emulator is ready", flush=True)
                if time.monotonic() - start > 900:
                    raise RuntimeError("Android emulator did not finish booting in 15 minutes")
            if COMMAND.exists():
                cmd = json.loads(COMMAND.read_text())
                COMMAND.unlink()
                ident = str(cmd.get("id", "command"))
                if not ident.replace("-", "").replace("_", "").isalnum():
                    raise RuntimeError("Invalid command identifier")
                if cmd.get("shutdown"):
                    break
                try:
                    result = adb(cmd["args"], timeout=min(int(cmd.get("timeout", 60)), 180))
                    output = cmd.get("output")
                    if output:
                        path = (ROOT / output).resolve()
                        if ROOT not in path.parents:
                            raise RuntimeError("Output must be inside project")
                        path.parent.mkdir(parents=True, exist_ok=True)
                        path.write_bytes(result.stdout)
                    atomic_json(CACHE / ("emulator-result-" + ident + ".json"), {
                        "id": ident, "returncode": result.returncode,
                        "stdout": "[saved to " + output + "]" if output else result.stdout.decode("utf-8", "replace"),
                        "stderr": result.stderr.decode("utf-8", "replace")})
                except subprocess.TimeoutExpired as e:
                    atomic_json(CACHE / ("emulator-result-" + ident + ".json"), {
                        "id": ident, "timedOut": True, "error": str(e),
                        "stdout": (e.stdout or b"").decode("utf-8", "replace"),
                        "stderr": (e.stderr or b"").decode("utf-8", "replace")})
                except Exception as e:
                    atomic_json(CACHE / ("emulator-result-" + ident + ".json"), {"id": ident, "error": str(e)})
            time.sleep(2)
        if process.poll() is not None:
            raise RuntimeError("Emulator exited with status " + str(process.returncode))
    finally:
        process.terminate()
        try:
            process.wait(timeout=15)
        except subprocess.TimeoutExpired:
            process.kill()
        log.close()
        atomic_json(STATUS, {"ready": False, "stopped": True})


if __name__ == "__main__":
    main()
