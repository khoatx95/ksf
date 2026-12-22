#!/usr/bin/env python3
"""Check the repository's Markdown documentation (knowledge/standards/12-documentation-standards.md).

1. Links (DEC-004 Q1): every relative link and image in every Markdown file resolves to an
   existing file or directory, and every `#anchor` names a heading (GitHub slug) or an explicit
   `<a id>` in the target Markdown file. External URLs are not fetched.
2. Knowledge structure (AGENTS.md): every Markdown file under knowledge/ has exactly the eight
   second-level sections What, Why, Where, When, How, Trade-offs, Anti-patterns, Verification,
   in that order.
3. Decision records (knowledge/decisions/README.md): each DEC-NNN file has a matching title, one
   valid `- Status:` line, and an index row with the same status.
4. Runbooks (DEC-013 K27 Q2): every service with a Dockerfile has services/<name>/RUNBOOK.md with the
   sections Overview, Start and stop, Health and diagnostics, Common failures, Backup and
   restore, Rollback, and Secrets and keys.

Fenced code blocks and inline code are ignored. Build output, dependencies and caches are
skipped.

Usage: python3 scripts/check-docs.py [repository-root]
"""
from pathlib import Path
import re
import sys
from urllib.parse import unquote

SECTIONS = ["What", "Why", "Where", "When", "How", "Trade-offs", "Anti-patterns", "Verification"]
STATUSES = {"pending", "decided", "superseded", "withdrawn"}
SKIPPED = {".git", "node_modules", "target", "build", ".cache", ".scannerwork", "__pycache__"}
FENCE = re.compile(r"^ {0,3}(```|~~~).*?^ {0,3}\1[^\n]*$", re.S | re.M)
INLINE_CODE = re.compile(r"(`+)(?:(?!\1).)+?\1", re.S)
INLINE_LINK = re.compile(r"!?\[(?:[^\[\]]|\[[^\]]*\])*\]\(\s*(<[^>]*>|[^)\s]+)(?:\s+\"[^\"]*\")?\s*\)")
REFERENCE = re.compile(r"^ {0,3}\[[^\]]+\]:\s*(<[^>]*>|\S+)", re.M)
EXPLICIT_ANCHOR = re.compile(r"<a\s+(?:id|name)=\"([^\"]+)\"")
EXTERNAL = re.compile(r"^[a-zA-Z][a-zA-Z0-9+.-]*:")


def markdown_files(root):
    for path in sorted(root.rglob("*.md")):
        if not SKIPPED.intersection(path.relative_to(root).parts[:-1]):
            yield path


def without_code(text):
    return INLINE_CODE.sub("", FENCE.sub("", text))


def slug(heading):
    """GitHub heading anchor: link text kept, markup and punctuation dropped, spaces to hyphens."""
    heading = re.sub(r"!?\[([^\]]*)\]\([^)]*\)", r"\1", heading)
    heading = re.sub(r"<[^>]+>", "", heading)
    return re.sub(r"[^\w\- ]", "", heading.strip().lower()).replace(" ", "-")


def anchors(text):
    found, counts = set(), {}
    for match in re.finditer(r"^ {0,3}#{1,6}\s+(.+?)\s*#*\s*$", FENCE.sub("", text), re.M):
        base = slug(match.group(1))
        count = counts.get(base, 0)
        counts[base] = count + 1
        found.add(base if count == 0 else f"{base}-{count}")
    return found | set(EXPLICIT_ANCHOR.findall(text))


def link_errors(root):
    errors, cache = [], {}

    def target_anchors(path):
        if path not in cache:
            cache[path] = anchors(path.read_text(encoding="utf-8"))
        return cache[path]

    for file in markdown_files(root):
        text = without_code(file.read_text(encoding="utf-8"))
        targets = [m.group(1) for m in INLINE_LINK.finditer(text)] + [m.group(1) for m in REFERENCE.finditer(text)]
        for raw in targets:
            url = raw.strip("<>")
            if EXTERNAL.match(url) or url.startswith("//"):
                continue
            path_part, _, anchor = url.partition("#")
            path_part = unquote(path_part.split("?", 1)[0])
            if path_part.startswith("/"):
                target = (root / path_part.lstrip("/")).resolve()
            elif path_part:
                target = (file.parent / path_part).resolve()
            else:
                target = file.resolve()
            where = file.relative_to(root).as_posix()
            if not target.is_relative_to(root.resolve()):
                errors.append(f"{where}: link {url} leaves the repository")
            elif not target.exists():
                errors.append(f"{where}: link {url}: {path_part} does not exist")
            elif anchor and target.suffix == ".md" and target.is_file() \
                    and unquote(anchor).lower() not in target_anchors(target):
                errors.append(f"{where}: link {url}: no heading or anchor #{anchor} in "
                              f"{target.relative_to(root.resolve()).as_posix()}")
    return errors


def structure_errors(root):
    errors = []
    for file in markdown_files(root / "knowledge"):
        headings = re.findall(r"^## (.+?)\s*$", FENCE.sub("", file.read_text(encoding="utf-8")), re.M)
        if headings != SECTIONS:
            errors.append(f"{file.relative_to(root).as_posix()}: second-level sections must be "
                          f"{', '.join(SECTIONS)} in this order; found {', '.join(headings) or 'none'}")
    return errors


# DEC-013 K27 Q2: the runbook of every deployed service (a service with a Dockerfile).
RUNBOOK_SECTIONS = ["Overview", "Start and stop", "Health and diagnostics", "Common failures", "Backup and restore",
                    "Rollback", "Secrets and keys"]


def runbook_errors(root):
    errors = []
    for dockerfile in sorted((root / "services").glob("*/Dockerfile")):
        runbook = dockerfile.parent / "RUNBOOK.md"
        name = runbook.relative_to(root).as_posix()
        if not runbook.is_file():
            errors.append(f"{name}: a deployed service needs a runbook (DEC-013 K27)")
            continue
        headings = re.findall(r"^## (.+?)\s*$", FENCE.sub("", runbook.read_text(encoding="utf-8")), re.M)
        missing = [section for section in RUNBOOK_SECTIONS if section not in headings]
        if missing:
            errors.append(f"{name}: missing runbook sections {', '.join(missing)} (DEC-013 K27)")
    return errors


def decision_errors(root):
    errors = []
    directory = root / "knowledge/decisions"
    index = directory / "README.md"
    index_text = index.read_text(encoding="utf-8") if index.is_file() else ""
    rows = {}
    row_order = []
    for match in re.finditer(r"^\| \[(DEC-\d{3})\]\(([^)]+)\)[^\n]*\| (\w+) \|\s*$", index_text, re.M):
        rows[match.group(1)] = (match.group(2), match.group(3))
        row_order.append(match.group(1))
    all_md = sorted(p for p in directory.glob("*.md") if p.name != "README.md")
    for path in all_md:
        if not re.fullmatch(r"DEC-\d{3}-[a-z0-9-]+\.md", path.name):
            errors.append(f"{path.relative_to(root).as_posix()}: decision file name must match DEC-NNN-short-title.md")
    records = sorted(directory.glob("DEC-[0-9][0-9][0-9]-*.md"))
    for record in records:
        name = record.relative_to(root).as_posix()
        number = record.name[:7]
        text = FENCE.sub("", record.read_text(encoding="utf-8"))
        if not re.match(rf"# {number}: \S", text):
            errors.append(f"{name}: the title must start with '# {number}: '")
        statuses = re.findall(r"^- Status: (\S+)\s*$", text, re.M)
        if len(statuses) != 1 or statuses[0] not in STATUSES:
            errors.append(f"{name}: needs exactly one '- Status:' line with one of {', '.join(sorted(STATUSES))}")
            continue
        row = rows.get(number)
        if row is None or row[0] != record.name:
            errors.append(f"{name}: needs an index row in knowledge/decisions/README.md linking {record.name}")
        elif row[1] != statuses[0]:
            errors.append(f"{name}: status {statuses[0]} differs from the index status {row[1]}")
    for number in sorted(set(rows) - {r.name[:7] for r in records}):
        errors.append(f"knowledge/decisions/README.md: index row {number} has no decision record")
    actual_numbers = [r.name[:7] for r in records]
    expected_numbers = [f"DEC-{i:03d}" for i in range(1, len(records) + 1)]
    if actual_numbers != expected_numbers:
        errors.append(f"knowledge/decisions: decision file names must be numbered sequentially "
                      f"{expected_numbers[0]}..{expected_numbers[-1]} increasing by 1 without gaps or duplicates; "
                      f"found {', '.join(actual_numbers)}")
    if row_order != expected_numbers:
        errors.append(f"knowledge/decisions/README.md: index rows must be in sequential order "
                      f"{expected_numbers[0]}..{expected_numbers[-1]} increasing by 1; "
                      f"found {', '.join(row_order)}")
    return errors


def main(argv):
    root = Path(argv[1]).resolve() if len(argv) > 1 else Path(__file__).resolve().parents[1]
    errors = link_errors(root) + structure_errors(root) + decision_errors(root) + runbook_errors(root)
    if errors:
        print("\n".join(f"ERROR: {e}" for e in errors))
        return 1
    files = list(markdown_files(root))
    print(f"Documentation valid: {len(files)} Markdown files; links and anchors resolve, knowledge documents have "
          "the eight sections, decision records match the index, and deployed services have runbooks.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
