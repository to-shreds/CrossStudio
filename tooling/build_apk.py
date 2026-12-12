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


RELEASE_PACKAGE = "com.jon.crosswordstudio"
RELEASE_CERT = "00f0f8a7bf6de5ba574c63bfa6d728ded0c9e4dcb0fab5cb3a2869f79222ac90"


def release_identity():
    folder = Path(os.environ.get("CROSSWORD_SIGNING_DIR", ROOT / ".signing"))
    key, password = folder / "crossword-studio.p12", folder / "password.txt"
    if not key.is_file() or not password.is_file():
        raise ValueError("Restore the original private signing backup for a release build. See tooling/README.md.")
    der = subprocess.check_output(["keytool", "-exportcert", "-alias", "crossword-studio",
                                   "-keystore", key, "-storepass:file", password])
    if hashlib.sha256(der).hexdigest() != RELEASE_CERT:
        raise ValueError("The certificate differs from the original CrossStudio signer.")
    return key, password, "crossword-studio"


def emulator_identity():
    folder = CACHE / "emulator-identity"
    folder.mkdir(exist_ok=True, mode=0o700)
    key, password = folder / "test.p12", folder / "test.pass"
    if not key.is_file():
        password.write_text(secrets.token_urlsafe(32) + "\n")
        password.chmod(0o600)
        run(["keytool", "-genkeypair", "-noprompt", "-keystore", key, "-storetype", "PKCS12",
             "-storepass:file", password, "-alias", "emulator-test", "-keyalg", "RSA",
             "-keysize", "2048", "-validity", "365", "-dname", "CN=CrossStudio Emulator Test"])
    return key, password, "emulator-test"


def side_by_side_identity():
    """A local key for the side-by-side QA package only; never the release identity, never committed."""
    folder = CACHE / "side-by-side-identity"
    folder.mkdir(exist_ok=True, mode=0o700)
    key, password = folder / "qa.p12", folder / "qa.pass"
    if not key.is_file():
        password.write_text(secrets.token_urlsafe(32) + "\n")
        password.chmod(0o600)
        run(["keytool", "-genkeypair", "-noprompt", "-keystore", key, "-storetype", "PKCS12",
             "-storepass:file", password, "-alias", "side-by-side", "-keyalg", "RSA",
             "-keysize", "3072", "-validity", "3650", "-dname", "CN=Crossword Studio QA"])
    return key, password, "side-by-side"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--abis", default="arm64-v8a,x86_64")
    parser.add_argument("--output", default=None)
    parser.add_argument("--app", default=None, help="Alternate native source root for the runtime smoke test")
    parser.add_argument("--emulator-test", action="store_true", help="Install under a separate test application ID")
    parser.add_argument("--unsigned", action="store_true", help="Compile an aligned, unsigned production APK")
    parser.add_argument("--side-by-side", action="store_true",
                        help="A QA copy for a phone: installs beside the regular app (own ID, labels and storage), not debuggable, local QA key")
    args = parser.parse_args()
    if sum((args.emulator_test, args.unsigned, args.side_by_side)) > 1:
        parser.error("Choose one build type")
    identity = (None if args.unsigned else emulator_identity() if args.emulator_test
                else side_by_side_identity() if args.side_by_side else release_identity())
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
    package = m.get("package")
    if not (args.emulator_test or args.side_by_side) and package != RELEASE_PACKAGE:
        parser.error("Production output requires the original application ID")
    suffix = "-emulator-test" if args.emulator_test else "-side-by-side" if args.side_by_side else "-unsigned" if args.unsigned else ""
    output = Path(args.output).resolve() if args.output else ROOT / "dist" / ("Crossword-Studio-" + version + suffix + ".apk")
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
    if args.emulator_test or args.side_by_side:
        package += ".qa" if args.emulator_test else ".qa.studio2"
        application = m.find("application")
        if args.emulator_test:
            # Give only the isolated emulator build access to run-as for state assertions.
            application.set(android_ns + "debuggable", "true")
        else:
            # Distinct launcher names beside the regular app's "Crossword Studio" and "Crossword Studio Classic".
            application.set(android_ns + "label", "Studio 2.0 QA")
            for activity in application.findall("activity"):
                if activity.get(android_ns + "label") == "Crossword Studio Classic":
                    activity.set(android_ns + "label", "Studio 2.0 QA Classic")
        # Task affinities are global names: keep this copy's tasks apart from the regular app's.
        for activity in application.findall("activity"):
            affinity = activity.get(android_ns + "taskAffinity")
            if affinity and affinity.startswith(RELEASE_PACKAGE + "."):
                activity.set(android_ns + "taskAffinity", package + affinity[len(RELEASE_PACKAGE):])
        manifest = BUILD / "test-manifest.xml"
        ET.ElementTree(m).write(manifest, encoding="utf-8", xml_declaration=True)
        link[link.index("--manifest") + 1] = manifest
        link.extend(["--rename-manifest-package", package])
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
            libs = sorted((CACHE / "javet-android/jni" / abi).glob("*.so"))
            if not libs:
                raise RuntimeError("Missing native V8 library for " + abi)
            for p in libs:
                z.write(p, "lib/" + abi + "/" + p.name)
    aligned = BUILD / "aligned.apk"
    run([bt / "zipalign", "-f", "-P", "16", "4", unsigned, aligned])
    packaged = aligned
    cert = None
    if identity:
        key, password, alias = identity
        packaged = BUILD / "signed.apk"
        signer = ["java", "-jar", bt / "lib/apksigner.jar"]
        run([*signer, "sign", "--ks", key, "--ks-key-alias", alias, "--ks-pass",
             "file:" + str(password), "--out", packaged, aligned])
        verification = subprocess.check_output([*signer, "verify", "--print-certs", packaged], text=True)
        cert = next(line.split(": ", 1)[1] for line in verification.splitlines()
                    if line.startswith("Signer #1 certificate SHA-256 digest: "))
        if args.side_by_side and cert == RELEASE_CERT:
            raise RuntimeError("The side-by-side copy must not carry the release signature")
        if not (args.emulator_test or args.side_by_side) and cert != RELEASE_CERT:
            raise RuntimeError("Signed APK certificate mismatch")
    run([bt / "zipalign", "-c", "-P", "16", "4", packaged])
    info = subprocess.check_output([bt / "aapt2", "dump", "badging", packaged], text=True).splitlines()[0]
    if "name='" + package + "'" not in info or "versionCode='" + m.get(android_ns + "versionCode") + "'" not in info:
        raise RuntimeError("Packaged application identity or version mismatch")
    pending = output.with_suffix(".apk.pending")
    shutil.copyfile(packaged, pending)
    pending.replace(output)
    result = {"apk": str(output), "sha256": hashlib.sha256(output.read_bytes()).hexdigest(),
              "package": package, "versionCode": int(m.get(android_ns + "versionCode")),
              "certificateSha256": cert, "buildType": suffix.lstrip("-") or "release",
              "bytes": output.stat().st_size, "version": version, "minSdk": minimum,
              "abis": abis, "javet": "6.0.4", "compiler": "ECJ 3.40.0",
              "androidBuildTools": "36.0.0", "compileSdk": 36}
    (output.parent / (output.stem + "-build.json")).write_text(json.dumps(result, indent=2) + "\n")
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()
