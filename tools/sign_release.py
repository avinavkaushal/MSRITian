"""Local macOS production signing. Run only on a trusted release checkout."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory

import verify_apk as verify

ROOT = verify.ROOT
STORE = Path.home() / "Library/Application Support/MSRITian/Signing/production.p12"
SERVICE = "MSRITian Android Production"
RECOVERY_SERVICE = "MSRITian Android Recovery"
UNSIGNED = ROOT / "app/build/outputs/apk/release/app-release-unsigned.apk"


def version(value):
    if not re.fullmatch(r"(?:0|[1-9][0-9]*)(?:\.(?:0|[1-9][0-9]*)){2}", value):
        raise ValueError("Expected a stable three-part version")
    return tuple(map(int, value.split(".")))


def check_increase(current, code, previous, previous_code):
    if previous_code < verify.FIRST_PRODUCTION_CODE - 1 or version(previous) < (1, 0, 23):
        raise ValueError("Previous release predates the signing migration baseline")
    if code <= previous_code or version(current) <= version(previous):
        raise ValueError("Increase both versionName and versionCode before signing")


def sign(source, destination, store, service):
    if sys.platform != "darwin" or os.environ.get("CI") or os.environ.get("GITHUB_ACTIONS"):
        raise ValueError("Only sign on the local release Mac")
    if not store.is_file() or store.is_symlink() or store.stat().st_mode & 0o077:
        raise ValueError("Missing or insufficiently protected signing file")
    if store.resolve().is_relative_to(ROOT) or store.stat().st_uid != os.getuid():
        raise ValueError("Use a private, owner-controlled keystore outside the repository")
    if destination.exists():
        raise ValueError("Refusing to replace an existing signed file")

    # No passwords in command arguments, environment variables, Gradle, logs or files.
    result = subprocess.run(
        ["/usr/bin/security", "find-generic-password", "-a", verify.PACKAGE, "-s", service, "-w"],
        capture_output=True, check=True,
    )
    password = result.stdout.rstrip(b"\n")
    if not password or b"\n" in password:
        raise ValueError("Invalid Keychain item")
    jdk = Path("/Applications/Android Studio.app/Contents/jbr/Contents/Home")
    signer = Path.home() / "Library/Android/sdk/build-tools/36.0.0/apksigner"
    env = {"PATH": "/usr/bin:/bin", "HOME": str(Path.home()), "JAVA_HOME": str(jdk)}
    cert = subprocess.run(
        [jdk / "bin/keytool", "-exportcert", "-keystore", store, "-storetype", "PKCS12",
         "-alias", "msritian"], input=password + b"\n", capture_output=True, check=True, env=env,
    ).stdout
    if hashlib.sha256(cert).hexdigest() != verify.PRODUCTION_CERT:
        raise ValueError("Refusing to sign with a different certificate")
    subprocess.run(
        [signer, "sign", "--ks", store, "--ks-type", "PKCS12", "--ks-key-alias", "msritian",
         "--ks-pass", "stdin", "--key-pass", "stdin", "--v4-signing-enabled", "false",
         "--out", destination, source],
        input=(password + b"\n") * 2, capture_output=True, check=True, env=env,
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--previous-version", required=True)
    parser.add_argument("--previous-code", type=int, required=True)
    parser.add_argument("--check-recovery", type=Path, help="Test a backup and discard the resulting APK")
    args = parser.parse_args()
    os.umask(0o077)
    element, = json.loads(UNSIGNED.with_name("output-metadata.json").read_text())["elements"]
    name = element["versionName"]
    check_increase(name, element["versionCode"], args.previous_version, args.previous_code)
    common = ["--tag", "v" + name, "--previous-code", str(args.previous_code)]
    verifier = [sys.executable, str(ROOT / "tools/verify_apk.py")]
    subprocess.run([*verifier, UNSIGNED, "--unsigned", *common], check=True)
    output = ROOT / "app/build/verified" / name
    if not args.check_recovery and output.exists():
        raise ValueError("Version already archived. Preserve it and increment the release version.")
    with TemporaryDirectory() as tmp:
        candidate = Path(tmp) / f"MSRITian-v{name}.apk"
        if args.check_recovery:
            sign(UNSIGNED, candidate, args.check_recovery, RECOVERY_SERVICE)
        else:
            sign(UNSIGNED, candidate, STORE, SERVICE)
        with candidate.open("rb") as stream:
            digest = hashlib.file_digest(stream, "sha256").hexdigest()
        subprocess.run([*verifier, candidate, *common, "--sha256", digest], check=True)
        if args.check_recovery:
            print("Recovery signing and production certificate verification passed.")
            return
        output.mkdir(parents=True, exist_ok=False)
        final = output / candidate.name
        with final.open("xb") as dst, candidate.open("rb") as src:
            shutil.copyfileobj(src, dst)
        final.with_suffix(".apk.sha256").write_text(f"{digest}  {candidate.name}\n")
        print("Verified production APK:", final)


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, KeyError, subprocess.CalledProcessError) as error:
        sys.exit(f"Release signing stopped: {error}")
