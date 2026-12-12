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
parser.add_argument("--previous", type=Path, help="Exact published original-key APK to install first in the signed upgrade test")
parser.add_argument("--previous-1-1", type=Path, help="Published signed v1.1.0 APK for the migration chain")
parser.add_argument("--previous-1-1-1", type=Path, help="Published signed v1.1.1 APK in the upgrade chain")
parser.add_argument("--previous-1-1-2", type=Path, help="Optional 1.1.2 migration fixture. Defaults to a build from its pinned development revision.")
parser.add_argument("--previous-1-2-0", type=Path, help="Published signed 1.2.0 APK to test directly before the full chain")
parser.add_argument("--previous-1-2-1", type=Path, help="Signed 1.2.1 APK delivered privately: tested directly on Android 11 and into the 2.0 interface on Android 15")
parser.add_argument("--previous-studio", type=Path, help="Signed earlier 2.0 build for the standalone Android 15 check")
parser.add_argument("--pair-only", action="store_true", help="Compare exported authored data for one signed 1.2.x update on Android 11")
parser.add_argument("--signed-shell-only", action="store_true", help="Check one signed update in the Android 15 shell")
parser.add_argument("--shell-only", action="store_true", help="Retry only the Android 15 part (the 2.0 interface and the 1.2.1 update) "
                    "with the 1.x data an earlier full run saved in build/device-checks/legacy-1x.tar. A release candidate runs the full check.")
args = parser.parse_args()
if args.shell_only and (args.signed or args.running or args.pair_only):
    parser.error("--shell-only is for the QA build on a fresh emulator")
if args.shell_only and not (OUT/"legacy-1x.tar").is_file():
    parser.error("--shell-only needs build/device-checks/legacy-1x.tar from an earlier full run")
if args.previous_1_2_0 and not args.signed:
    parser.error("--previous-1-2-0 requires --signed")
if args.previous_1_2_1 and not args.signed:
    parser.error("--previous-1-2-1 requires --signed")
if args.previous_studio and not args.signed_shell_only:
    parser.error("--previous-studio requires --signed-shell-only")
if args.pair_only or args.signed_shell_only:
    if not args.signed or args.running or args.shell_only or (args.pair_only and args.signed_shell_only) or \
            sum(map(bool, (args.previous_1_2_0, args.previous_1_2_1, args.previous_studio))) != 1 or any((args.previous, args.previous_1_1, args.previous_1_1_1, args.previous_1_1_2)):
        parser.error("Select one standalone check, a signed candidate and exactly one baseline on a disposable emulator")


def run(*argv):
    subprocess.run(list(map(str, argv)), cwd=ROOT, env=env, check=True)


PREVIOUS_RELEASE = "c979d6e41ad8bcce90463374fcb361b77c16d8f5"  # v1.0.0 release commit (tag v1.0.0, published APK SHA-256 6c6966dc...ba86)
ONE_TWO_ONE = "3d3d1c100fdfd868758473039ad5670a4dad5cb5"  # 1.2.1 candidate commit (signed APK SHA-256 08d76163...79e8)


def old_build(folder, signed, release=PREVIOUS_RELEASE, version="1.0.0"):
    archive = folder / "source.tar"
    with archive.open("wb") as stream:
        subprocess.run(["git","archive",release],cwd=ROOT,check=True,stdout=stream)
    with tarfile.open(archive) as source:
        source.extractall(folder,filter="data")
    run("node",folder/"engine/build.mjs")
    run(sys.executable,folder/"tooling/prepare_assets.py")
    target=OUT/("previous-"+version+("-signed.apk" if signed else "-qa.apk"))
    run(sys.executable,"tooling/build_apk.py","--app",folder/"android/app/src/main","--output",target,
        "--abis","x86_64",*([] if signed else ["--emulator-test"]))
    return target


def upgrade_arguments():
    if args.pair_only:
        baseline = args.previous_1_2_0 or args.previous_1_2_1
        return [baseline, args.signed, "--production", "--previous-1-2-0" if args.previous_1_2_0 else "--previous-1-2-1", baseline, "--pair-only"]
    previous=args.previous if args.signed and args.previous else None
    if previous is None:
        with tempfile.TemporaryDirectory() as staging:
            previous=old_build(Path(staging),bool(args.signed))
    intermediate = args.previous_1_1
    if intermediate is None:
        with tempfile.TemporaryDirectory() as staging:
            intermediate = old_build(Path(staging), bool(args.signed), "d95a6e5c96088b2fe28dd83f5f590e9e3ecac330", "1.1.0")
    patch_base = args.previous_1_1_1
    if patch_base is None:
        with tempfile.TemporaryDirectory() as staging:
            patch_base = old_build(Path(staging), bool(args.signed), "f7adb353f72fa30f65306e3c9dce418b54ff04ab", "1.1.1")
    gallery_base = args.previous_1_1_2
    if gallery_base is None:
        with tempfile.TemporaryDirectory() as staging:
            gallery_base = old_build(Path(staging), bool(args.signed), "db2a1c760d996675968f5b9a704d334e9c24e7f7", "1.1.2")
    if not args.signed:
        current=OUT/"current-qa.apk"
        run("bash","build.sh","--emulator-test","--abis","x86_64","--output",current)
    else:
        current=args.signed
    flags = [previous,current,"--intermediate",intermediate,"--patch-base",patch_base,"--gallery-base",gallery_base]
    if args.signed:
        flags.append("--production")
    if args.previous_1_2_0:
        flags.extend(["--previous-1-2-0",args.previous_1_2_0])
    if args.previous_1_2_1:
        flags.extend(["--previous-1-2-1",args.previous_1_2_1])
    return flags


def update_baseline():
    """The 1.2.1 that the Android 15 update check installs before 2.0: the signed APK, or a QA build of its commit."""
    if args.signed:
        return args.previous_1_2_1
    if args.running:
        return None
    with tempfile.TemporaryDirectory() as staging:
        return old_build(Path(staging), False, ONE_TWO_ONE, "1.2.1")


run(sys.executable,"tooling/bootstrap.py")
if args.signed_shell_only:
    smoke_args = [None, args.signed]
elif args.shell_only:
    smoke_args = [None, OUT/"current-qa.apk"]
    run("bash","build.sh","--emulator-test","--abis","x86_64","--output",smoke_args[1])
else:
    smoke_args = upgrade_arguments()
update_from = (args.previous_1_2_0 or args.previous_1_2_1 or args.previous_studio) if args.signed_shell_only else (None if args.pair_only else update_baseline())
if not (args.shell_only or args.signed_shell_only):
    # Both native gates use the DocumentsUI picker instrumentation for the local clue file.
    run(sys.executable,"tooling/pdf-smoke/build.py")

def settled(started):
    """After sys.boot_completed: the package manager answers three times in a row. An emulator can restart
    its system server just after reporting boot (QA run 48910712210: "Can't find service: package")."""
    answered, deadline = 0, time.monotonic()+180
    while time.monotonic()<deadline:
        if started.poll() is not None:
            raise RuntimeError("Emulator exited after Android reported boot")
        try:
            out=subprocess.run([ADB,"-s","emulator-5554","shell","pm","path","android"],env=env,timeout=30,capture_output=True).stdout
            answered = answered+1 if b"package:" in out else 0
        except subprocess.TimeoutExpired: answered=0
        if answered>=3: return started
        time.sleep(3)
    raise TimeoutError("Android's package manager did not answer after boot")


def boot(avd, memory, log, cores="2"):
    """Starts a disposable emulator on port 5554 and waits for Android to finish booting."""
    accelerated=os.access("/dev/kvm",os.R_OK|os.W_OK)
    started=subprocess.Popen([CACHE/"emulator/emulator/emulator","-avd",avd,"-port","5554","-read-only",
        "-no-window","-no-audio","-no-boot-anim","-no-snapshot","-no-metrics","-gpu","swiftshader",
        "-accel","on" if accelerated else "off","-memory",memory,"-cores",cores,"-feature","-Vulkan"],
        env=env,stdout=log,stderr=subprocess.STDOUT)
    deadline=time.monotonic()+(300 if accelerated else 900)
    while time.monotonic()<deadline:
        if started.poll() is not None:
            print((OUT/"emulator.log").read_text(errors="replace")[-3500:], flush=True)
            raise RuntimeError("Emulator exited before Android finished booting")
        try:
            prop=subprocess.run([ADB,"-s","emulator-5554","shell","getprop","sys.boot_completed"],
                env=env,timeout=10,capture_output=True).stdout
            if prop.strip()==b"1": return settled(started)
        except subprocess.TimeoutExpired: pass
        time.sleep(2)
    raise TimeoutError("Android boot timed out")


def stop(started):
    if started is None: return
    started.terminate()
    try: started.wait(timeout=10)
    except subprocess.TimeoutExpired: started.kill(); started.wait()
    subprocess.run([ADB,"kill-server"],env=env,check=False)


# The 2.0 interface is checked on a second, Android 15 device: Android 11's built-in WebView is too old for it.
shell_check = not args.signed and not args.running
second_device = bool(update_from)
process=None
with (OUT/"emulator.log").open("wb") as log:
    try:
        if not args.running:
            run(sys.executable,"tooling/setup_emulator.py",*(["--api","35"] if second_device else []))
            if not (args.shell_only or args.signed_shell_only):
                process=boot("Crossword","2048",log)
        if args.signed_shell_only:
            print("SIGNED_SHELL_ONLY: Android 15 install-over and migration, separate from full release gates", flush=True)
        elif args.shell_only:
            print("SHELL_ONLY: the Android 11 checks did not run; the 1.x data is the archive of an earlier full run", flush=True)
        else:
            if not args.signed:
                run(sys.executable,"tests/submission/emulator_smoke.py")
                run(sys.executable,"tests/submission/verify_pdfs.py")
            run(sys.executable,"tooling/android_smoke.py",*smoke_args)
            if not args.signed:
                # The 1.x data those screens wrote, and the 2.0 launcher on a WebView too old for the interface.
                run(sys.executable,"tooling/check_shell_android.py","legacy")
        if second_device:
            stop(process); process=None
            process=boot("Crossword35","3072",log,"4")
            if shell_check:
                run(sys.executable,"tooling/check_shell_android.py","shell","--apk",smoke_args[1])
            # 1.2.1 made a puzzle on its own screens, 2.0 installed over it, and the 2.0 interface showing it.
            run(sys.executable,"tooling/check_shell_android.py","upgrade","--previous",update_from,"--apk",smoke_args[1],
                "--package","com.jon.crosswordstudio" if args.signed else "com.jon.crosswordstudio.qa")
    finally:
        stop(process)
