#!/usr/bin/env python3
"""Optional Linux emulator setup; downloads about 1 GB from Google.

Android 11 (AVD "Crossword") runs the 1.x upgrade chain. With --api 35, an Android 15 device
(AVD "Crossword35") is set up as well, whose built-in WebView runs the 2.0 interface.
"""
import argparse
from pathlib import Path
import concurrent.futures
import hashlib
import shutil
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[1]
CACHE = ROOT / ".build-tools"
ITEMS = [
    ("emulator-linux_x64-16982698.zip", "https://dl.google.com/android/repository/emulator-linux_x64-16982698.zip",
     "68cef99afee0bdc875acb671082cb75a46a4ab79", "emulator"),
    ("x86_64-30_r11.zip", "https://dl.google.com/android/repository/sys-img/android/x86_64-30_r11.zip",
     "5e4de3946d46f88856c35efcc4d797b381456347", "system-image"),
]
# Android 15 default image (repository sys-img2-4.xml: system-images;android-35;default;x86_64, revision 2).
API_35 = ("x86_64-35_r02.zip", "https://dl.google.com/android/repository/sys-img/android/x86_64-35_r02.zip",
          "2d857d170c0d1b827149565da34b3383e5306f7f", "system-image-35")


def download(item):
    name, url, expected, target = item
    path = CACHE / name
    if not path.exists():
        print("Downloading " + name, flush=True)
        temp = path.with_suffix(".part")
        with urllib.request.urlopen(url, timeout=120) as r, open(temp, "wb") as f:
            shutil.copyfileobj(r, f)
        temp.replace(path)
    digest = hashlib.sha1()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            digest.update(chunk)
    if digest.hexdigest() != expected:
        raise RuntimeError("Checksum mismatch: " + name)
    dest = CACHE / target
    marker = dest / ".extracted"
    if not marker.exists():
        dest.mkdir(exist_ok=True)
        with zipfile.ZipFile(path) as z:
            for member in z.infolist():
                member_path = (dest / member.filename).resolve()
                if dest.resolve() not in member_path.parents and member_path != dest.resolve():
                    raise RuntimeError("Unsafe archive")
                z.extract(member, dest)
                if member_path.is_file() and member.external_attr >> 16:
                    member_path.chmod(member.external_attr >> 16)
        marker.touch()
    print("Ready " + target, flush=True)


def avd(name, api, sysdir, ram, disk="2G", cores="2"):
    avdhome = CACHE / "avds"
    avdhome.mkdir(exist_ok=True)
    avd = avdhome / (name + ".avd")
    avd.mkdir(exist_ok=True)
    (avdhome / (name + ".ini")).write_text("avd.ini.encoding=UTF-8\npath=" + str(avd) + "\ntarget=android-" + str(api) + "\n")
    config = {
        "AvdId": name, "avd.ini.displayname": "Crossword Studio Test " + str(api),
        "avd.ini.encoding": "UTF-8", "abi.type": "x86_64", "hw.cpu.arch": "x86_64",
        "hw.cpu.ncore": cores, "hw.ramSize": ram, "hw.lcd.width": "720",
        "hw.lcd.height": "1280", "hw.lcd.density": "320", "hw.keyboard": "yes",
        "hw.gpu.enabled": "yes", "hw.gpu.mode": "swiftshader", "hw.mainKeys": "no",
        "hw.initialOrientation": "Portrait", "image.sysdir.1": str(CACHE / sysdir / "x86_64"),
        "tag.id": "default", "tag.display": "Default Android System Image", "target": "android-" + str(api),
        "PlayStore.enabled": "false", "disk.dataPartition.size": disk, "showDeviceFrame": "no",
        "fastboot.forceColdBoot": "yes",
    }
    # Written each time, so a changed setting reaches a device set up earlier.
    (avd / "config.ini").write_text("\n".join(k + "=" + v for k, v in config.items()) + "\n")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--api", type=int, choices=[30, 35], default=30, help="35 also sets up the Android 15 device")
    args = parser.parse_args()
    CACHE.mkdir(exist_ok=True)
    items = ITEMS + ([API_35] if args.api == 35 else [])
    with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:
        list(pool.map(download, items))
    avd("Crossword", 30, "system-image", "2048")
    if args.api == 35:
        # Four cores: with two, System UI stopped responding just after boot (QA run 48917730505).
        avd("Crossword35", 35, "system-image-35", "3072", "4G", "4")
    sdk = CACHE / "sdk"
    sdk.mkdir(exist_ok=True)
    (CACHE / "android-user").mkdir(exist_ok=True)
    for name, source in [("emulator", CACHE / "emulator/emulator"), ("platform-tools", CACHE / "platform-tools/platform-tools")]:
        link = sdk / name
        if not link.exists():
            link.symlink_to(source, target_is_directory=True)


if __name__ == "__main__":
    main()
