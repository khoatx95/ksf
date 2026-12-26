#!/usr/bin/env python3
"""Apply the API compatibility gate (DEC-002, DEC-003) to contracts under <services>/*/api/.

OpenAPI documents are compared with their base version by openapi-diff, AsyncAPI documents by
@asyncapi/diff and the payload rules of tools/asyncapi-diff/payload.cjs, and GraphQL schemas
(*.graphqls) by graphql-js (tools/graphql-diff/diff.cjs):
- an incompatible change fails (openapi-diff "incompatible"; @asyncapi/diff and graphql-js "breaking");
- a payload schema change that breaks the other side of a channel fails: one that accepts less
  on a channel the service receives from, or produces more on one it sends to (DEC-011 Q2);
- other AsyncAPI changes that @asyncapi/diff leaves unclassified are reported but do not fail
  (DEC-003);
- a document whose kind changed (OpenAPI <-> AsyncAPI) is a breaking change;
- a contract that is in the base but no longer exists (removed or renamed) fails;
- a document that is not in the base is new and passes. A new major version therefore
  ships as a new document, for example openapi-v2.yaml, next to the existing one.
A breaking change or removal passes only when config/spectral/breaking-changes.json has an
entry {document, baseSha256, sha256 (null for a removal), decision} that a decided record
repeats in a fenced `api-breaking-change` block. The hashes bind it to one exact transition.

Base versions come from API_BASE_DIR (a services tree), or from the Git ref API_BASE_REF
(default origin/main). An unresolvable Git ref is an error, not an empty base.

Usage: api-compatibility.py <services-dir> <report-dir> [document...]
Exit codes: 0 pass or skip, 1 breaking change or diff tool failure, 2 invalid approvals or base.
"""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

import decision_records

REPO = Path(__file__).resolve().parents[1]
FIELDS = {"document", "baseSha256", "sha256", "decision"}
GRAPHQL = ".graphqls"
KINDS = {kind: re.compile(rb'^(' + kind + rb':|\s*"' + kind + rb'"\s*:)', re.M) for kind in (b"openapi", b"asyncapi")}
SHA256 = re.compile(r"[0-9a-f]{64}")


class GateError(Exception):
    """Invalid approvals or an unavailable base: no comparison is possible."""


def is_candidate(relative):
    parts = Path(relative).parts
    return (Path(relative).suffix in (".yaml", ".yml", ".json", GRAPHQL) and "api" in parts[:-1]
            and not {"target", "build"} & set(parts[:-1]))


def base_documents(source_root, base_dir, base_ref):
    """Map each contract in the base, relative to the services directory, to its bytes."""
    contents = {}
    if base_dir:
        root = Path(base_dir)
        if not root.is_dir():
            raise GateError(f"API_BASE_DIR is not a directory: {base_dir}")
        for path in sorted(p for p in root.rglob("*") if p.is_file()):
            contents[path.relative_to(root).as_posix()] = path.read_bytes()
    else:
        def git(*args):
            return subprocess.run(["git", "-C", str(source_root), *args], capture_output=True)
        if git("rev-parse", "--verify", "--quiet", f"{base_ref}^{{commit}}").returncode != 0:
            raise GateError(f"Base ref {base_ref} not found: fetch it, or set API_BASE_REF or API_BASE_DIR")
        listing = git("ls-tree", "-r", "-z", "--name-only", base_ref, "--", ".")
        if listing.returncode != 0:
            raise GateError(listing.stderr.decode(errors="replace").strip())
        for relative in filter(None, listing.stdout.decode().split("\0")):
            if is_candidate(relative):
                shown = git("show", f"{base_ref}:./{relative}")
                if shown.returncode != 0:
                    raise GateError(f"Cannot read {relative} at {base_ref}")
                contents[relative] = shown.stdout
    return {k: v for k, v in contents.items() if is_candidate(k) and kind(k, v)}


def kind(path, content):
    """'openapi', 'asyncapi' or 'graphql' for a contract document, else None."""
    if Path(path).suffix == GRAPHQL:
        return "graphql"
    return next((name.decode() for name, pattern in KINDS.items() if pattern.search(content)), None)


def approvals(repo):
    entries = json.loads((repo / "config/spectral/breaking-changes.json").read_text(encoding="utf-8"))
    if not isinstance(entries, list):
        raise GateError("API breaking-change approvals must be an array")
    approved = {}
    for entry in entries:
        if (not isinstance(entry, dict) or set(entry) != FIELDS or not isinstance(entry["document"], str)
                or not isinstance(entry["decision"], str) or not SHA256.fullmatch(str(entry["baseSha256"]))
                or not (entry["sha256"] is None or SHA256.fullmatch(str(entry["sha256"])))):
            raise GateError("API approval needs document, decision, baseSha256 and sha256 (SHA-256 hex, "
                            "sha256 null for a removal)")
        try:
            decision_records.require_scope(repo, entry, "api-breaking-change", "API approval for " + entry["document"])
        except ValueError as error:
            raise GateError(str(error)) from None
        key = (entry["document"], entry["baseSha256"], entry["sha256"])
        if key in approved:
            raise GateError("Duplicate API approval: " + entry["document"])
        approved[key] = entry["decision"]
    return approved


def tool_path(name):
    return subprocess.run([sys.executable, str(REPO / "scripts/tools.py"), "path", name],
                          check=True, capture_output=True, text=True).stdout.strip()


def openapi_state(jar, base_file, path, changelog):
    """openapi-diff result: incompatible, compatible, no_changes, or None after a failure."""
    result = subprocess.run(["java", "-jar", jar, base_file, str(path), "--state", "--markdown", str(changelog)],
                            capture_output=True, text=True)
    lines = result.stdout.strip().splitlines()
    return (lines[-1] if result.returncode == 0 and lines else None), result.stderr.strip()


def classified_changes(script, base_file, path, changelog):
    """What tools/asyncapi-diff or tools/graphql-diff makes of the change, or None after a failure."""
    result = subprocess.run(["node", script, base_file, str(path)], capture_output=True, text=True)
    if result.returncode != 0:
        return None, result.stderr.strip()
    changelog.write_text(result.stdout, encoding="utf-8")
    return json.loads(result.stdout), ""


def is_payload(path):
    """Whether an @asyncapi/diff path lies in a payload schema, which the payload rules classify."""
    return "/payload" in path or path.startswith("/components/schemas/")


def compare(source_root, report_dir, documents, base, approved, tool=tool_path):
    """Return (status, lines) for the current documents against the base contracts."""
    lines, used, status, tools = [], set(), 0, {}
    current = {Path(d).resolve().relative_to(source_root).as_posix(): Path(d) for d in documents}

    def resolved(name):
        if name not in tools:
            tools[name] = tool(name)
        return tools[name]

    def breaking(relative, base_bytes, new_sha, what):
        nonlocal status
        key = (relative, hashlib.sha256(base_bytes).hexdigest(), new_sha)
        decision = approved.get(key)
        if decision:
            used.add(key)
            lines.append(f"API {relative}: APPROVED {decision} {what}")
        else:
            status = 1
            lines.append(f"API {relative}: BREAKING {what} (DEC-002: needs a new major-version document or a "
                         f"decided approval; baseSha256 {key[1]}, sha256 {new_sha})")

    for relative, path in sorted(current.items()):
        if relative not in base:
            lines.append(f"API {relative}: new (not in the base), nothing to compare")
            continue
        content = path.read_bytes()
        new_sha = hashlib.sha256(content).hexdigest()
        document_kind, base_kind = kind(relative, content), kind(relative, base[relative])
        if document_kind != base_kind:
            breaking(relative, base[relative], new_sha, f"contract kind changed from {base_kind} to {document_kind}")
            continue
        with tempfile.NamedTemporaryFile(dir=report_dir, suffix=path.suffix, delete=False) as handle:
            handle.write(base[relative])
        try:
            if document_kind == "openapi":
                changelog = report_dir / (relative.replace("/", "_") + ".diff.md")
                state, error = openapi_state(resolved("openapi-diff"), handle.name, path, changelog)
            elif document_kind == "graphql":
                changelog = report_dir / (relative.replace("/", "_") + ".diff.json")
                changes, error = classified_changes(resolved("graphql-diff"), handle.name, path, changelog)
                state = None if changes is None else (
                    "incompatible" if changes["breaking"] else "compatible" if changes["compatible"] else "no_changes")
            else:
                changelog = report_dir / (relative.replace("/", "_") + ".diff.json")
                changes, error = classified_changes(resolved("asyncapi-diff"), handle.name, path, changelog)
                payload = changes["payload"] if changes else {"breaking": [], "compatible": []}
                state = None if changes is None else (
                    "incompatible" if changes["breaking"] or payload["breaking"]
                    else "compatible" if changes["nonBreaking"] or changes["unclassified"] or payload["compatible"]
                    else "no_changes")
        finally:
            os.unlink(handle.name)
        if state == "incompatible":
            breaking(relative, base[relative], new_sha, f"incompatible change, see {changelog}")
        elif state == "compatible":
            lines.append(f"API {relative}: compatible changes, see {changelog}")
        elif state == "no_changes":
            lines.append(f"API {relative}: no changes")
        else:
            status = 1
            lines.append(f"API {relative}: {document_kind} diff failed: {error}")
        if document_kind == "asyncapi" and changes:
            for change in payload["breaking"]:
                lines.append(f"API {relative}: payload BREAKING {change} (DEC-011)")
            for change in payload["compatible"]:
                lines.append(f"API {relative}: payload compatible {change}")
            unclassified = [path for path in changes["unclassified"] if not is_payload(path)]
            if unclassified:
                lines.append(f"API {relative}: UNCLASSIFIED changes, reported only (DEC-003; @asyncapi/diff does not "
                             f"classify them, review them for consumers): {', '.join(unclassified)}")
    for relative in sorted(set(base) - set(current)):
        breaking(relative, base[relative], None, "contract removed")
    for document, base_sha, new_sha in sorted(set(approved) - used, key=str):
        lines.append(f"API {document}: UNUSED approval ({approved[(document, base_sha, new_sha)]}), "
                     "no matching change; remove it once the change is merged")
    return status, lines


def main(argv):
    if len(argv) < 3:
        print("Usage: api-compatibility.py <services-dir> <report-dir> [document...]", file=sys.stderr)
        return 2
    source_root, report_dir = Path(argv[1]).resolve(), Path(argv[2])
    report_dir.mkdir(parents=True, exist_ok=True)
    try:
        base = base_documents(source_root, os.environ.get("API_BASE_DIR"), os.environ.get("API_BASE_REF", "origin/main"))
        approved = approvals(REPO)
    except (GateError, OSError, ValueError) as error:
        print(f"API compatibility gate failed: {error}")
        return 2
    if not argv[3:] and not base:
        status, lines = 0, [f"SKIP: No OpenAPI, AsyncAPI or GraphQL contracts under {source_root}/*/api/, and none in the base."]
    else:
        status, lines = compare(source_root, report_dir, argv[3:], base, approved)
    (report_dir / "api.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print("\n".join(lines))
    return status


if __name__ == "__main__":
    sys.exit(main(sys.argv))
