"""Offline checks for MSRITian APKs. Uses only public Android SDK tools and Python 3.11+."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
from zipfile import BadZipFile, ZIP_DEFLATED, ZipFile

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = "dev.acadence.sessioncheck"
DEBUG = PACKAGE + ".debug"
# Public SHA-256 fingerprint. Never infer the trusted signer from a candidate APK.
PRODUCTION_CERT = "ccc886e90ca9daf988bb270e5bf894bbe2a1ea34dea8dc3f7afe32a3cad8dffb"
FIRST_PRODUCTION_CODE = 54
FIXTURES = ("assets/synthetic/", "assets/sync_demo/")
SCRIPTS = {"parse.js": "main", "bridge.js": "main", "manifest.json": "release"}


def run_tool(tool, *args):
    binary = Path(os.environ["ANDROID_HOME"]) / "build-tools/36.0.0" / tool
    return subprocess.run([binary, *args], text=True, capture_output=True)


def sdk(tool, *args):
    result = run_tool(tool, *args)
    if result.returncode:
        raise ValueError(f"{tool} failed: {result.stderr.strip()[-500:]}")
    return result.stdout


def check_metadata(badging, manifest, tag, previous_code):
    issues = []
    package = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging, re.M)
    if not package or package[1] != PACKAGE:
        issues.append("Wrong package ID")
    if not package or not re.fullmatch(r"(?:0|[1-9]\d*)(?:\.(?:0|[1-9]\d*)){2}", package[3]) or (tag and tag != "v" + package[3]):
        issues.append("Version name does not match the release tag")
    if not package or int(package[2]) < FIRST_PRODUCTION_CODE or int(package[2]) <= previous_code:
        issues.append("Version code must increase")
    if "application-debuggable" in badging or re.search(r'android:testOnly\([^)]*\)=\(type 0x12\)0xffffffff', manifest):
        issues.append("Debuggable or test-only application")
    if "native-code: 'arm64-v8a'" not in badging.splitlines():
        issues.append("Expected ARM64 only")
    if f'"{PACKAGE}.updates"' not in manifest or "dev.msritian.DemoShareActivity" in manifest or "dev.msritian.portal.SyncService" in manifest:
        issues.append("Incorrect update authority or debug components in release")
    return issues


def check_unsigned(apk, info):
    issues = []
    metadata = json.loads(apk.with_name("output-metadata.json").read_text())
    element, = metadata["elements"]
    if (metadata["variantName"] != "release" or metadata["applicationId"] != PACKAGE or
            element["outputFile"] != apk.name or not apk.name.endswith("-unsigned.apk") or
            f"versionCode='{element['versionCode']}' versionName='{element['versionName']}'" not in info):
        issues.append("APK does not match the unsigned Gradle release metadata")
    signature = run_tool("apksigner", "verify", apk)
    if signature.returncode != 1 or "Missing META-INF/MANIFEST.MF" not in signature.stderr:
        issues.append("Expected an unsigned Gradle build with no APK signature")
    return issues


def check_assets(apk, expected):
    issues = []
    names = apk.namelist()
    if len(set(names)) != len(names):
        issues.append("Duplicate paths in APK")
    for prefix in FIXTURES:
        if any(name.startswith(prefix) for name in names):
            issues.append(f"Test fixtures in {prefix}")
    for name, contents in expected.items():
        if name not in names or apk.read(name) != contents:
            issues.append(f"Missing or changed portal asset {name}")
    libraries = [entry for entry in apk.infolist() if entry.filename.endswith(".so") and entry.filename.startswith("lib/")]
    if not libraries or any(not entry.filename.startswith("lib/arm64-v8a/") or
                            entry.compress_type != ZIP_DEFLATED for entry in libraries):
        issues.append("Expected compressed ARM64 libraries (-PcompactApk=true)")
    return issues


def check_identity(certs, digest, expected_digest):
    issues = []
    if certs != [PRODUCTION_CERT]:
        issues.append("Expected exactly the MSRITian production certificate. Debug and unknown signers are rejected")
    if digest != expected_digest:
        issues.append("SHA-256 mismatch")
    return issues


def check_debug(debug, tests):
    issues = []
    info = sdk("aapt", "dump", "badging", debug)
    xml = sdk("aapt", "dump", "xmltree", debug, "AndroidManifest.xml")
    test_xml = sdk("aapt", "dump", "xmltree", tests, "AndroidManifest.xml")
    if f"package: name='{DEBUG}'" not in info or "application-debuggable" not in info:
        issues.append("Debug build must be debuggable and isolated")
    if f'"{DEBUG}.updates"' not in xml or f'"{PACKAGE}.updates"' in xml:
        issues.append("Debug update provider is not isolated")
    if not re.search(r'android:targetPackage\([^)]*\)="' + re.escape(DEBUG) + '"', test_xml):
        issues.append("Instrumentation targets the wrong package")
    with ZipFile(tests) as archive:
        for prefix in FIXTURES:
            source = ROOT / "app/src/androidTest" / prefix
            required = {prefix + f.relative_to(source).as_posix() for f in source.rglob("*") if f.is_file()}
            if not required or not required.issubset(archive.namelist()):
                issues.append(f"Incomplete test assets in {prefix}")
    return issues


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--unsigned", action="store_true", help="CI packaging only, never authorizes distribution")
    parser.add_argument("--tag")
    parser.add_argument("--previous-code", type=int)
    parser.add_argument("--sha256")
    parser.add_argument("--debug-apk", type=Path)
    parser.add_argument("--test-apk", type=Path)
    args = parser.parse_args()
    if bool(args.debug_apk) != bool(args.test_apk):
        parser.error("Supply both --debug-apk and --test-apk")
    if not args.unsigned and not (args.tag and args.previous_code is not None and args.sha256):
        parser.error("Signed verification requires --tag, --previous-code and --sha256")
    if args.sha256 and not re.fullmatch(r"[0-9a-f]{64}", args.sha256):
        parser.error("Expected 64 lowercase SHA-256 hex digits")
    if args.unsigned and args.sha256:
        parser.error("Use signed verification for a published digest")
    if args.previous_code is not None and args.previous_code < 1:
        parser.error("Expected a positive previous version code")
    apk = args.apk
    with apk.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    info = sdk("aapt", "dump", "badging", apk)
    xml = sdk("aapt", "dump", "xmltree", apk, "AndroidManifest.xml")
    print(info.splitlines()[0])
    print(f"{apk.stat().st_size} bytes, SHA-256 {digest}")
    issues = check_metadata(info, xml, args.tag, args.previous_code or 0)
    sdk("zipalign", "-c", "-P", "16", "4", apk)
    expected = {"assets/extension/" + name: (ROOT / "app/src" / variant / "assets/extension" / name).read_bytes()
                for name, variant in SCRIPTS.items()}
    with ZipFile(apk) as archive:
        issues += check_assets(archive, expected)
    if args.unsigned:
        issues += check_unsigned(apk, info)
        print("Unsigned packaging only. No publication approval.")
    else:
        output = sdk("apksigner", "verify", "--print-certs", apk)
        certs = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]{64})$", output, re.M)
        print("Signer SHA-256", certs)
        issues += check_identity(certs, digest, args.sha256)
        if apk.name != f"MSRITian-{args.tag}.apk":
            issues.append("Filename does not match GitHub update contract")
    if args.debug_apk:
        issues += check_debug(args.debug_apk, args.test_apk)
    for issue in issues:
        print("FAIL", issue, file=sys.stderr)
    return int(bool(issues))


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (BadZipFile, OSError, ValueError, KeyError) as error:
        sys.exit(f"Verification failed: {error}")
