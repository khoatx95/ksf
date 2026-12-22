"""Translate fresh verifier reports into SonarQube's generic external issue format."""
import importlib.util
from pathlib import Path
import xml.etree.ElementTree as ET


def module_from(path):
    spec = importlib.util.spec_from_file_location(path.stem.replace("-", "_"), path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def external_issues(repo, sources, pmd_path, architecture_path):
    pmd = module_from(Path(__file__).with_name("pmd-report.py"))
    approved = pmd.exceptions(repo)
    allowed = {source.resolve() for source in sources}
    rules, issues = {}, []

    def add(engine, rule, filename, message, begin=None, end=None):
        source = Path(filename).resolve()
        if source not in allowed or not source.is_relative_to(repo):
            raise ValueError(f"Report source outside analysis scope: {filename}")
        identifier = engine + "-" + rule
        rules[identifier] = {
            "id": identifier, "name": rule, "engineId": engine,
            "description": f"{engine} responsibility verification: {rule}. Review the source responsibility.",
            "cleanCodeAttribute": "FOCUSED" if engine == "pmd" else "MODULAR",
            "type": "CODE_SMELL", "severity": "MAJOR",
            "impacts": [{"softwareQuality": "MAINTAINABILITY", "severity": "MEDIUM"}],
        }
        location = {"filePath": source.relative_to(repo).as_posix(), "message": message}
        if begin is not None:
            length = len(source.read_text(encoding="utf-8").splitlines())
            if not 1 <= begin <= end <= length:
                raise ValueError(f"Invalid finding line range: {filename}:{begin}-{end}")
            location["textRange"] = {"startLine": begin, "endLine": end}
        issues.append({"ruleId": identifier, "primaryLocation": location})

    root = ET.parse(pmd_path).getroot()
    if root.tag != "{" + pmd.NS["p"] + "}pmd":
        raise ValueError("Invalid PMD XML report")
    if root.findall("p:error", pmd.NS) or root.findall("p:configerror", pmd.NS):
        raise ValueError("PMD processing errors prevent a complete analysis")
    for source in root.findall("p:file", pmd.NS):
        filename = str(Path(source.attrib["name"]).resolve())
        for finding in source.findall("p:violation", pmd.NS):
            rule = finding.attrib["rule"]
            begin, end = int(finding.attrib["beginline"]), int(finding.attrib["endline"])
            message = "".join(finding.itertext()).strip()
            decision = approved.get((filename, rule, begin, end))
            if decision:
                message = f"PMD exception approved in {decision}; retained for visibility. {message}"
            add("pmd", rule, filename, message, begin, end)
    for finding in root.findall("p:suppressedviolation", pmd.NS):
        # PMD's suppressed XML has no reliable rule/line. Keep a file-level issue.
        add("pmd", "RejectedInlineSuppression", finding.attrib["filename"],
            "Rejected inline suppression: " + finding.attrib["msg"])

    root = ET.parse(architecture_path).getroot()
    if root.tag != "architecture":
        raise ValueError("Invalid architecture XML report")
    for finding in root:
        if finding.tag != "violation" or not finding.get("file"):
            raise ValueError("Architecture finding has no analyzed source: " + str(finding.attrib))
        add("archunit", "HexagonalResponsibilities", finding.attrib["file"], finding.attrib["message"])
    return {"rules": sorted(rules.values(), key=lambda rule: rule["id"]),
            "issues": sorted(issues, key=lambda issue: (issue["primaryLocation"]["filePath"],
                                                       issue["ruleId"], str(issue["primaryLocation"]))) }
