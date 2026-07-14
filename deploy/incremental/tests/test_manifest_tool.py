from __future__ import print_function

import io
import os
import shutil
import sys
import tarfile
import tempfile
import unittest

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, ROOT)

import manifest_tool


class ManifestToolTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.mkdtemp(prefix="crm-manifest-")

    def tearDown(self):
        shutil.rmtree(self.tmp)

    def test_nested_field_and_state_round_trip(self):
        path = os.path.join(self.tmp, "manifest.json")
        manifest_tool.write_json(path, {"database": {"schemaSha256": "abc"}})
        self.assertEqual("abc", manifest_tool.get_field(path, "database.schemaSha256"))

        manifest_tool.write_state(
            path,
            "20260715-01",
            "f" * 64,
            "a" * 64,
            "b" * 64,
            "2026-07-15T18:30:00+08:00",
        )
        self.assertEqual("20260715-01", manifest_tool.get_field(path, "patchVersion"))
        self.assertEqual("a" * 64, manifest_tool.get_field(path, "database.schemaSha256"))

    def test_python2_byte_json_is_converted_before_unicode_write(self):
        self.assertEqual(u'{"ok": true}', manifest_tool.ensure_text(b'{"ok": true}'))

    def test_python2_unicode_command_output_is_utf8_bytes(self):
        value = u"\u5ba2\u6237\u670d\u52a1"
        self.assertEqual(value.encode("utf-8"), manifest_tool.command_output(value, python2=True))
        self.assertEqual(value, manifest_tool.command_output(value, python2=False))

    def test_safe_archive_is_accepted(self):
        archive = os.path.join(self.tmp, "safe.tar.gz")
        payload = os.path.join(self.tmp, "manifest.json")
        with io.open(payload, "wb") as stream:
            stream.write(b"{}")
        with tarfile.open(archive, "w:gz") as bundle:
            bundle.add(payload, arcname="manifest.json")
        manifest_tool.validate_archive(archive)

    def test_parent_traversal_is_rejected(self):
        archive = os.path.join(self.tmp, "bad.tar.gz")
        payload = os.path.join(self.tmp, "manifest.json")
        with io.open(payload, "wb") as stream:
            stream.write(b"{}")
        with tarfile.open(archive, "w:gz") as bundle:
            bundle.add(payload, arcname="../manifest.json")
        with self.assertRaises(ValueError):
            manifest_tool.validate_archive(archive)

    def test_links_are_rejected(self):
        archive = os.path.join(self.tmp, "link.tar.gz")
        link = tarfile.TarInfo("payload-link")
        link.type = tarfile.SYMTYPE
        link.linkname = "/etc/passwd"
        with tarfile.open(archive, "w:gz") as bundle:
            bundle.addfile(link)
        with self.assertRaises(ValueError):
            manifest_tool.validate_archive(archive)

    def test_dependency_fingerprint_ignores_internal_jars(self):
        for name, value in (("b.jar", b"b"), ("a.jar", b"a"), ("ruoyi-system-3.9.2.jar", b"one")):
            with io.open(os.path.join(self.tmp, name), "wb") as stream:
                stream.write(value)
        first = manifest_tool.dependency_fingerprint(self.tmp)
        with io.open(os.path.join(self.tmp, "ruoyi-system-3.9.2.jar"), "wb") as stream:
            stream.write(b"two")
        self.assertEqual(first, manifest_tool.dependency_fingerprint(self.tmp))
        self.assertRegex(first, r"^[0-9a-f]{64}$")


if __name__ == "__main__":
    unittest.main()
