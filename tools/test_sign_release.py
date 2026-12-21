import os
import unittest
from unittest.mock import patch

import sign_release as release


class ProductionSigning(unittest.TestCase):
    def test_both_version_fields_must_increase(self):
        release.check_increase("1.0.24", 54, "1.0.23", 53)
        release.check_increase("1.0.30", 60, "1.0.24", 54)
        for name, code in [("1.0.24", 55), ("1.0.23", 55), ("1.0.25", 54),
                           ("1.0.25", 53), ("1.0.025", 55), ("1.0.25-rc", 55)]:
            with self.assertRaises(ValueError):
                release.check_increase(name, code, "1.0.24", 54)

    @patch.dict(os.environ, {"CI": "true"})
    @patch("sign_release.subprocess.run")
    def test_ci_cannot_query_keychain(self, run):
        with self.assertRaisesRegex(ValueError, "local release Mac"):
            release.sign(None, None, None, None)
        run.assert_not_called()
