#!/usr/bin/env python3
"""Verify scripts/check-docs.py: the repository passes, a copy passes unchanged, and each kind of
drift in the copy is caught (broken file links and anchors, missing or reordered knowledge
sections, invalid decision status, index mismatch, a missing
runbook or runbook section), while code blocks, external URLs, explicit
anchors and duplicate headings are handled."""
import importlib.util
from pathlib import Path
import shutil
import subprocess
import tempfile

REPO = Path(__file__).resolve().parents[1]
# The root src/ and target/ hold a local application outside this repository's scope.
EXCLUDED = {"src", "target", "build", ".cache", ".git", ".scannerwork"}
IGNORE = shutil.ignore_patterns("node_modules", "target", "__pycache__")


def run(root):
    result = subprocess.run(["python3", str(REPO / "scripts/check-docs.py"), str(root)], text=True,
                            capture_output=True)
    return result.returncode, result.stdout + result.stderr


status, output = run(REPO)
if status != 0:
    raise AssertionError(f"The repository documentation must be valid:\n{output}")

with tempfile.TemporaryDirectory(prefix="kbi docs ") as temporary:
    root = Path(temporary) / "repo"
    root.mkdir()
    for entry in REPO.iterdir():
        if entry.name in EXCLUDED:
            continue
        if entry.is_dir():
            shutil.copytree(entry, root / entry.name, ignore=IGNORE)
        else:
            shutil.copy(entry, root / entry.name)
    # A fixture deployed service: a Dockerfile and its runbook with every required section.
    spec = importlib.util.spec_from_file_location("check_docs", REPO / "scripts/check-docs.py")
    check_docs = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(check_docs)
    (root / "services/orders").mkdir(parents=True, exist_ok=True)
    (root / "services/orders/Dockerfile").write_text("FROM scratch\n", encoding="utf-8")
    (root / "services/orders/RUNBOOK.md").write_text(
        "# Orders runbook\n\n" + "".join(f"## {section}\n\nText.\n\n" for section in check_docs.RUNBOOK_SECTIONS),
        encoding="utf-8")
    status, output = run(root)
    if status != 0:
        raise AssertionError(f"The copied documentation must be valid:\n{output}")

    def case(name, path, mutate, expected):
        file = root / path
        original = file.read_text(encoding="utf-8")
        file.write_text(mutate(original), encoding="utf-8")
        code, text = run(root)
        file.write_text(original, encoding="utf-8")
        if expected is None:
            if code != 0:
                raise AssertionError(f"{name}: expected success, got {code}:\n{text}")
        elif code != 1 or expected not in text:
            raise AssertionError(f"{name}: expected failure with '{expected}', got {code}:\n{text}")

    readme = "README.md"
    case("missing file", readme, lambda t: t + "\nSee [gone](knowledge/missing.md).\n",
         "README.md: link knowledge/missing.md: knowledge/missing.md does not exist")
    case("missing anchor", readme, lambda t: t + "\nSee [x](knowledge/standards/README.md#no-such-heading).\n",
         "no heading or anchor #no-such-heading in knowledge/standards/README.md")
    case("missing local anchor", readme, lambda t: t + "\nSee [x](#nowhere).\n", "no heading or anchor #nowhere")
    case("reference link", readme, lambda t: t + "\n[gone]: config/missing.json\n",
         "link config/missing.json: config/missing.json does not exist")
    case("outside repository", readme, lambda t: t + "\nSee [x](../outside.md).\n", "leaves the repository")
    case("links in code are ignored", readme,
         lambda t: t + "\n```markdown\n[x](missing.md)\n```\n\nInline `[x](missing.md)` too.\n", None)
    case("external URLs are not fetched", readme,
         lambda t: t + "\nSee [x](https://example.invalid/missing) and [y](mailto:a@example.invalid).\n", None)
    case("explicit and duplicate anchors", readme,
         lambda t: t + '\n<a id="custom"></a>\n\n## Repeated\n\n## Repeated\n\n'
                       "[a](#custom) [b](#repeated-1) [c](knowledge/standards/README.md#standards-groups)\n", None)

    standard = "knowledge/standards/03-api-standards.md"
    case("missing section", standard, lambda t: t.replace("## Anti-patterns", "## Pitfalls"),
         f"{standard}: second-level sections must be")
    case("reordered sections", standard, lambda t: t.replace("## Why", "## Swap").replace("## What", "## Why")
         .replace("## Swap", "## What"), f"{standard}: second-level sections must be")

    decision = "knowledge/decisions/DEC-001-principle-verification-tooling.md"
    case("invalid status", decision, lambda t: t.replace("- Status: decided", "- Status: approved", 1),
         "needs exactly one '- Status:' line")
    case("index mismatch", decision, lambda t: t.replace("- Status: decided", "- Status: withdrawn", 1),
         "status withdrawn differs from the index status decided")
    case("title mismatch", decision, lambda t: t.replace("# DEC-001:", "# DEC-101:", 1),
         "the title must start with '# DEC-001: '")
    case("index row without record", "knowledge/decisions/README.md",
         lambda t: t.replace("| Decision | Conflict IDs | Scope | Status |\n|---|---|---|---|\n",
                             "| Decision | Conflict IDs | Scope | Status |\n|---|---|---|---|\n"
                             "| [DEC-999](DEC-999-x.md) Ghost | none | none | pending |\n"),
         "index row DEC-999 has no decision record")

    # Sequential DEC-001..DEC-NNN check (DEC-014): a gap, duplicate number, bad filename, or
    # out-of-order index must fail.
    latest = sorted((root / "knowledge/decisions").glob("DEC-[0-9][0-9][0-9]-*.md"))[-1]
    gap = latest.with_name(f"DEC-099-{latest.name[8:]}")
    latest.rename(gap)
    code, text = run(root)
    gap.rename(latest)
    if code != 1 or "decision file names must be numbered sequentially" not in text:
        raise AssertionError(f"decision numbering gap: expected failure, got {code}:\n{text}")

    bad_name = root / "knowledge/decisions/DEC-17-bad-pad.md"
    bad_name.write_text("# DEC-17: Bad\n", encoding="utf-8")
    code, text = run(root)
    bad_name.unlink()
    if code != 1 or "decision file name must match DEC-NNN-short-title.md" not in text:
        raise AssertionError(f"bad decision filename: expected failure, got {code}:\n{text}")

    dup = root / "knowledge/decisions/DEC-001-duplicate-number.md"
    dup.write_text(latest.read_text(encoding="utf-8"), encoding="utf-8")
    code, text = run(root)
    dup.unlink()
    if code != 1 or "decision file names must be numbered sequentially" not in text:
        raise AssertionError(f"duplicate decision number: expected failure, got {code}:\n{text}")

    case("out-of-order decision index", "knowledge/decisions/README.md",
         lambda t: t.replace(
             "| [DEC-001](DEC-001-principle-verification-tooling.md) Deterministic verification tooling for engineering principles | STC-001, STC-056, STC-061 | Repository verification tooling and Java applications under `services/` | decided |\n"
             "| [DEC-002](DEC-002-vulnerability-and-api-compatibility-gates.md) Vulnerability severity gate and API breaking-change gate | none (threshold choice) | Repository CI for services under `services/` | decided |",
             "| [DEC-002](DEC-002-vulnerability-and-api-compatibility-gates.md) Vulnerability severity gate and API breaking-change gate | none (threshold choice) | Repository CI for services under `services/` | decided |\n"
             "| [DEC-001](DEC-001-principle-verification-tooling.md) Deterministic verification tooling for engineering principles | STC-001, STC-056, STC-061 | Repository verification tooling and Java applications under `services/` | decided |",
         ),
         "index rows must be in sequential order")

    runbook = "services/orders/RUNBOOK.md"
    case("missing runbook section", runbook, lambda t: t.replace("## Rollback", "## Going back"),
         f"{runbook}: missing runbook sections Rollback (DEC-013 K27)")
    case("runbook section only in code", runbook,
         lambda t: t.replace("## Rollback", "Rollback").replace("## Secrets and keys", "```\n## Rollback\n```\n\n## Secrets and keys"),
         f"{runbook}: missing runbook sections Rollback (DEC-013 K27)")
    (root / runbook).rename(root / "runbook.moved")
    code, text = run(root)
    (root / "runbook.moved").rename(root / runbook)
    if code != 1 or f"{runbook}: a deployed service needs a runbook (DEC-013 K27)" not in text:
        raise AssertionError(f"missing runbook: expected failure, got {code}:\n{text}")

print("Documentation checks passed: the real repository, broken file, anchor, reference and outside links, code "
      "and external URLs ignored, explicit and duplicate anchors, knowledge sections, decision status and index, and runbook sections.")
