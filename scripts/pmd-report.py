#!/usr/bin/env python3
"""Render PMD XML and enforce exact, recorded exceptions without hiding findings."""
import hashlib
import json
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

import decision_records

REPO = Path(__file__).resolve().parents[1]
NS = {"p": "http://pmd.sourceforge.net/report/2.0.0"}
FIELDS = {"file", "rule", "beginLine", "endLine", "sha256", "decision", "expires"}


def exceptions(repo):
    entries = json.loads((repo / "config/pmd/exceptions.json").read_text())
    if not isinstance(entries, list):
        raise ValueError("PMD exceptions must be an array")
    rules = {r.attrib["ref"].rsplit("/", 1)[-1]
             for ruleset in ("structure.xml", "principles.xml", "standards.xml")
             for r in ET.parse(repo / "config/pmd" / ruleset).getroot()
             if r.tag.endswith("}rule") and "ref" in r.attrib}
    approved = {}
    for entry in entries:
        if not isinstance(entry, dict) or set(entry) != FIELDS:
            raise ValueError("Invalid PMD exception fields")
        if any(not isinstance(entry[k], str) for k in ("file", "rule", "sha256", "decision", "expires")):
            raise ValueError("PMD exception text fields must be strings")
        path = (repo / entry["file"]).resolve()
        if (Path(entry["file"]).is_absolute() or not path.is_relative_to((repo / "services").resolve())
                or not path.is_file() or path.suffix != ".java"):
            raise ValueError("PMD exception must identify an existing application Java file")
        if entry["rule"] not in rules:
            raise ValueError("PMD exception must name one configured rule")
        if (type(entry["beginLine"]) is not int or type(entry["endLine"]) is not int
                or not 1 <= entry["beginLine"] <= entry["endLine"]):
            raise ValueError("PMD exception must specify a valid exact line range")
        if hashlib.sha256(path.read_bytes()).hexdigest() != entry["sha256"]:
            raise ValueError("PMD exception no longer matches file revision: " + entry["file"])
        decision_records.require_unexpired(entry, "PMD exception for " + entry["file"])
        decision_records.require_scope(repo, entry, "pmd-exception", "PMD exception")
        key = (str(path), entry["rule"], entry["beginLine"], entry["endLine"])
        if key in approved:
            raise ValueError("Duplicate PMD exception scope")
        approved[key] = entry["decision"]
    return approved


def render(xml_path, report_path, repo=REPO):
    lines = []
    status = 0
    try:
        approved = exceptions(repo)
        root = ET.parse(xml_path).getroot()
        if root.tag != "{" + NS["p"] + "}pmd":
            raise ValueError("Invalid PMD report root")
        for file in root.findall("p:file", NS):
            filename = str(Path(file.attrib["name"]).resolve())
            for finding in file.findall("p:violation", NS):
                rule = finding.attrib["rule"]
                begin, end = int(finding.attrib["beginline"]), int(finding.attrib["endline"])
                decision = approved.get((filename, rule, begin, end))
                prefix = "APPROVED " + decision + " " if decision else ""
                lines.append(f"{prefix}{filename}:{begin}:\t{rule}:\t{''.join(finding.itertext()).strip()}")
                if not decision:
                    status = 4
        for finding in root.findall("p:suppressedviolation", NS):
            # PMD 7.30's suppressed XML lacks rule and line scope. Never approve
            # by message or filename alone: use visible, unsuppressed findings.
            lines.append("REJECTED INLINE SUPPRESSION: " + finding.attrib["filename"] + ": "
                         + finding.attrib.get("suppressiontype", "") + ": " + finding.attrib["msg"])
            status = 4
        for error in list(root.findall("p:error", NS)) + list(root.findall("p:configerror", NS)):
            lines.append("PMD ERROR: " + str(error.attrib) + " " + (error.text or "").strip())
            status = 5
    except (ValueError, OSError, KeyError, ET.ParseError) as error:
        lines.append("PMD audit failed: " + str(error))
        status = 5
    report_path.write_text("\n".join(lines) + ("\n" if lines else ""), encoding="utf-8")
    return status


if __name__ == "__main__":
    sys.exit(render(Path(sys.argv[1]), Path(sys.argv[2])))
