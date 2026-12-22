"""Integration test catalog support shared by scripts/services-inventory.py and
scripts/check-integration-tests.py (knowledge/standards/15-integration-tests.md, DEC-007), including
the behavioral rules of the security gate catalog (knowledge/standards/16-security-gates.md, DEC-008).

- registry(): config/standards/integration-tests.json merged with the capabilities, test rules and
  token rules of config/standards/security-gates.json;
- detect_capabilities(): capabilities a service's build, code and declarations show (Q2);
- scan_test_source(): rule tags, test-managed transactions and mocked beans of one test
  source file, per class and method (Q3, Q5, Q6);
- declaration_problems(): problems of services/<name>/integration-tests.json (Q2, Q3);
- required_rules(): rules a set of capabilities requires;
- evaluate(): required rules against tagged tests and Failsafe XML reports (Q3).
"""
import json
from pathlib import Path
import re
import xml.etree.ElementTree as ET

import decision_records

REPO = Path(__file__).resolve().parents[1]
RULE_ID = re.compile(r"^[A-Z]+(?:-[A-Z]+)*-\d{2,3}$")
CONFIG_KEYS = {"buildCommand", "failsafeReports", "capabilities", "notApplicable", "waivers"}
COMMENTS = re.compile(r"/\*.*?\*/|//[^\n]*", re.S)
STRINGS = re.compile(r'"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])\'')
TAG = re.compile(r'@(?:org\.junit\.jupiter\.api\.)?Tag\s*\(\s*(?:value\s*=\s*)?"([^"]*)"\s*\)')
MOCKS = ("MockitoBean", "MockitoSpyBean", "MockBean", "SpyBean")
TEST_TRANSACTIONS = ("DataJpaTest", "DataJdbcTest", "JdbcTest", "JooqTest")
CLASS_DECLARATION = re.compile(r"\b(class|interface|enum|record)\s+([A-Za-z_$][\w$]*)")
MODIFIERS = {"public", "protected", "private", "static", "final", "abstract", "synchronized", "default",
             "native", "strictfp", "transient", "volatile", "sealed", "non-sealed"}
IMAGE_LITERAL = re.compile(
    r'(?:new\s+[\w.]*Container\s*(?:<[^>()]*>)?\s*\(|DockerImageName\s*\.\s*parse\s*\()\s*"([^"]*)"')
SLEEP = re.compile(r"\bThread\s*\.\s*sleep\s*\(|\bTimeUnit\s*\.\s*\w+\s*\.\s*sleep\s*\(")
# Spring Security Test shortcuts that skip token decoding (DEC-008 Q3).
TOKEN_SHORTCUT_CALLS = re.compile(r"(?<![\w$])(jwt|opaqueToken|mockJwt|mockOpaqueToken)\s*\(\s*\)")
TOKEN_SHORTCUT_ANNOTATIONS = re.compile(r"@(?:[\w.]+\.)?(WithMockUser|WithUserDetails)\b")
TOKEN_DECODERS = {"JwtDecoder", "ReactiveJwtDecoder", "OpaqueTokenIntrospector", "ReactiveOpaqueTokenIntrospector"}


def registry(repo=REPO):
    """The integration test catalog with the security catalog's capabilities, test rules (which carry
    `gate` and `capabilities` instead of `category`) and token rules merged in."""
    catalog = json.loads((repo / "config/standards/integration-tests.json").read_text(encoding="utf-8"))
    security = json.loads((repo / "config/standards/security-gates.json").read_text(encoding="utf-8"))
    catalog["capabilities"] = {**catalog["capabilities"], **security["capabilities"]}
    catalog["rules"] = catalog["rules"] + [r for r in security["rules"] if r["kind"] == "test"]
    catalog["tokenRules"] = security["tokenRules"]
    return catalog


def catalog_facts(catalog):
    """The parts of the registry the Conftest policies need."""
    return {"capabilities": sorted(catalog["capabilities"]),
            "rules": {r["id"]: {"conditional": r["conditional"], "category": r.get("category", r.get("gate"))}
                      for r in catalog["rules"]},
            "transactionRules": catalog["transactionRules"],
            "tokenRules": catalog.get("tokenRules", [])}


def aliases(catalog):
    """{rule: set of rule IDs whose tagged tests count for it}, from `sameAs` (DEC-008 Q2), transitively."""
    groups = {r["id"]: {r["id"]} for r in catalog["rules"]}
    for rule in catalog["rules"]:
        other = rule.get("sameAs")
        if other in groups:
            merged = groups[rule["id"]] | groups[other]
            for member in merged:
                groups[member] = merged
    return groups


def security_rule(rule):
    return "gate" in rule


# --- capability detection -------------------------------------------------------------------

def production_annotations(sources):
    """Simple names of annotations used in production sources (texts without comments)."""
    return {m.group(1) for text in sources for m in re.finditer(r"@(?:[\w$]+\.)*([A-Z][\w$]*)", text)}


def detect_capabilities(catalog, communication, adapters, dependencies, annotations, patterns, contracts):
    """{capability: [evidence, ...]} for each capability with evidence."""
    found = {}
    for capability, spec in catalog["capabilities"].items():
        detect = spec.get("detect", {})
        evidence = [f"communication {c}" for c in detect.get("communication", []) if c in communication]
        evidence += [f"adapter.{a}" for a in detect.get("adapters", []) if a in adapters]
        evidence += [f"dependency {d}" for d in detect.get("dependencies", []) if d in dependencies]
        evidence += [f"@{a}" for a in detect.get("annotations", []) if a in annotations]
        evidence += [f"pattern {p}" for p in detect.get("patterns", []) if p in patterns]
        if detect.get("contracts") and contracts:
            evidence.append("contracts under api/")
        if evidence:
            found[capability] = evidence
    return found


def required_rules(catalog, capabilities):
    """{rule id: rule entry} required by the capabilities (and the baseline categories). An integration
    rule applies through its category; a security rule through any of its own capabilities."""
    capabilities = set(capabilities)
    categories = {c["id"] for c in catalog["categories"]
                  if c.get("baseline") or capabilities & set(c["capabilities"])}

    def applies(rule):
        if "capabilities" in rule:
            return bool(capabilities & set(rule["capabilities"]))
        return rule["category"] in categories
    return {r["id"]: r for r in catalog["rules"] if applies(r) and set(r.get("requires", [])) <= capabilities}


# --- test sources -----------------------------------------------------------------------------

def blank(text):
    """Comments removed and string and character literals blanked, keeping offsets."""
    text = COMMENTS.sub(lambda m: re.sub(r"[^\n]", " ", m.group(0)), text)
    return STRINGS.sub(lambda m: m.group(0)[0] + " " * (len(m.group(0)) - 2) + m.group(0)[-1], text)


def matching(text, start, opening, closing):
    depth = 0
    for index in range(start, len(text)):
        if text[index] == opening:
            depth += 1
        elif text[index] == closing:
            depth -= 1
            if depth == 0:
                return index
    return len(text) - 1


def annotation_blocks(source, code):
    """(start, end, text of the annotation run) for each run of annotations in `code`."""
    blocks, index = [], 0
    while True:
        index = code.find("@", index)
        if index < 0:
            return blocks
        start = index
        while index < len(code) and code[index] == "@":
            match = re.match(r"@\s*[\w$.]+", code[index:])
            if not match or match.group(0).strip() == "@interface":
                break
            index += match.end()
            rest = re.match(r"\s*", code[index:])
            if index + rest.end() < len(code) and code[index + rest.end()] == "(":
                index = matching(code, index + rest.end(), "(", ")") + 1
            index += re.match(r"\s*", code[index:]).end()
        if index > start:
            blocks.append((start, index, source[start:index]))
        else:
            index += 1


def declared_after(code, index):
    """('class', name) or ('method', name) or ('field', type) declared after an annotation run."""
    rest = code[index:]
    position = 0
    while True:
        word = re.match(r"\s*([\w-]+)\s+", rest[position:])
        if word and word.group(1) in MODIFIERS:
            position += word.end()
            continue
        break
    rest = rest[position:]
    match = re.match(r"(class|interface|enum|record)\s+([\w$]+)", rest)
    if match:
        return "class", match.group(2), index + position
    match = re.match(r"(?:<[^>]*>\s*)?([\w$.]+(?:\s*<.*?>)?(?:\s*\[\s*\])*)\s+([\w$]+)\s*([(=;,])", rest, re.S)
    if match:
        kind = "method" if match.group(3) == "(" else "field"
        return kind, (match.group(2) if kind == "method" else re.sub(r"<.*", "", match.group(1)).strip()), \
            index + position
    match = re.match(r"([\w$]+)\s*\(", rest)  # constructor
    if match:
        return "constructor", match.group(1), index + position
    return None, None, index + position


def class_spans(code):
    """[(start, end, simple name)] of class bodies, outermost first."""
    spans = []
    for match in CLASS_DECLARATION.finditer(code):
        if code[max(0, match.start() - 1)] == "." or re.search(r"\.\s*$", code[:match.start()]):
            continue  # Foo.class literal
        brace = code.find("{", match.end())
        if brace < 0:
            continue
        spans.append((brace, matching(code, brace, "{", "}"), match.group(2)))
    return spans


def enclosing(spans, position, top):
    names = [name for start, end, name in spans if start < position < end]
    return "$".join(names) if names else top


def transactional(annotations):
    """True when the annotation run starts a test-managed transaction."""
    if re.search(rf"@(?:[\w.]+\.)?({'|'.join(TEST_TRANSACTIONS)})\b", annotations):
        disabled = re.search(r"@(?:[\w.]+\.)?Transactional\s*\([^)]*\b(NOT_SUPPORTED|NEVER)\b", annotations)
        return not disabled
    match = re.search(r"@(?:[\w.]+\.)?Transactional\b(\s*\([^)]*\))?", annotations)
    return bool(match) and not re.search(r"\b(NOT_SUPPORTED|NEVER)\b", match.group(1) or "")


def disables_transaction(annotations):
    return bool(re.search(r"@(?:[\w.]+\.)?Transactional\s*\([^)]*\b(NOT_SUPPORTED|NEVER)\b", annotations))


def scan_test_source(source, file_stem):
    """Facts of one test source file:
    package, imports, tests: [{class, method or None, tags}], transactionalTests:
    [{class, method or None}] (effective test-managed transaction), mockedTypes: [names as written],
    imageLiterals: [image], sleeps: count, tokenShortcuts: [shortcuts that skip token decoding]."""
    code = blank(source)
    package = re.search(r"^\s*package\s+([\w.]+)\s*;", code, re.M)
    package = package.group(1) if package else ""
    imports = re.findall(r"^\s*import\s+(?!static)([\w.]+(?:\.\*)?)\s*;", code, re.M)
    spans = class_spans(code)
    top = file_stem
    targets, class_tx, method_tx, mocked = [], {}, [], []
    for start, end, annotations in annotation_blocks(source, code):
        kind, name, at = declared_after(code, end)
        tags = TAG.findall(annotations)
        if kind == "class":
            owner = enclosing(spans, at, None)
            qualified = f"{owner}${name}" if owner else name
            if tags:
                targets.append({"class": qualified, "method": None, "tags": tags})
            class_tx[qualified] = ("tx" if transactional(annotations)
                                   else "off" if disables_transaction(annotations) else None)
            for mock in MOCKS:
                for types in re.findall(rf"@(?:[\w.]+\.)?{mock}\s*\(([^)]*)\)", annotations):
                    mocked += re.findall(r"([\w$.]+)\s*\.\s*class\b", types)
        elif kind == "method":
            owner = enclosing(spans, at, top)
            if tags:
                targets.append({"class": owner, "method": name, "tags": tags})
            method_tx.append((owner, name, "tx" if transactional(annotations)
                              else "off" if disables_transaction(annotations) else None))
        elif kind == "field" and re.search(rf"@(?:[\w.]+\.)?({'|'.join(MOCKS)})\b", annotations):
            mocked.append(name)

    def class_state(qualified):
        parts = qualified.split("$")
        for index in range(len(parts), 0, -1):  # innermost declaration wins
            state = class_tx.get("$".join(parts[:index]))
            if state:
                return state
        return None

    transactional_tests = []
    for target in targets:
        if target["method"] is None:
            state = class_state(target["class"])
        else:
            own = next((s for c, m, s in method_tx if c == target["class"] and m == target["method"]), None)
            state = own or class_state(target["class"])
        if state == "tx":
            transactional_tests.append({"class": target["class"], "method": target["method"]})
    return {
        "package": package,
        "imports": imports,
        "tests": targets,
        "transactionalTests": transactional_tests,
        "mockedTypes": sorted(set(mocked)),
        "imageLiterals": IMAGE_LITERAL.findall(COMMENTS.sub("", source)),
        "sleeps": len(SLEEP.findall(code)),
        "tokenShortcuts": sorted({m.group(1) + "()" for m in TOKEN_SHORTCUT_CALLS.finditer(code)}
                                 | {"@" + m.group(1) for m in TOKEN_SHORTCUT_ANNOTATIONS.finditer(code)}
                                 | {f"mocked {t}" for t in mocked if t.split(".")[-1].split("<")[0] in TOKEN_DECODERS}),
    }


def resolve_type(name, package, imports, known_types):
    """Fully qualified name of a type as written in a test source, or None when unknown.
    `known_types` holds the fully qualified names of the service's own source types."""
    simple = name.split("<")[0].strip()
    if "." in simple and simple[0].islower():
        return simple
    outer = simple.split(".")[0]
    for imported in imports:
        if imported.endswith("." + outer):
            return imported[: -len(outer)] + simple
    candidates = [f"{package}.{simple}" if package else simple] + \
        [i[:-1] + simple for i in imports if i.endswith(".*")]
    for candidate in candidates:
        if candidate in known_types:
            return candidate
    return None


def unpinned(image):
    return bool(re.fullmatch(r"(?:[^/@]*/)*[^/:@]+|.*:latest", image))


# --- declaration --------------------------------------------------------------------------------

def declaration_problems(repo, catalog, service, config):
    """Problems of an integration-tests.json beyond its schema: unknown capabilities and rules,
    not-applicable entries for unconditional rules, and waivers without an approving decision."""
    problems = []
    if not isinstance(config, dict):
        return ["must be a JSON object"]
    unknown = sorted(set(config) - CONFIG_KEYS)
    if unknown:
        problems.append(f"unknown keys {unknown}")
    rules = {r["id"]: r for r in catalog["rules"]}
    capabilities = config.get("capabilities")
    if not isinstance(capabilities, list) or not all(isinstance(c, str) for c in capabilities):
        problems.append("capabilities must be a list of capability names")
    else:
        for capability in capabilities:
            if capability not in catalog["capabilities"]:
                problems.append(f"unknown capability {capability!r}")
    reports = config.get("failsafeReports")
    if not isinstance(reports, list) or not reports or not all(
            isinstance(r, str) and r and not Path(r).is_absolute() and ".." not in Path(r).parts for r in reports):
        problems.append("failsafeReports must list report directories inside the service")
    command = config.get("buildCommand")
    if command is not None and (not isinstance(command, list) or not command
                                or not all(isinstance(a, str) and a for a in command)):
        problems.append("buildCommand must be a non-empty list of strings")
    not_applicable = config.get("notApplicable", {})
    if not isinstance(not_applicable, dict):
        problems.append("notApplicable must map rule IDs to reasons")
        not_applicable = {}
    for rule, reason in not_applicable.items():
        if rule not in rules:
            problems.append(f"notApplicable names unknown rule {rule}")
        elif not rules[rule]["conditional"]:
            problems.append(f"notApplicable cannot exempt {rule}: it applies always; "
                            "waive it with a decided record instead")
        if not isinstance(reason, str) or not reason.strip():
            problems.append(f"notApplicable {rule} needs a reason")
    waivers = config.get("waivers", [])
    if not isinstance(waivers, list):
        problems.append("waivers must be a list")
        waivers = []
    for waiver in waivers:
        if not isinstance(waiver, dict) or set(waiver) - {"expires"} != {"rule", "decision"}:
            problems.append("each waiver is {\"rule\": ..., \"decision\": ..., \"expires\": optional date}")
            continue
        problem = waiver_problem(repo, service, waiver["rule"], waiver["decision"], rules, waiver.get("expires"))
        if problem:
            problems.append(problem)
    return problems


def waiver_problem(repo, service, rule, decision, rules, expires=None):
    """Why a waiver does not approve `rule`, or None. A security rule's waiver expires (DEC-008 Q2);
    the record's integration-test-decision block repeats the scope, including the expiry date."""
    if rule not in rules:
        return f"waiver names unknown rule {rule}"
    if expires is None and security_rule(rules[rule]):
        return f"waiver of security rule {rule} needs an expiry date (DEC-008 Q2)"
    if expires is not None:
        try:
            decision_records.require_unexpired({"expires": expires}, f"waiver of {rule}")
        except ValueError as error:
            return str(error)
    try:
        record = decision_records.read_decided(repo, decision, f"waiver of {rule}")
    except ValueError as error:
        return str(error)
    scopes = []
    for body in re.findall(r"```integration-test-decision\s*\n(.*?)\n```", record, re.S):
        try:
            scopes.append(json.loads(body))
        except ValueError:
            continue
    scope = {"service": service, "rule": rule, **({"expires": expires} if expires is not None else {})}
    if scope not in scopes:
        return f"{decision} has no integration-test-decision block {json.dumps(scope)}"
    return None


# --- evidence -------------------------------------------------------------------------------------

def failsafe_results(report_dirs):
    """[(classname, name, status)] from Failsafe TEST-*.xml reports; status is passed, failed,
    error or skipped."""
    results = []
    for directory in report_dirs:
        for path in sorted(Path(directory).glob("TEST-*.xml")):
            for case in ET.parse(path).getroot().iter("testcase"):
                status = "passed"
                for child, name in (("failure", "failed"), ("error", "error"), ("skipped", "skipped")):
                    if case.find(child) is not None:
                        status = name
                        break
                results.append((case.get("classname", ""), case.get("name", ""), status))
    return results


def matches(target_class, method, classname, name):
    """Whether a report test case belongs to a tagged class or method. Nested classes appear as
    Outer$Inner; parameterized and repeated tests as name(...)[n] or name[n]."""
    if classname.replace("$", ".") != target_class.replace("$", "."):
        return False
    if method is None:
        return True
    return name == method or re.match(rf"{re.escape(method)}(\(|\[|\{{)", name) is not None


def evaluate(required, tagged, results, same=None):
    """{rule: (verdict, detail)} for each required rule; verdict is PASS or FAIL.
    `tagged`: [{class (fully qualified), method, tags}] of *IT classes. `same`: aliases(); tests
    tagged with an equivalent rule count too."""
    verdicts = {}
    for rule in sorted(required):
        accepted = (same or {}).get(rule, {rule})
        targets = [t for t in tagged if accepted & set(t["tags"])]
        if not targets:
            others = sorted(accepted - {rule})
            verdicts[rule] = ("FAIL", "no @Tag(\"%s\") test%s in an *IT class"
                              % (rule, f" (or {', '.join(others)})" if others else ""))
            continue
        cases = [(c, n, s) for c, n, s in results
                 if any(matches(t["class"], t["method"], c, n) for t in targets)]
        bad = [f"{c}.{n} {s}" for c, n, s in cases if s != "passed"]
        if not cases:
            verdicts[rule] = ("FAIL", "tagged tests did not run: "
                              + ", ".join(t["class"] + ("." + t["method"] if t["method"] else "") for t in targets))
        elif bad:
            verdicts[rule] = ("FAIL", "; ".join(bad))
        else:
            verdicts[rule] = ("PASS", f"{len(cases)} passing test(s)")
    return verdicts
