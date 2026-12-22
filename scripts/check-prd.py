#!/usr/bin/env python3
"""Deterministic verification for Markdown Product Requirements Documents (PRDs).

Discovers Markdown PRDs at:
  - docs/prd/PRD-*.md
  - services/*/PRD.md
  - services/*/prd/PRD-*.md
and also verifies docs/prd/TEMPLATE.md (in an isolated policy batch so it cannot collide with a
real PRD ID) unless explicit file paths are given.

Verification layers (config/prd/README.md):
  1. YAML frontmatter extraction + JSON Schema (check-jsonschema, config/schemas/prd.schema.json)
  2. Governance, structure, traceability, capability & lifecycle policies (Conftest, prd.rego)
  3. Approved PRD immutability gate (compares against PRD_BASE_DIR or Git PRD_BASE_REF, default
     HEAD; modifications or deletions of already-approved PRDs fail unless authorized by a
     hash-bound `prd-amendment` in config/prd/amendments.json repeated in a decided record)
  4. Markdown formatting (markdownlint-cli2, config/prd/.markdownlint-cli2.jsonc)
  5. Prose ambiguity, RFC 2119 modals & glossary (Vale, config/prd/.vale.ini)
  6. Spellchecking with domain dictionary (cspell, config/prd/cspell.json)
  7. Offline link & anchor integrity (Lychee, config/prd/lychee.toml; --online checks external URLs)
  8. Embedded specs & diagrams:
     - ```gherkin blocks (@cucumber/gherkin)
     - ```mermaid blocks (mermaid.parse)
     - ```openapi / ```asyncapi blocks and linked frontmatter contracts (Spectral)

Usage:
    python3 scripts/check-prd.py [--root DIR] [--base-ref REF] [--online] [FILE...]

Exit codes: 0 valid, 1 verification findings, 2 missing tool or usage error.
"""
from collections import Counter
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

sys.path.insert(0, str(Path(__file__).resolve().parent))
import decision_records  # noqa: E402

REPO = Path(__file__).resolve().parents[1]
SKIPPED = {".git", "node_modules", "target", "build", ".cache", ".scannerwork", "__pycache__"}
FRONTMATTER = re.compile(r"\A---\r?\n(.*?)\r?\n---(?:\r?\n|\Z)", re.S)
FENCE = re.compile(r"^ {0,3}(`{3,}|~{3,})[^\n]*\n.*?^ {0,3}\1[ \t]*$", re.S | re.M)
INLINE_CODE = re.compile(r"(`+)(?:(?!\1).)+?\1", re.S)
PLACEHOLDER = re.compile(r"(?:\b(?:TBD|TODO|FIXME|TK)\b|\?{3,})")
REQ_REF = re.compile(r"\b(?:FR|NFR)-\d{3,}\b")
FEATURE_FLAG = re.compile(r"\b([a-z][a-z0-9-]*\.features\.[a-z0-9-]+)\b")
KBI_METRIC = re.compile(r"\b(kbi\.[a-z][a-z0-9-]*\.[a-z0-9._-]+)\b")
SHA256 = re.compile(r"^[0-9a-f]{64}$")
AMENDMENT_FIELDS = {"document", "baseSha256", "sha256", "decision"}
LOG_PLATFORM_IMAGES = ("loki", "elasticsearch", "opensearch", "graylog", "fluentd", "fluent-bit")


def tool_path(name):
    result = subprocess.run([sys.executable, str(REPO / "scripts/tools.py"), "path", name],
                            capture_output=True, text=True)
    if result.returncode != 0:
        raise OSError(result.stderr.strip() or f"{name} is unavailable")
    return result.stdout.strip()


def resolve_tools():
    names = ("prd-validate", "markdownlint-cli2", "cspell", "vale", "lychee", "conftest", "check-jsonschema", "spectral")
    return {name: tool_path(name) for name in names}


def is_real_prd_relpath(rel_posix):
    parts = Path(rel_posix).parts
    if SKIPPED.intersection(parts[:-1]):
        return False
    if len(parts) == 3 and parts[0] == "docs" and parts[1] == "prd" and re.fullmatch(r"PRD-.+\.md", parts[2]):
        return True
    if len(parts) == 3 and parts[0] == "services" and parts[2] == "PRD.md":
        return True
    if len(parts) == 4 and parts[0] == "services" and parts[2] == "prd" and re.fullmatch(r"PRD-.+\.md", parts[3]):
        return True
    return False


def discover_prds(root):
    """Discover real PRDs under docs/prd/ and services/."""
    found = []
    docs_prd = root / "docs/prd"
    if docs_prd.is_dir():
        found.extend(sorted(docs_prd.glob("PRD-*.md")))
    services = root / "services"
    if services.is_dir():
        for service in sorted(p for p in services.iterdir() if p.is_dir() and p.name not in SKIPPED):
            top = service / "PRD.md"
            if top.is_file():
                found.append(top)
            nested = service / "prd"
            if nested.is_dir():
                found.extend(sorted(nested.glob("PRD-*.md")))
    return sorted(dict.fromkeys(p.resolve() for p in found))


def strip_frontmatter(text):
    return FRONTMATTER.sub("", text, count=1)


def frontmatter_status(raw_bytes):
    """Extract top-level `status` from YAML frontmatter bytes, or None if absent."""
    try:
        text = raw_bytes.decode("utf-8")
    except UnicodeDecodeError:
        return None
    match = FRONTMATTER.match(text)
    if not match:
        return None
    status_match = re.search(r"^status:\s*[\"']?([a-z-]+)[\"']?\s*$", match.group(1), re.M)
    return status_match.group(1) if status_match else None


def strip_fences(text):
    return FENCE.sub("", text)


def split_sections(body_no_fences):
    """Return (h1, ordered_h2_list, {h2_title: section_text})."""
    h1_match = re.search(r"^# (.+?)\s*$", body_no_fences, re.M)
    h1 = h1_match.group(1).strip() if h1_match else ""
    matches = list(re.finditer(r"^## (.+?)\s*$", body_no_fences, re.M))
    sections = [m.group(1).strip() for m in matches]
    bodies = {}
    for index, match in enumerate(matches):
        start = match.end()
        end = matches[index + 1].start() if index + 1 < len(matches) else len(body_no_fences)
        bodies[match.group(1).strip()] = body_no_fences[start:end].strip()
    return h1, sections, bodies


def extract_items(section_text, prefix):
    """Extract requirement/criterion items with IDs matching `<prefix>-NNN` from bullets, headings, or tables."""
    pattern = re.compile(
        rf"^(?:(?:[-*+]|\d+\.)\s+(?:\*\*)?({prefix}-\d{{3,}})(?:\*\*)?|###\s+({prefix}-\d{{3,}})\b|\|\s*(?:\*\*)?({prefix}-\d{{3,}})(?:\*\*)?\s*\|)(.*)$"
    )
    items = []
    current = None
    for raw_line in section_text.splitlines():
        line = raw_line.rstrip()
        match = pattern.match(line.strip())
        if match:
            if current is not None:
                items.append(current)
            item_id = match.group(1) or match.group(2) or match.group(3)
            rest = (match.group(4) or "").strip()
            current = {"id": item_id, "text": rest}
        elif current is not None:
            stripped = line.strip()
            if not stripped or re.match(r"^(?:[-*+]|\d+\.|#{1,6}\s)", stripped):
                items.append(current)
                current = None
            else:
                current["text"] = f"{current['text']} {stripped}".strip()
    if current is not None:
        items.append(current)
    return items


def extract_unresolved_questions(section_text):
    unresolved = []
    for raw_line in section_text.splitlines():
        line = raw_line.strip()
        if not line:
            continue
        if line.lower() in {"none", "none.", "n/a", "n/a.", "no open questions", "no open questions."}:
            continue
        if re.match(r"^[-*+]\s+\[[xX]\]", line) or re.search(r"\bresolved\b", line, re.I):
            continue
        if re.match(r"^(?:[-*+]|\d+\.)\s+", line):
            unresolved.append(re.sub(r"^(?:[-*+]|\d+\.)\s+", "", line).strip())
        elif not line.startswith("|"):
            unresolved.append(line)
    return unresolved


def existing_decisions(root):
    directory = root / "knowledge/decisions"
    if not directory.is_dir():
        return []
    return sorted(p.name[:7] for p in directory.glob("DEC-[0-9][0-9][0-9]-*.md"))


def has_log_platform(root):
    compose = root / "deploy/local/compose.yaml"
    if not compose.is_file():
        return False
    text = compose.read_text(encoding="utf-8").lower()
    return any(re.search(rf"^\s*image:\s*.*{name}", text, re.M) for name in LOG_PLATFORM_IMAGES)


def display_path(path, root):
    try:
        return path.resolve().relative_to(root.resolve()).as_posix()
    except ValueError:
        return path.as_posix()


def build_prd_fact(path, root, frontmatter, openapi_summary):
    raw = path.read_text(encoding="utf-8")
    body = strip_frontmatter(raw)
    body_no_fences = strip_fences(body)
    h1, sections, bodies = split_sections(body_no_fences)

    frs = extract_items(bodies.get("Functional Requirements", ""), "FR")
    nfrs = extract_items(bodies.get("Non-Functional Requirements", ""), "NFR")
    acs = []
    for item in extract_items(bodies.get("Acceptance Criteria", ""), "AC"):
        refs = sorted(set(REQ_REF.findall(item["text"])))
        acs.append({"id": item["id"], "refs": refs, "text": item["text"]})

    all_ids = [r["id"] for r in frs] + [r["id"] for r in nfrs] + [a["id"] for a in acs]
    duplicates = sorted(item_id for item_id, count in Counter(all_ids).items() if count > 1)

    prose = INLINE_CODE.sub("", body_no_fences)
    placeholders = sorted(set(PLACEHOLDER.findall(prose)))

    rollout = bodies.get("Rollout and Metrics", "")
    feature_flags = sorted(set(FEATURE_FLAG.findall(rollout)))
    metrics = sorted(set(m.rstrip(".") for m in KBI_METRIC.findall(rollout) if not m.endswith(".")))

    missing_contracts = []
    for contract in frontmatter.get("contracts", []) or []:
        if not isinstance(contract, str):
            continue
        target = (root / contract).resolve()
        if not target.is_relative_to(root.resolve()) or not target.is_file():
            missing_contracts.append(contract)

    return {
        "path": display_path(path, root),
        "filename": path.name,
        "h1": h1,
        "sections": sections,
        "frontmatter": frontmatter,
        "functionalRequirements": frs,
        "nonFunctionalRequirements": nfrs,
        "acceptanceCriteria": acs,
        "duplicateIds": duplicates,
        "placeholders": placeholders,
        "rolloutSection": rollout,
        "featureFlags": feature_flags,
        "metrics": metrics,
        "openapi": openapi_summary,
        "unresolvedQuestions": extract_unresolved_questions(bodies.get("Open Questions", "")),
        "missingContracts": missing_contracts,
    }


def load_amendments(root):
    """Load and verify config/prd/amendments.json entries against their decided records."""
    path = root / "config/prd/amendments.json"
    if not path.is_file():
        return {}
    try:
        entries = json.loads(path.read_text(encoding="utf-8"))
    except ValueError as error:
        raise ValueError(f"config/prd/amendments.json is not valid JSON: {error}") from None
    if not isinstance(entries, list):
        raise ValueError("config/prd/amendments.json must be a JSON array")
    approved = {}
    for index, entry in enumerate(entries):
        label = f"config/prd/amendments.json[{index}]"
        if not isinstance(entry, dict) or set(entry) != AMENDMENT_FIELDS:
            raise ValueError(f"{label}: expected keys {sorted(AMENDMENT_FIELDS)}")
        doc = entry["document"]
        base_sha = entry["baseSha256"]
        new_sha = entry["sha256"]
        if not isinstance(doc, str) or not is_real_prd_relpath(doc):
            raise ValueError(f"{label}: document must name a real PRD path")
        if not isinstance(base_sha, str) or not SHA256.fullmatch(base_sha):
            raise ValueError(f"{label}: baseSha256 must be a 64-character lowercase SHA-256 hex digest")
        if new_sha is not None and (not isinstance(new_sha, str) or not SHA256.fullmatch(new_sha)):
            raise ValueError(f"{label}: sha256 must be null or a 64-character lowercase SHA-256 hex digest")
        decision_records.require_scope(root, entry, "prd-amendment", label)
        approved[(doc, base_sha, new_sha)] = entry["decision"]
    return approved


def base_prd_bytes(root, base_ref, base_dir):
    """Return {rel_posix: bytes} of real PRDs in the base tree (PRD_BASE_DIR or Git ref)."""
    if base_dir:
        source = Path(base_dir).resolve()
        if not source.is_dir():
            raise ValueError(f"PRD_BASE_DIR is not a directory: {base_dir}")
        return {display_path(p, source): p.read_bytes() for p in discover_prds(source)}

    # Check if root is inside a Git repository and base_ref exists.
    if not (root / ".git").exists():
        if base_ref is not None:
            raise ValueError(f"--base-ref / PRD_BASE_REF set ({base_ref}) but {root} is not a Git repository")
        return {}
    ref = base_ref or "HEAD"
    rev = subprocess.run(["git", "-C", str(root), "rev-parse", "--verify", "--quiet", f"{ref}^{{commit}}"],
                         capture_output=True, text=True)
    if rev.returncode != 0:
        if base_ref is not None:
            raise ValueError(f"PRD base ref does not exist: {base_ref}")
        return {}
    ls = subprocess.run(["git", "-C", str(root), "ls-tree", "-r", "--name-only", "-z", ref],
                        capture_output=True)
    if ls.returncode != 0:
        raise ValueError(f"git ls-tree failed for {ref}: {ls.stderr.decode('utf-8', 'replace').strip()}")
    paths = [p.decode("utf-8") for p in ls.stdout.split(b"\0") if p and is_real_prd_relpath(p.decode("utf-8"))]
    result = {}
    for rel in paths:
        show = subprocess.run(["git", "-C", str(root), "show", f"{ref}:{rel}"], capture_output=True)
        if show.returncode != 0:
            raise ValueError(f"git show {ref}:{rel} failed")
        result[rel] = show.stdout
    return result


def immutability_errors(root, base_ref, base_dir):
    """Forbid modifying or deleting any PRD whose base version had `status: approved`."""
    amendments = load_amendments(root)
    base_prds = base_prd_bytes(root, base_ref, base_dir)
    errors = []
    for rel, base_bytes in sorted(base_prds.items()):
        if frontmatter_status(base_bytes) != "approved":
            continue
        base_sha = hashlib.sha256(base_bytes).hexdigest()
        current_path = root / rel
        if not current_path.is_file():
            if (rel, base_sha, None) in amendments:
                continue
            errors.append(
                f"{rel}: approved PRD is immutable and cannot be deleted or renamed; create a new superseding PRD "
                "(with supersedes: [<id>]) instead, or record a hash-bound prd-amendment in config/prd/amendments.json "
                "backed by a decided record"
            )
            continue
        current_bytes = current_path.read_bytes()
        if current_bytes == base_bytes:
            continue
        current_sha = hashlib.sha256(current_bytes).hexdigest()
        if (rel, base_sha, current_sha) in amendments:
            continue
        errors.append(
            f"{rel}: approved PRD is immutable and cannot be modified; create a new superseding PRD "
            "(with supersedes: [<id>]) instead, or record a hash-bound prd-amendment in config/prd/amendments.json "
            "backed by a decided record"
        )
    return errors


def run_node_validator(tools, root, files):
    result = subprocess.run(["node", tools["prd-validate"], "--root", str(root), *[str(f) for f in files]],
                            capture_output=True, text=True)
    if result.returncode != 0:
        raise RuntimeError(f"prd-validate failed (exit {result.returncode}): {result.stderr.strip() or result.stdout.strip()}")
    return json.loads(result.stdout)["files"]


def check_batch(files, root, tools, online):
    """Run all deterministic PRD checks on `files` and return a list of error messages."""
    errors = []
    parsed = run_node_validator(tools, root, files)

    frontmatters = {}
    openapi_summaries = {}
    embedded_contracts = []
    for file in files:
        key = str(file)
        entry = parsed[key]
        rel = display_path(file, root)
        for err in entry.get("errors", []):
            errors.append(f"{rel}: {err}")
        if entry.get("frontmatter") is not None:
            frontmatters[file] = entry["frontmatter"]
        openapi_summaries[file] = entry.get("openapi", {})
        for idx, contract in enumerate(entry.get("embeddedContracts", []), start=1):
            embedded_contracts.append((rel, idx, contract))

    with tempfile.TemporaryDirectory(prefix="kbi-prd-") as tmpdir:
        tmp = Path(tmpdir)

        # 1. Frontmatter JSON Schema validation (check-jsonschema).
        if frontmatters:
            fm_files = []
            fm_labels = {}
            for index, (file, fm) in enumerate(frontmatters.items()):
                fm_path = tmp / f"frontmatter-{index}.json"
                fm_path.write_text(json.dumps(fm, indent=2) + "\n", encoding="utf-8")
                fm_files.append(str(fm_path))
                fm_labels[str(fm_path)] = display_path(file, root)
            schema_res = subprocess.run(
                [tools["check-jsonschema"], "--schemafile", str(REPO / "config/schemas/prd.schema.json"), *fm_files],
                capture_output=True, text=True,
            )
            if schema_res.returncode != 0:
                out = (schema_res.stdout + schema_res.stderr).strip()
                for temp_path, rel in fm_labels.items():
                    out = out.replace(temp_path, f"{rel} (frontmatter)")
                errors.append(f"Frontmatter schema violation:\n{out}")

            # 2. Governance, structure, traceability, capability & lifecycle policies (Conftest).
            inventory = {
                "prds": [build_prd_fact(file, root, fm, openapi_summaries.get(file, {}))
                         for file, fm in frontmatters.items()],
                "existingDecisions": existing_decisions(root),
                "hasLogPlatform": has_log_platform(root),
            }
            inv_path = tmp / "prd-inventory.json"
            inv_path.write_text(json.dumps(inventory, indent=2) + "\n", encoding="utf-8")
            policy_res = subprocess.run(
                [tools["conftest"], "test", str(inv_path), "--policy", str(REPO / "config/conftest/policy"),
                 "--namespace", "kbi.prd", "--no-color"],
                capture_output=True, text=True,
            )
            if policy_res.returncode != 0:
                lines = [ln for ln in (policy_res.stdout + policy_res.stderr).splitlines() if ln.startswith("FAIL - ")]
                if lines:
                    for ln in lines:
                        errors.append(re.sub(r"^FAIL - [^ ]+ - kbi\.prd - ", "", ln))
                else:
                    errors.append(f"Conftest policy failed:\n{(policy_res.stdout + policy_res.stderr).strip()}")

        # 3. Markdown formatting (markdownlint-cli2).
        rel_files = [display_path(f, root) for f in files]
        md_res = subprocess.run(
            [tools["markdownlint-cli2"], "--config", str(REPO / "config/prd/.markdownlint-cli2.jsonc"), *rel_files],
            cwd=root, capture_output=True, text=True,
        )
        if md_res.returncode != 0:
            out = (md_res.stderr + "\n" + md_res.stdout).strip()
            errors.append(f"markdownlint-cli2 violations:\n{out}")

        # 4. Prose ambiguity, RFC 2119 modals & glossary (Vale).
        vale_res = subprocess.run(
            [tools["vale"], "--config", str(REPO / "config/prd/.vale.ini"), "--no-global", "--output=line",
             *[str(f) for f in files]],
            capture_output=True, text=True,
        )
        if vale_res.returncode != 0:
            out = (vale_res.stdout + vale_res.stderr).strip()
            for file in files:
                out = out.replace(str(file), display_path(file, root))
            errors.append(f"Vale prose violations:\n{out}")

        # 5. Spellchecking (cspell).
        cspell_res = subprocess.run(
            [tools["cspell"], "lint", "--config", str(REPO / "config/prd/cspell.json"),
             "--root", str(root), "--no-progress", "--no-summary", *rel_files],
            cwd=root, capture_output=True, text=True,
        )
        if cspell_res.returncode != 0:
            out = (cspell_res.stdout + cspell_res.stderr).strip()
            for file in files:
                out = out.replace(str(file), display_path(file, root))
            errors.append(f"cspell spelling violations:\n{out}")

        # 6. Link and anchor integrity (Lychee).
        lychee_cmd = [tools["lychee"], "--config", str(REPO / "config/prd/lychee.toml"), "--root-dir", str(root)]
        if online:
            lychee_cmd.append("--offline=false")
        lychee_cmd.extend(str(f) for f in files)
        lychee_res = subprocess.run(lychee_cmd, capture_output=True, text=True)
        if lychee_res.returncode != 0:
            out = (lychee_res.stdout + lychee_res.stderr).strip()
            for file in files:
                out = out.replace(str(file), display_path(file, root))
            errors.append(f"Lychee link violations:\n{out}")

        # 7. Linked and embedded OpenAPI/AsyncAPI contracts (Spectral).
        spectral_targets = []
        spectral_labels = {}
        for file, fm in frontmatters.items():
            for contract in fm.get("contracts", []) or []:
                if not isinstance(contract, str):
                    continue
                target = (root / contract).resolve()
                if target.is_relative_to(root.resolve()) and target.is_file():
                    if str(target) not in spectral_labels:
                        spectral_targets.append(str(target))
                        spectral_labels[str(target)] = display_path(target, root)
        for index, (rel, block_idx, contract) in enumerate(embedded_contracts):
            ext = ".json" if contract["content"].lstrip().startswith("{") else ".yaml"
            temp_spec = tmp / f"embedded-{index}{ext}"
            temp_spec.write_text(contract["content"] + "\n", encoding="utf-8")
            spectral_targets.append(str(temp_spec))
            spectral_labels[str(temp_spec)] = f"{rel} ({contract['kind']} block #{block_idx}, body line {contract['line']})"
        if spectral_targets:
            spec_res = subprocess.run(
                [tools["spectral"], "lint", "--ruleset", str(REPO / "config/spectral/ruleset.yaml"),
                 "--fail-severity", "error", "--format", "text", "--quiet", *spectral_targets],
                capture_output=True, text=True,
            )
            if spec_res.returncode != 0:
                out = (spec_res.stdout + spec_res.stderr).strip()
                for target_path, label in spectral_labels.items():
                    out = out.replace(target_path, label)
                errors.append(f"Spectral contract violations:\n{out}")

    return errors


def parse_args(argv):
    root = REPO
    base_ref = os.environ.get("PRD_BASE_REF") or None
    base_dir = os.environ.get("PRD_BASE_DIR") or None
    online = False
    explicit = []
    index = 0
    while index < len(argv):
        arg = argv[index]
        if arg == "--root":
            if index + 1 >= len(argv):
                raise ValueError("--root requires a directory path")
            root = Path(argv[index + 1]).resolve()
            index += 2
        elif arg == "--base-ref":
            if index + 1 >= len(argv):
                raise ValueError("--base-ref requires a Git ref")
            base_ref = argv[index + 1]
            index += 2
        elif arg == "--online":
            online = True
            index += 1
        elif arg in ("-h", "--help"):
            print(__doc__)
            sys.exit(0)
        elif arg.startswith("-"):
            raise ValueError(f"Unknown option: {arg}")
        else:
            explicit.append(Path(arg))
            index += 1
    return root, base_ref, base_dir, online, explicit


def main(argv):
    try:
        root, base_ref, base_dir, online, explicit = parse_args(argv[1:])
    except ValueError as error:
        print(f"ERROR: {error}", file=sys.stderr)
        return 2

    try:
        tools = resolve_tools()
    except OSError as error:
        print(f"PRD verification could not run: {error}", file=sys.stderr)
        return 2

    errors = []
    checked_count = 0

    if not explicit:
        try:
            errors.extend(immutability_errors(root, base_ref, base_dir))
        except ValueError as error:
            print(f"ERROR: {error}", file=sys.stderr)
            return 2

    if explicit:
        files = []
        for raw in explicit:
            candidate = raw if raw.is_absolute() else (Path.cwd() / raw)
            if not candidate.is_file():
                candidate = root / raw
            if not candidate.is_file():
                print(f"ERROR: PRD file does not exist: {raw}", file=sys.stderr)
                return 2
            files.append(candidate.resolve())
        try:
            errors.extend(check_batch(files, root, tools, online))
        except RuntimeError as error:
            print(f"ERROR: {error}", file=sys.stderr)
            return 2
        checked_count = len(files)
    else:
        prds = discover_prds(root)
        template = root / "docs/prd/TEMPLATE.md"
        if prds:
            try:
                errors.extend(check_batch(prds, root, tools, online))
            except RuntimeError as error:
                print(f"ERROR: {error}", file=sys.stderr)
                return 2
            checked_count += len(prds)
        if template.is_file():
            try:
                errors.extend(check_batch([template.resolve()], root, tools, online))
            except RuntimeError as error:
                print(f"ERROR: {error}", file=sys.stderr)
                return 2
            checked_count += 1

    if errors:
        print("\n".join(f"ERROR: {err}" for err in errors))
        return 1

    if checked_count == 0:
        print("PRD verification valid: 0 Markdown PRD files found; all deterministic tools ready.")
    else:
        print(f"PRD verification valid: {checked_count} Markdown PRD file(s) passed schema, Conftest policy, "
              "immutability, markdownlint, Vale, cspell, Lychee, Gherkin, Mermaid, and Spectral checks.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
