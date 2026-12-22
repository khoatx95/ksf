#!/usr/bin/env python3
"""Print Semgrep JSON findings as `path:line:<TAB>rule:<TAB>message` lines.

Rule IDs are shown without the directory prefix Semgrep adds (config.semgrep.rules.).
Exits 1 when the report is missing or unreadable, and 2 when Semgrep reports errors (a rule that
timed out, a file it could not analyze). An incomplete scan never looks clean: scanner failures
block (DEC-008).
"""
import json
import sys


def rule_id(check_id):
    return check_id[check_id.index("kbi."):] if "kbi." in check_id else check_id


def main(path):
    try:
        with open(path, encoding="utf-8") as report:
            data = json.load(report)
    except (OSError, ValueError) as error:
        print(f"ERROR: unreadable Semgrep report {path}: {error}")
        return 1
    for result in data.get("results", []):
        print(f'{result["path"]}:{result["start"]["line"]}:\t{rule_id(result["check_id"])}:\t'
              f'{" ".join(result["extra"]["message"].split())}')
    errors = data.get("errors", [])
    for error in errors:
        print("ERROR:", str(error.get("message", error))[:300])
    if errors:
        print(f"ERROR: Semgrep could not finish the scan ({len(errors)} error(s)); an incomplete scan "
              "fails (DEC-008). On a slow host, raise SEMGREP_TIMEOUT.")
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
