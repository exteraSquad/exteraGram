import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile


SCRIPT = Path(__file__).resolve().parents[1] / "apkdiff.py"


class ApkDiffTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)

    def apk(self, name, payload, signature=b"sign"):
        path = self.root / name
        with ZipFile(path, "w") as archive:
            archive.writestr("classes.dex", payload)
            archive.writestr("META-INF/CERT.RSA", signature)
        return path

    def run_cli(self, *args):
        return subprocess.run([sys.executable, str(SCRIPT), *map(str, args)],
                              capture_output=True, text=True, check=False)

    def assert_same(self, result):
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("APKs are the same!", result.stdout)

    def assert_failed(self, result):
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertNotIn("APKs are the same!", result.stdout)

    def test_equal_archives(self):
        self.assert_same(self.run_cli(self.apk("a.apk", b"a"), self.apk("b.apk", b"a")))

    def test_different_archives(self):
        result = self.run_cli(self.apk("a.apk", b"a"), self.apk("b.apk", b"b"))
        self.assert_failed(result)
        self.assertIn("APKs are different!", result.stdout)

    def test_same_missing_path(self):
        missing = self.root / "missing.apk"
        self.assert_failed(self.run_cli(missing, missing))

    def test_same_invalid_archive(self):
        invalid = self.root / "invalid.apk"
        invalid.write_bytes(b"not a ZIP archive")
        self.assert_failed(self.run_cli(invalid, invalid))

    def test_same_valid_path(self):
        archive = self.apk("a.apk", b"a")
        self.assert_same(self.run_cli(archive, archive))

    def test_signature_metadata_is_ignored(self):
        self.assert_same(self.run_cli(self.apk("a.apk", b"a", b"one"),
                                      self.apk("b.apk", b"a", b"two")))

    def test_same_archive_with_corrupted_entry(self):
        payload = b"apkdiff unique payload"
        archive = self.apk("corrupt.apk", payload)
        content = archive.read_bytes()
        self.assertEqual(content.count(payload), 1)
        archive.write_bytes(content.replace(payload, b"x" * len(payload)))
        self.assert_failed(self.run_cli(archive, archive))

    def test_usage(self):
        result = self.run_cli()
        self.assert_failed(result)
        self.assertIn("Usage:", result.stdout)
