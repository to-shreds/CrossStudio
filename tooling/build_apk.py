#!/usr/bin/env python3
"""Build the native Android app with pinned tools, without a Gradle install.

The signing key lives in the ignored .signing directory. Preserve it separately
for updates. Never put the key or its password in source-control archives.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import sys
import zipfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
CACHE = ROOT / ".build-tools"
BUILD = ROOT / "build" / "android"
APP = ROOT / "android" / "app" / "src" / "main"


def run(args):
    subprocess.run([str(x) for x in args], cwd=ROOT, check=True)


def require_tools():
    required = [CACHE / "platform/android-36/android.jar",
                CACHE / "build-tools/android-16/aapt2",
                CACHE / "javet-android/classes.jar",
                CACHE / "ecj-3.40.0.jar"]
    if not all(x.exists() for x in required):
        run([sys.executable, ROOT / "tooling/bootstrap.py"])


def make_signing_key():
    folder = Path(os.environ.get("CROSSWORD_SIGNING_DIR", ROOT / ".signing"))
    folder.mkdir(parents=True, exist_ok=True, mode=0o700)
    key = folder / "crossword-studio.p12"
    password = folder / "password.txt"
    if key.exists() and not password.exists():
        raise RuntimeError("Signing key exists but its password file is missing")
    if not key.exists():
        if not password.exists():
            password.write_text(secrets.token_urlsafe(32) + "\n")
            password.chmod(0o600)
        run(["keytool", "-genkeypair", "-noprompt", "-keystore", key,
             "-storetype", "PKCS12", "-storepass:file", password,
             "-alias", "crossword-studio", "-keyalg", "RSA", "-keysize", "3072",
             "-validity", "10000", "-dname", "CN=Crossword Studio, O=Personal Projects, C=US"])
        key.chmod(0o600)
    return key, password


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--abis", default="arm64-v8a,x86_64")
    parser.add_argument("--output", default=None)
    parser.add_argument("--app", default=None, help="Alternate native source root for the runtime smoke test")
    args = parser.parse_args()
    abis = args.abis.split(",")
    if not abis or any(x not in ("arm64-v8a", "x86_64", "armeabi-v7a", "x86") for x in abis):
        parser.error("Unsupported ABI")
    require_tools()
    app = Path(args.app).resolve() if args.app else APP
    manifest = app / "AndroidManifest.xml"
    if not manifest.exists():
        raise RuntimeError("Create android/app/src/main/AndroidManifest.xml first")
    android_ns = "{http://schemas.android.com/apk/res/android}"
    m = ET.parse(manifest).getroot()
    sdk = m.find("uses-sdk")
    minimum = int(sdk.get(android_ns + "minSdkVersion", "29")) if sdk is not None else 29
    version = m.get(android_ns + "versionName", "0.1.0")
    if minimum < 29:
        raise RuntimeError("This V8 runtime requires Android 10 / API 29 or newer")
    output = Path(args.output).resolve() if args.output else ROOT / "dist" / ("Crossword-Studio-" + version + ".apk")
    output.parent.mkdir(parents=True, exist_ok=True)
    if BUILD.exists():
        shutil.rmtree(BUILD)
    for part in ("classes", "generated", "dex"):
        (BUILD / part).mkdir(parents=True, exist_ok=True)
    bt = CACHE / "build-tools/android-16"
    android = CACHE / "platform/android-36/android.jar"
    runtime = CACHE / "javet-android/classes.jar"
    resources = BUILD / "resources.zip"
    resdir = app / "res"
    link = [bt / "aapt2", "link", "-o", BUILD / "resources.ap_", "-I", android,
            "--manifest", manifest, "--java", BUILD / "generated", "--auto-add-overlay"]
    if resdir.exists() and any(x.is_file() for x in resdir.rglob("*")):
        run([bt / "aapt2", "compile", "--dir", resdir, "-o", resources])
        link.append(resources)
    assets = app / "assets"
    if assets.exists():
        link.extend(["-A", assets])
    run(link)
    sources = sorted((app / "java").rglob("*.java")) + sorted((BUILD / "generated").rglob("*.java"))
    if not sources:
        raise RuntimeError("No Java source files")
    run(["java", "-jar", CACHE / "ecj-3.40.0.jar", "-8", "-encoding", "UTF-8",
         "-warn:-unused", "-bootclasspath", str(android) + os.pathsep + str(bt / "core-lambda-stubs.jar"),
         "-cp", runtime, "-d", BUILD / "classes", *sources])
    classes = BUILD / "classes.jar"
    with zipfile.ZipFile(classes, "w", compression=zipfile.ZIP_DEFLATED) as z:
        for p in sorted((BUILD / "classes").rglob("*.class")):
            z.write(p, p.relative_to(BUILD / "classes").as_posix())
    run(["java", "-cp", bt / "lib/d8.jar", "com.android.tools.r8.D8",
         "--release", "--min-api", str(minimum), "--lib", android,
         "--output", BUILD / "dex", classes, runtime])
    unsigned = BUILD / "unsigned.apk"
    shutil.copyfile(BUILD / "resources.ap_", unsigned)
    with zipfile.ZipFile(unsigned, "a", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as z:
        for p in sorted((BUILD / "dex").glob("classes*.dex")):
            z.write(p, p.name)
        for p in sorted((ROOT / "tooling/licenses").glob("*.txt")):
            z.write(p, "assets/licenses/runtime/" + p.name)
        for abi in abis:
            for p in sorted((CACHE / "javet-android/jni" / abi).glob("*.so")):
                z.write(p, "lib/" + abi + "/" + p.name)
    aligned = BUILD / "aligned.apk"
    run([bt / "zipalign", "-f", "-P", "16", "4", unsigned, aligned])
    key, password = make_signing_key()
    temporary_output = BUILD / "signed.apk"
    run(["java", "-jar", bt / "lib/apksigner.jar", "sign", "--ks", key,
         "--ks-key-alias", "crossword-studio", "--ks-pass", "file:" + str(password),
         "--out", temporary_output, aligned])
    run(["java", "-jar", bt / "lib/apksigner.jar", "verify", "--verbose", "--print-certs", temporary_output])
    run([bt / "zipalign", "-c", "-P", "16", "4", temporary_output])
    shutil.copy2(temporary_output, output)
    result = {"apk": str(output), "sha256": hashlib.sha256(output.read_bytes()).hexdigest(),
              "bytes": output.stat().st_size, "version": version, "minSdk": minimum,
              "abis": abis, "javet": "6.0.4", "compiler": "ECJ 3.40.0",
              "androidBuildTools": "36.0.0", "compileSdk": 36}
    (output.parent / (output.stem + "-build.json")).write_text(json.dumps(result, indent=2) + "\n")
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()
