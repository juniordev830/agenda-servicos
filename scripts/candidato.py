"""Build an offline source candidate for internal validation, not a licensed release."""
import argparse
import hashlib
import os
import tempfile
from pathlib import Path
import zipfile

ROOT = Path(__file__).resolve().parents[1]
VERSION = "0.1.0"
FILES = (
    "README.md", "docs/CANDIDATO.md", "examples/ExemploAgenda.java", "examples/MedirRelatorios.java",
    "src/main/java/br/junior/agendamentos/Agendamento.java",
    "src/main/java/br/junior/agendamentos/AgendaProfissionais.java",
    "src/main/java/br/junior/agendamentos/AgendaService.java",
    "src/main/java/br/junior/agendamentos/CalendarioTrabalho.java",
    "src/main/java/br/junior/agendamentos/CatalogoServicos.java",
    "src/main/java/br/junior/agendamentos/Intervalo.java",
    "src/main/java/br/junior/agendamentos/RelatoriosAgenda.java",
    "src/main/java/br/junior/agendamentos/Servico.java",
    "src/main/java/br/junior/agendamentos/WebhookAgendaLocal.java",
    "docs/ENGENHARIA_REVERSA.md", "docs/GUIA_DE_VALIDACAO.md",
    "docs/specs/001-webhook-local.md", "docs/specs/002-agenda-dia-profissional.md",
    "docs/specs/003-proximo-horario-a-partir-de.md", "docs/specs/004-reagendamento-condicional.md",
    "docs/specs/005-cancelamento-condicional.md",
)


def generate(output):
    sources = {}
    for name in FILES:
        path = ROOT / name
        if path.resolve() != path or not path.is_file():
            raise ValueError("Arquivo permitido ausente ou não regular")
        sources[name] = path.read_bytes()
    sources["SHA256SUMS"] = "".join(
        f"{hashlib.sha256(data).hexdigest()}  {name}\n" for name, data in sorted(sources.items())
    ).encode("utf-8")
    # Complete the archive before exposing its name, never replacing a
    # destination created by a concurrent writer.
    output = Path(output)
    with tempfile.TemporaryDirectory(prefix=".agenda-candidato-", dir=output.parent) as temporary:
        staged = Path(temporary) / "candidate.zip"
        flags = os.O_RDWR | os.O_CREAT | os.O_EXCL | getattr(os, "O_BINARY", 0)
        with os.fdopen(os.open(staged, flags, 0o600), "w+b") as target:
            with zipfile.ZipFile(target, "w") as archive:
                for name, data in sorted(sources.items()):
                    entry = zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0))
                    entry.create_system = 3
                    entry.external_attr = 0o100644 << 16
                    archive.writestr(entry, data)
            target.seek(0)
            digest = hashlib.sha256(target.read()).hexdigest()
        os.link(staged, output)
    return digest


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    print(f"Agenda Serviços {VERSION}: {generate(args.output)}")
