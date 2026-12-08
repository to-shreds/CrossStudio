"""Build the prior app, upgrade in an Android emulator, and verify native PDF output."""
import argparse
import os
from pathlib import Path
import subprocess
import sys
import tarfile
import tempfile
import time

ROOT = Path(__file__).resolve().parents[1]
CACHE = ROOT / ".build-tools"
OUT = ROOT / "build/device-checks"
OUT.mkdir(parents=True, exist_ok=True)
ADB = CACHE / "platform-tools/platform-tools/adb"
env = dict(os.environ, CROSSWORD_ADB=str(ADB), ANDROID_AVD_HOME=str(CACHE/"avds"),
           ANDROID_USER_HOME=str(CACHE/"android-user"), ANDROID_SDK_ROOT=str(CACHE/"sdk"),
           ANDROID_HOME=str(CACHE/"sdk"), ANDROID_I_WANT_MY_TCG="yes")
parser = argparse.ArgumentParser()
parser.add_argument("--running", action="store_true", help="Use the task's already booted disposable emulator")
parser.add_argument("--signed", type=Path, help="Test this release APK with the historical production signer")
parser.add_argument("--previous", type=Path, help="Exact original 0.1.0 APK for signed upgrade test")
args = parser.parse_args()


def run(*argv):
    subprocess.run(list(map(str, argv)), cwd=ROOT, env=env, check=True)


def old_build(folder, signed):
    archive = folder / "source.tar"
    with archive.open("wb") as stream:
        subprocess.run(["git","archive","6f7849df0ae1ef03014f4cccfe70a9d3dc0cbeb6"],cwd=ROOT,check=True,stdout=stream)
    with tarfile.open(archive) as source:
        source.extractall(folder,filter="data")
    run("node",folder/"engine/build.mjs")
    run(sys.executable,folder/"tooling/prepare_assets.py")
    target=OUT/("previous-0.2.0-signed.apk" if signed else "previous-0.2.0-qa.apk")
    run(sys.executable,"tooling/build_apk.py","--app",folder/"android/app/src/main","--output",target,
        "--abis","x86_64",*([] if signed else ["--emulator-test"]))
    return target


run(sys.executable,"tooling/bootstrap.py")
with tempfile.TemporaryDirectory() as staging:
    previous=old_build(Path(staging),bool(args.signed))
if not args.signed:
    current=OUT/"current-qa.apk"
    run("bash","build.sh","--emulator-test","--abis","x86_64","--output",current)
    run(sys.executable,"tooling/pdf-smoke/build.py")
else:
    current=args.signed

process=None
with (OUT/"emulator.log").open("wb") as log:
    try:
        if not args.running:
            run(sys.executable,"tooling/setup_emulator.py")
            accelerated=os.access("/dev/kvm",os.R_OK|os.W_OK)
            process=subprocess.Popen([CACHE/"emulator/emulator/emulator","-avd","Crossword","-port","5554","-read-only",
                "-no-window","-no-audio","-no-boot-anim","-no-snapshot","-no-metrics","-gpu","swiftshader",
                "-accel","on" if accelerated else "off","-memory","2048","-cores","2","-feature","-Vulkan"],
                env=env,stdout=log,stderr=subprocess.STDOUT)
            deadline=time.monotonic()+(300 if accelerated else 900)
            while time.monotonic()<deadline:
                if process.poll() is not None:
                    print((OUT/"emulator.log").read_text(errors="replace")[-3500:], flush=True)
                    raise RuntimeError("Emulator exited before Android finished booting")
                try:
                    prop=subprocess.run([ADB,"-s","emulator-5554","shell","getprop","sys.boot_completed"],
                        env=env,timeout=10,capture_output=True).stdout
                    if prop.strip()==b"1": break
                except subprocess.TimeoutExpired: pass
                time.sleep(2)
            else: raise TimeoutError("Android boot timed out")
        if args.signed:
            initial=args.previous or previous
            steps=["--intermediate",previous] if args.previous else []
            run(sys.executable,"tooling/android_smoke.py",initial,current,*steps,"--production")
        else:
            run(sys.executable,"tests/submission/emulator_smoke.py")
            run(sys.executable,"tests/submission/verify_pdfs.py")
            run(sys.executable,"tooling/android_smoke.py",previous,current)
    finally:
        if process is not None:
            process.terminate()
            try: process.wait(timeout=10)
            except subprocess.TimeoutExpired: process.kill(); process.wait()
