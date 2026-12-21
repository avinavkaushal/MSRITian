from io import BytesIO
from pathlib import Path
from subprocess import CompletedProcess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from zipfile import ZIP_DEFLATED, ZIP_STORED, ZipFile

import verify_apk as verify


INFO = """package: name='dev.acadence.sessioncheck' versionCode='54' versionName='1.0.24'
native-code: 'arm64-v8a'"""
MANIFEST = 'android:authorities="dev.acadence.sessioncheck.updates"'
ASSETS = {"assets/extension/" + name: b"fixture" for name in verify.SCRIPTS}


class ReleaseChecks(unittest.TestCase):
    @patch("verify_apk.run_tool")
    def test_unsigned_job_rejects_renamed_signed_outputs_and_wrong_metadata(self, tool):
        with TemporaryDirectory() as directory:
            apk = Path(directory) / "app-release-unsigned.apk"
            apk.with_name("output-metadata.json").write_text("""
                {"applicationId":"dev.acadence.sessioncheck","variantName":"release",
                 "elements":[{"versionCode":54,"versionName":"1.0.24","outputFile":"app-release-unsigned.apk"}]}
            """)
            tool.return_value = CompletedProcess([], 1, stderr="ERROR: Missing META-INF/MANIFEST.MF")
            self.assertEqual([], verify.check_unsigned(apk, INFO))
            self.assertTrue(verify.check_unsigned(apk, INFO.replace("54", "53")))
            tool.return_value = CompletedProcess([], 0)
            self.assertTrue(verify.check_unsigned(apk, INFO))

    def test_package_version_and_flags(self):
        def check(info=INFO, manifest=MANIFEST, tag="v1.0.24", previous=53):
            return verify.check_metadata(info, manifest, tag, previous)

        self.assertEqual([], check())
        self.assertTrue(check(INFO.replace(verify.PACKAGE, verify.DEBUG)))
        self.assertTrue(check(tag="v1.0.25"))
        self.assertTrue(check(previous=54))
        self.assertTrue(check(previous=55))
        self.assertTrue(check(INFO.replace("54", "53"), previous=52))
        self.assertTrue(check(INFO.replace("1.0.24", "1.0.024"), tag="v1.0.024"))
        self.assertTrue(check(INFO + "\napplication-debuggable"))
        self.assertTrue(check(INFO.replace("arm64-v8a", "x86")))
        self.assertTrue(check(manifest=MANIFEST.replace(".updates", ".debug.updates")))
        self.assertTrue(check(manifest=MANIFEST + "dev.msritian.portal.SyncService"))

    def test_signer_and_digest_fail_independently(self):
        legacy = "08d91a5f0ab6c29eb5d5b3ba5c68548c522d53c27e3d22b6e486256b615b4bef"
        self.assertEqual([], verify.check_identity([verify.PRODUCTION_CERT], "a", "a"))
        for certs in ([], [legacy], ["f" * 64], [verify.PRODUCTION_CERT, legacy]):
            self.assertIn("production certificate", verify.check_identity(certs, "a", "a")[0])
        self.assertIn("SHA-256 mismatch", verify.check_identity([verify.PRODUCTION_CERT], "a", "b"))

    def test_contents(self):
        def check(contents, compression=ZIP_DEFLATED):
            buffer = BytesIO()
            with ZipFile(buffer, "w", compression) as archive:
                archive.writestr("lib/arm64-v8a/example.so", b"fixture")
                for file, value in contents.items():
                    archive.writestr(file, value)
            with ZipFile(buffer) as archive:
                return verify.check_assets(archive, ASSETS)

        self.assertEqual([], check(ASSETS))
        self.assertTrue(check(ASSETS, ZIP_STORED))
        for prefix in verify.FIXTURES:
            self.assertTrue(check({**ASSETS, prefix + "example.html": b"fixture"}))
        for name in ASSETS:
            self.assertTrue(check({k: v for k, v in ASSETS.items() if k != name}))
            self.assertTrue(check({**ASSETS, name: b"wrong"}))
