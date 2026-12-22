#!/usr/bin/env python3
"""Generate the verification follow-up record from the principle, architecture (constraints and tests),
standards (including the security gates) and pattern registries.

knowledge/follow-ups/01-verification-follow-ups.md lists every registry entry that cannot be
verified yet (states `deferred` and `not-yet-applicable`), grouped by its `trigger`
(config/follow-ups/triggers.json), and every check that runs without a gate (`report-only`).
Only the text between the generated markers is rewritten; the rest of the document is edited
by hand.

Usage:
    python3 scripts/follow-ups.py           # rewrite the generated section
    python3 scripts/follow-ups.py --check   # exit 1 when the record is out of date
"""
import json
from pathlib import Path
import sys

REPO = Path(__file__).resolve().parents[1]
DOCUMENT = REPO / "knowledge/follow-ups/01-verification-follow-ups.md"
START = "<!-- generated:start (python3 scripts/follow-ups.py) -->"
END = "<!-- generated:end -->"


def cell(text):
    return " ".join(str(text).split()).replace("|", "\\|")


def load(repo):
    triggers = json.loads((repo / "config/follow-ups/triggers.json").read_text(encoding="utf-8"))["triggers"]
    principles = json.loads((repo / "config/principles/registry.json").read_text(encoding="utf-8"))["principles"]
    constraints = json.loads((repo / "config/architecture/registry.json").read_text(encoding="utf-8"))["constraints"]
    standards = json.loads((repo / "config/standards/registry.json").read_text(encoding="utf-8"))["standards"]
    patterns = json.loads((repo / "config/patterns/registry.json").read_text(encoding="utf-8"))["patterns"]
    tests = json.loads((repo / "config/architecture/tests.json").read_text(encoding="utf-8"))["tests"]
    gates = json.loads((repo / "config/standards/security-gates.json").read_text(encoding="utf-8"))["gates"]
    items = []
    for entry in principles:
        items.append({
            "id": entry["id"], "kind": "Principle", "state": entry["state"], "trigger": entry.get("trigger"),
            "item": f"{entry['principle']} ([{entry['document'].split('/')[-1]}](../../{entry['document']}))",
            "verify": entry["catalogVerification"],
            "next": "; ".join(entry["candidateTools"]) + (f". {entry['unverified']}" if entry.get("unverified") else ""),
        })
    for entry in constraints:
        items.append({
            "id": entry["id"], "kind": "Architecture", "state": entry["state"], "trigger": entry.get("trigger"),
            "item": entry["constraint"], "verify": entry["constraint"],
            "next": entry.get("applicableWhen") or entry.get("manualReview") or "",
        })
    for entry in tests:
        items.append({
            "id": entry["id"], "kind": "Architecture test", "state": entry["state"], "trigger": entry.get("trigger"),
            "item": f"{entry['category']} ([06-architecture-tests.md](../architecture/06-architecture-tests.md))",
            "verify": entry["rule"],
            "next": "; ".join(entry["catalogTools"]) + ". "
                    + (entry.get("applicableWhen") or entry.get("unverified") or entry.get("manualReview") or ""),
        })
    for entry in standards:
        document = entry["source"]["document"]
        items.append({
            "id": entry["id"], "kind": "Standard", "state": entry["state"], "trigger": entry.get("trigger"),
            "item": f"{entry['standard']} ([{document.split('/')[-1]}](../../{document}))",
            "verify": entry["catalogRule"],
            "next": "; ".join(entry["candidateTools"]) + ". "
                    + (entry.get("applicableWhen") or entry.get("unverified") or entry.get("manualReview") or ""),
        })
    for entry in gates:
        items.append({
            "id": entry["id"], "kind": "Security gate", "state": entry["state"], "trigger": entry.get("trigger"),
            "item": f"{entry['name']} ([16-security-gates.md](../standards/16-security-gates.md))",
            "verify": entry["blocking"],
            "next": "; ".join(entry["tools"]) + ". "
                    + (entry.get("applicableWhen") or entry.get("unverified") or entry.get("manualReview") or ""),
        })
    for entry in patterns:
        document = entry["source"]["document"]
        items.append({
            "id": entry["id"], "kind": "Pattern", "state": entry["state"], "trigger": entry.get("trigger"),
            "item": f"{entry['pattern']} ([{document.split('/')[-1]}](../../{document}))",
            "verify": entry["catalogRule"],
            "next": "; ".join(entry["candidateTools"]) + ". "
                    + (entry.get("applicableWhen") or entry.get("unverified") or entry.get("manualReview") or ""),
        })
    return triggers, items


def render(repo):
    triggers, items = load(repo)
    waiting = [i for i in items if i["state"] in ("deferred", "not-yet-applicable")]
    unknown = sorted({str(i["trigger"]) for i in waiting} - set(triggers))
    if unknown:
        raise ValueError(f"Unknown or missing trigger: {', '.join(unknown)} (config/follow-ups/triggers.json)")
    kinds = ("Principle", "Architecture", "Architecture test", "Standard", "Security gate", "Pattern")
    lines = [START, "", "#### Summary", "",
             "| Trigger | Principles | Architecture constraints | Architecture tests | Standards | Security gates | "
             "Patterns |",
             "|---|---|---|---|---|---|---|"]
    for key, title in triggers.items():
        group = [i for i in waiting if i["trigger"] == key]
        if group:
            lines.append(f"| [{cell(title)}](#{key}) | "
                         + " | ".join(str(sum(i["kind"] == k for i in group)) for k in kinds) + " |")
    lines.append("| **Total** | " + " | ".join(str(sum(i["kind"] == k for i in waiting)) for k in kinds) + " |")
    for key, title in triggers.items():
        group = [i for i in waiting if i["trigger"] == key]
        if not group:
            continue
        lines += ["", f'<a id="{key}"></a>', "", f"#### {title}", "",
                  "| ID | State | Principle, constraint, test, standard, gate or pattern | Verify | Candidate tools and next step |",
                  "|---|---|---|---|---|"]
        for i in group:
            verify = "" if i["kind"] == "Architecture" else cell(i["verify"])
            lines.append(f"| `{i['id']}` | {i['state']} | {cell(i['item'])} | {verify} | {cell(i['next'])} |")
    running = [i for i in items if i["state"] == "report-only"]
    lines += ["", "#### Running without a gate", "",
              "These checks run and report, but no threshold makes them fail.", "",
              "| ID | Principle, constraint, test, standard, gate or pattern | Verify | Tools and remaining scope |",
              "|---|---|---|---|"]
    for i in running:
        lines.append(f"| `{i['id']}` | {cell(i['item'])} | {cell(i['verify'])} | {cell(i['next'])} |")
    lines += ["", END]
    return "\n".join(lines)


def updated(repo):
    text = (repo / DOCUMENT.relative_to(REPO)).read_text(encoding="utf-8")
    if text.count(START) != 1 or text.count(END) != 1:
        raise ValueError(f"{DOCUMENT.relative_to(REPO)} needs exactly one generated section")
    before, rest = text.split(START)
    after = rest.split(END)[1]
    return text, before + render(repo) + after


def main(argv):
    repo = REPO
    try:
        current, expected = updated(repo)
    except (OSError, ValueError, KeyError) as error:
        print(f"ERROR: {error}")
        return 1
    if "--check" in argv[1:]:
        if current != expected:
            print("ERROR: knowledge/follow-ups/01-verification-follow-ups.md is out of date; "
                  "run python3 scripts/follow-ups.py")
            return 1
        print("Verification follow-up record is up to date.")
        return 0
    (repo / DOCUMENT.relative_to(REPO)).write_text(expected, encoding="utf-8")
    print(f"Wrote {DOCUMENT.relative_to(REPO)}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
