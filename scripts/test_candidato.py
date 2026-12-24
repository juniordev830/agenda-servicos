"""Rebuild twice and compile/use the extracted candidate offline with a clean JDK."""
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
import zipfile

from candidato import FILES, generate


class CandidateTest(unittest.TestCase):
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
