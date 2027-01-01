"""Rebuild twice and compile/use the extracted candidate offline with a clean JDK."""
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import sys
from unittest.mock import patch
import unittest
import zipfile

from candidato import FILES, generate


class CandidateTest(unittest.TestCase):
    @unittest.skipUnless(sys.platform == "linux", "requires Linux file size limit")
    def test_failure_does_not_publish_partial_zip(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            output = root / "failed.zip"
            command = (
                "import resource, signal, runpy, sys;"
                "signal.signal(signal.SIGXFSZ, signal.SIG_IGN);"
                "resource.setrlimit(resource.RLIMIT_FSIZE, (1024,1024));"
                "sys.argv=sys.argv[1:];"
                "runpy.run_path(sys.argv[0], run_name='__main__')"
            )
            result = subprocess.run(
                [sys.executable, "-c", command, str(Path(__file__).with_name("candidato.py")), str(output)],
                capture_output=True, text=True, timeout=10,
            )
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("File too large", result.stderr)
            self.assertEqual(list(root.iterdir()), [])

    def test_partial_zip_not_visible_before_publication(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            output = root / "candidate.zip"
            original = zipfile.ZipFile.writestr

            def write(archive, *args, **kwargs):
                self.assertFalse(output.exists())
                return original(archive, *args, **kwargs)

            with patch.object(zipfile.ZipFile, "writestr", new=write):
                generate(output)
            self.assertEqual(list(root.iterdir()), [output])
            with zipfile.ZipFile(output) as archive:
                self.assertIsNone(archive.testzip())

    def test_concurrent_destination_preserved(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            output = root / "candidate.zip"
            original = zipfile.ZipFile.writestr

            def write(archive, *args, **kwargs):
                if not output.exists():
                    output.write_bytes(b"independent candidate")
                return original(archive, *args, **kwargs)

            with patch.object(zipfile.ZipFile, "writestr", new=write):
                with self.assertRaises(FileExistsError):
                    generate(output)
            self.assertEqual(output.read_bytes(), b"independent candidate")
            self.assertEqual(list(root.iterdir()), [output])

    def test_source_candidate(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            archive = root / "a.zip"
            checksum = generate(archive)
            self.assertEqual(checksum, generate(root / "b.zip"))
            self.assertEqual(archive.read_bytes(), (root / "b.zip").read_bytes())
            with self.assertRaises(FileExistsError):
                generate(archive)
            self.assertEqual(checksum, hashlib.sha256(archive.read_bytes()).hexdigest())
            clean = root / "clean"
            clean.mkdir()
            with zipfile.ZipFile(archive) as package:
                self.assertIsNone(package.testzip())
                self.assertEqual(set(package.namelist()), set(FILES) | {"SHA256SUMS"})
                package.extractall(clean)
            for line in (clean / "SHA256SUMS").read_text().splitlines():
                digest, name = line.split("  ", 1)
                self.assertEqual(digest, hashlib.sha256((clean / name).read_bytes()).hexdigest())
            jdk = os.environ.get("JAVA_HOME")
            javac = str(Path(jdk) / "bin/javac") if jdk else shutil.which("javac")
            java = str(Path(jdk) / "bin/java") if jdk else shutil.which("java")
            classes = clean / "classes"
            classes.mkdir()
            subprocess.run([javac, "--release", "17", "-encoding", "UTF-8", "-d", str(classes),
                            *map(str, sorted((clean / "src/main/java").rglob("*.java")))], check=True, cwd=clean)
            for name in ("ExemploAgenda.java", "MedirRelatorios.java"):
                subprocess.run([java, "--class-path", str(classes), str(clean / "examples" / name)],
                               check=True, cwd=clean)


if __name__ == "__main__":
    unittest.main()
