#!/usr/bin/env python3
"""Optional Linux Android 11 emulator setup; downloads about 1 GB from Google."""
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


def main():
    CACHE.mkdir(exist_ok=True)
    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
        list(pool.map(download, ITEMS))
    avdhome = CACHE / "avds"
    avdhome.mkdir(exist_ok=True)
    avd = avdhome / "Crossword.avd"
    avd.mkdir(exist_ok=True)
    (avdhome / "Crossword.ini").write_text("avd.ini.encoding=UTF-8\npath=" + str(avd) + "\ntarget=android-30\n")
    config = {
        "AvdId": "Crossword", "avd.ini.displayname": "Crossword Studio Test",
        "avd.ini.encoding": "UTF-8", "abi.type": "x86_64", "hw.cpu.arch": "x86_64",
        "hw.cpu.ncore": "2", "hw.ramSize": "2048", "hw.lcd.width": "720",
        "hw.lcd.height": "1280", "hw.lcd.density": "320", "hw.keyboard": "yes",
        "hw.gpu.enabled": "yes", "hw.gpu.mode": "swiftshader", "hw.mainKeys": "no",
        "hw.initialOrientation": "Portrait", "image.sysdir.1": str(CACHE / "system-image/x86_64"),
        "tag.id": "default", "tag.display": "Default Android System Image", "target": "android-30",
        "PlayStore.enabled": "false", "disk.dataPartition.size": "2G", "showDeviceFrame": "no",
        "fastboot.forceColdBoot": "yes",
    }
    if not (avd / "config.ini").exists():
        (avd / "config.ini").write_text("\n".join(k + "=" + v for k, v in config.items()) + "\n")
    sdk = CACHE / "sdk"
    sdk.mkdir(exist_ok=True)
    (CACHE / "android-user").mkdir(exist_ok=True)
    for name, source in [("emulator", CACHE / "emulator/emulator"), ("platform-tools", CACHE / "platform-tools/platform-tools")]:
        link = sdk / name
        if not link.exists():
            link.symlink_to(source, target_is_directory=True)


if __name__ == "__main__":
    main()
