#!/usr/bin/env python3
"""Download pinned public build dependencies into the ignored local cache."""
from pathlib import Path
import concurrent.futures, hashlib, json, os, shutil, stat, time, urllib.error, urllib.request, zipfile
ROOT = Path(__file__).resolve().parents[1]
CACHE = ROOT / ".build-tools"
CACHE.mkdir(exist_ok=True)
LOCK_PATH = ROOT / "tooling/dependency-lock.json"
LOCK = json.loads(LOCK_PATH.read_text()) if LOCK_PATH.exists() else {}
ARTIFACTS = {
    "build-tools_r36_linux.zip": ("https://dl.google.com/android/repository/build-tools_r36_linux.zip", "b0b6376977657e8ad9b969bacf4093601da2c6fb"),
    "platform-36_r02.zip": ("https://dl.google.com/android/repository/platform-36_r02.zip", "2c1a80dd4d9f7d0e6dd336ec603d9b5c55a6f576"),
    "platform-tools_r37.0.3-linux.zip": ("https://dl.google.com/android/repository/platform-tools_r37.0.3-linux.zip", "e1579b288a7ae4e9bc28dedec6a154d78b3c04ed"),
    "ecj-3.40.0.jar": ("https://repo.maven.apache.org/maven2/org/eclipse/jdt/ecj/3.40.0/ecj-3.40.0.jar", None),
    "javet-6.0.4.jar": ("https://repo.maven.apache.org/maven2/com/caoccao/javet/javet/6.0.4/javet-6.0.4.jar", None),
    "javet-v8-android-6.0.4.aar": ("https://repo.maven.apache.org/maven2/com/caoccao/javet/javet-v8-android/6.0.4/javet-v8-android-6.0.4.aar", None),
    "javet-v8-linux-x86_64-6.0.4.jar": ("https://repo.maven.apache.org/maven2/com/caoccao/javet/javet-v8-linux-x86_64/6.0.4/javet-v8-linux-x86_64-6.0.4.jar", None),
    "javet-6.0.4-sources.jar": ("https://repo.maven.apache.org/maven2/com/caoccao/javet/javet/6.0.4/javet-6.0.4-sources.jar", None),
}
def opened(url, timeout):
    """urlopen, tried again after a pause when the server is busy (HTTP 429 or 5xx) or the connection fails."""
    for wait in (5, 20, 60, None):
        try:
            return urllib.request.urlopen(url, timeout=timeout)
        except urllib.error.HTTPError as error:
            if wait is None or not (error.code == 429 or error.code >= 500):
                raise
            asked = (error.headers.get("Retry-After") or "").strip()
            wait = min(max(wait, int(asked)), 120) if asked.isdigit() else wait
        except (urllib.error.URLError, TimeoutError):
            if wait is None:
                raise
        print("Retrying " + url.rsplit("/", 1)[-1] + " in " + str(wait) + " s", flush=True)
        time.sleep(wait)
def fetch(item):
    name, (url, expected) = item
    dest = CACHE / name
    pinned = LOCK.get(name, {})
    expected = pinned.get("sha1", expected)
    if expected is None:
        expected = opened(url + ".sha1", 60).read().decode().strip().split()[0]
    if not dest.exists() or hashlib.sha1(dest.read_bytes()).hexdigest() != expected:
        print("Downloading " + name, flush=True)
        temp = dest.with_suffix(dest.suffix + ".part")
        with opened(url, 120) as response, open(temp, "wb") as out:
            shutil.copyfileobj(response, out)
        if hashlib.sha1(temp.read_bytes()).hexdigest() != expected:
            raise RuntimeError("Checksum mismatch: " + name)
        temp.replace(dest)
    if pinned.get("sha256") and hashlib.sha256(dest.read_bytes()).hexdigest() != pinned["sha256"]:
        raise RuntimeError("Pinned SHA-256 mismatch: " + name)
    return name, {"url":url,"sha1":expected,"sha256":hashlib.sha256(dest.read_bytes()).hexdigest(),"bytes":dest.stat().st_size}
def unpack(name, target):
    dest=CACHE/target
    marker=dest/".extracted"
    if marker.exists():return
    dest.mkdir(exist_ok=True)
    with zipfile.ZipFile(CACHE/name) as z:
        for member in z.infolist():
            member_path=(dest/member.filename).resolve()
            if dest.resolve() not in member_path.parents and member_path!=dest.resolve():raise RuntimeError("Unsafe archive")
            z.extract(member,dest)
            mode=member.external_attr>>16
            if mode and member_path.is_file():member_path.chmod(mode)
    marker.touch()
if __name__ == "__main__":
    with concurrent.futures.ThreadPoolExecutor(max_workers=5) as pool:
        manifest=dict(pool.map(fetch,ARTIFACTS.items()))
    (CACHE/"checksums.json").write_text(json.dumps(manifest,indent=2)+"\n")
    unpack("build-tools_r36_linux.zip","build-tools")
    unpack("platform-36_r02.zip","platform")
    unpack("platform-tools_r37.0.3-linux.zip","platform-tools")
    unpack("javet-v8-android-6.0.4.aar","javet-android")
    unpack("javet-v8-linux-x86_64-6.0.4.jar","javet-host")
    print("Toolchain ready: " + str(CACHE))
