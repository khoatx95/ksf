#!/usr/bin/env python3
"""Print the facts about services/ that the Conftest policies (config/conftest/policy) evaluate.

One entry per application directory:
- name, javaSources, files: top-level files (registration files);
- mavenWrapper: whether .mvn/wrapper/maven-wrapper.properties exists; gradleFiles: Gradle
  build files anywhere in the service (DEC-003 Q4);
- architecture: the parsed architecture.json, or null when it is absent or not JSON;
- contracts: OpenAPI and AsyncAPI documents under an api/ directory, with their kind;
- adapters: adapter groups with production sources, for example "in.web" or "out.persistence";
- maven: the root pom's maven-enforcer-plugin configuration, and every pom's coordinates and
  declared dependencies (to detect dependencies on another service's artifacts); the root pom's
  maven-compiler-plugin annotation processor paths and compiler arguments, with ${...} properties
  of the root pom resolved (Error Prone and NullAway, DEC-004 Q5);
- jvmConfig: the lines of .mvn/jvm.config, or null;
- packages: every production package directory and whether its package-info.java is annotated
  @NullMarked (DEC-004 Q5);
- testSources: test source files declaring JUnit test methods, with their class name and whether
  the class is abstract (DEC-004 Q2);
- patternDecisions: each architecture.json patternDecisions citation, with the problem that keeps
  it from approving the relationship (null when the record is decided and contains the scope in a
  `pattern-decision` block) (DEC-005 Q5);
- maven.root.failsafe: whether the root pom declares maven-failsafe-plugin, its goals, whether
  spring-boot-starter-parent supplies them, and settings that skip integration tests or ignore
  their failures (DEC-007 Q5);
- integrationTests: integration-tests.json (declared capabilities and the problems of the
  declaration) and the capabilities the build, code and declarations show (DEC-007 Q2, Q3);
- testCode: every test source file with its rule tags, tests tagged with a commit or rollback
  rule that run in a test-managed transaction, mocked beans of the service's own types,
  unpinned Testcontainers images and Thread.sleep calls (DEC-007 Q5, Q6), and Spring Security
  Test shortcuts that skip token decoding (DEC-008 Q3).

The top-level patternCatalog holds the pattern IDs and relationships of config/patterns/registry.json;
integrationCatalog holds the capabilities and rules of config/standards/integration-tests.json and the
behavioral rules and token rules of config/standards/security-gates.json.

Usage: services-inventory.py <services-dir>
"""
import importlib.util
import json
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

REPO = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("api_compatibility", REPO / "scripts/api-compatibility.py")
contracts_module = importlib.util.module_from_spec(spec)
sys.path.insert(0, str(REPO / "scripts"))
spec.loader.exec_module(contracts_module)
import decision_records  # noqa: E402  (scripts/ is on sys.path)
import integration_tests  # noqa: E402

EXCLUDED = {"target", "build", "node_modules", ".git"}
GRADLE = {"build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts", "gradlew"}
ADAPTER = re.compile(r"(?:^|/)adapter/(in|out)/([^/]+)/")
POM = "{http://maven.apache.org/POM/4.0.0}"
COMMENTS = re.compile(r"/\*.*?\*/|//[^\n]*", re.S)
NULL_MARKED = re.compile(r"@(?:org\.jspecify\.annotations\.)?NullMarked\b[^;]*?\bpackage\s", re.S)
TEST_ANNOTATION = re.compile(r"@(?:[\w.]+\.)?(?:Test|ParameterizedTest|RepeatedTest|TestFactory|TestTemplate)\b")


SPRING_CONFIG = re.compile(r"/src/main/resources/application[^/]*\.(ya?ml|properties)$")


def approved_bom():
    path = REPO / "config/maven/approved-bom.json"
    data = json.loads(path.read_text(encoding="utf-8")) if path.is_file() else {}
    return {key: data.get(key) for key in ("groupId", "artifactId", "version")}


def files_under(directory):
    for path in sorted(directory.rglob("*")):
        relative = path.relative_to(directory)
        if path.is_file() and not EXCLUDED.intersection(relative.parts[:-1]):
            yield relative


def text(element, path):
    found = element.find(path)
    return found.text.strip() if found is not None and found.text else None


def compiler_facts(root):
    """maven-compiler-plugin processor paths and compiler arguments, from plugins and pluginManagement."""
    properties = {child.tag.removeprefix(POM): (child.text or "").strip()
                  for child in root.findall(f"{POM}properties/*")}

    def resolve(value):
        return re.sub(r"\$\{([^}]+)\}", lambda m: properties.get(m.group(1), m.group(0)), value or "")

    plugins = root.findall(f"{POM}build/{POM}plugins/{POM}plugin") \
        + root.findall(f"{POM}build/{POM}pluginManagement/{POM}plugins/{POM}plugin")
    compilers = [p for p in plugins if text(p, f"{POM}artifactId") == "maven-compiler-plugin"]
    if not compilers:
        return None
    configurations = [c for p in compilers for c in [p.find(f"{POM}configuration")]
                      + [e.find(f"{POM}configuration") for e in p.findall(f"{POM}executions/{POM}execution")]
                      if c is not None]
    paths = sorted({":".join(resolve(text(path, f"{POM}{field}")) for field in ("groupId", "artifactId", "version"))
                    for c in configurations for path in c.findall(f"{POM}annotationProcessorPaths/{POM}path")})
    arguments = [resolve(arg.text.strip()) for c in configurations
                 for arg in c.findall(f"{POM}compilerArgs/{POM}arg") if arg.text]
    return {"processorPaths": paths, "compilerArgs": arguments}


FAILSAFE_SKIPS = ("skipITs", "skipTests", "skip", "skipExec", "testFailureIgnore")
PROPERTY_SKIPS = ("skipITs", "skipTests", "maven.test.skip", "maven.test.failure.ignore")


def failsafe_facts(root):
    """maven-failsafe-plugin in build/plugins, its goals (plugins and pluginManagement), whether
    spring-boot-starter-parent supplies the goals, and settings that skip or ignore its tests."""
    declared = [p for p in root.findall(f"{POM}build/{POM}plugins/{POM}plugin")
                if text(p, f"{POM}artifactId") == "maven-failsafe-plugin"]
    managed = [p for p in root.findall(f"{POM}build/{POM}pluginManagement/{POM}plugins/{POM}plugin")
               if text(p, f"{POM}artifactId") == "maven-failsafe-plugin"]
    executions = [e for p in declared + managed for e in p.findall(f"{POM}executions/{POM}execution")]
    configurations = [c for p in declared + managed for c in [p.find(f"{POM}configuration")]
                      + [e.find(f"{POM}configuration") for e in p.findall(f"{POM}executions/{POM}execution")]
                      if c is not None]
    skips = sorted({f"{name}={value}" for c in configurations for name in FAILSAFE_SKIPS
                    for value in [(text(c, f"{POM}{name}") or "").lower()] if value and value != "false"})
    skips += sorted({f"property {name}={value}" for name in PROPERTY_SKIPS
                     for value in [(text(root, f"{POM}properties/{POM}{name}") or "").lower()]
                     if value and value != "false"})
    return {
        "declared": bool(declared),
        "goals": sorted({g.text.strip() for e in executions for g in e.findall(f"{POM}goals/{POM}goal") if g.text}),
        "bootParent": text(root, f"{POM}parent/{POM}groupId") == "org.springframework.boot"
        and text(root, f"{POM}parent/{POM}artifactId") == "spring-boot-starter-parent",
        "skips": skips,
    }


def pom_facts(pom):
    try:
        root = ET.parse(pom).getroot()
    except ET.ParseError as error:
        return {"error": f"{pom.name}: {error}"}
    group = text(root, f"{POM}groupId") or text(root, f"{POM}parent/{POM}groupId")
    dependencies = sorted({f"{text(d, f'{POM}groupId')}:{text(d, f'{POM}artifactId')}"
                           for d in root.findall(f"{POM}dependencies/{POM}dependency")})
    runtime = sorted({f"{text(d, f'{POM}groupId')}:{text(d, f'{POM}artifactId')}"
                      for d in root.findall(f"{POM}dependencies/{POM}dependency")
                      if (text(d, f"{POM}scope") or "compile") != "test"})
    enforcer = None
    for plugin in root.findall(f"{POM}build/{POM}plugins/{POM}plugin"):
        if text(plugin, f"{POM}artifactId") == "maven-enforcer-plugin":
            executions = plugin.findall(f"{POM}executions/{POM}execution")
            configurations = [plugin.find(f"{POM}configuration")] + [e.find(f"{POM}configuration") for e in executions]
            configurations = [c for c in configurations if c is not None]
            enforcer = {
                "groupId": text(plugin, f"{POM}groupId") or "org.apache.maven.plugins",
                "version": text(plugin, f"{POM}version"),
                "goals": sorted({g.text.strip() for e in executions for g in e.findall(f"{POM}goals/{POM}goal")
                                 if g.text}),
                # Phases of the executions running enforce; the goal's default phase is validate.
                "phases": sorted({text(e, f"{POM}phase") or "validate" for e in executions
                                  if any(g.text and g.text.strip() == "enforce"
                                         for g in e.findall(f"{POM}goals/{POM}goal"))}),
                "externalRules": sorted({loc.text.strip() for c in configurations
                                         for loc in c.findall(f"{POM}rules/{POM}externalRules/{POM}location")
                                         if loc.text}),
                "skip": any((text(c, f"{POM}skip") or "").lower() == "true" for c in configurations),
                "failDisabled": any((text(c, f"{POM}fail") or "").lower() == "false" for c in configurations),
            }
    parent = root.find(f"{POM}parent")
    return {"coordinates": f"{group}:{text(root, f'{POM}artifactId')}", "dependencies": dependencies,
            "runtimeDependencies": runtime, "enforcer": enforcer, "compiler": compiler_facts(root),
            "failsafe": failsafe_facts(root),
            "parent": None if parent is None else {"groupId": text(parent, f"{POM}groupId"),
                                                   "artifactId": text(parent, f"{POM}artifactId"),
                                                   "version": text(parent, f"{POM}version")}}


def package_facts(directory, files):
    """Production package directories (any directory under src/main/java holding Java sources)."""
    packages = {}
    for relative in files:
        posix = "/" + relative.as_posix()
        if relative.suffix == ".java" and "/src/main/java/" in posix:
            packages.setdefault(relative.parent, False)
    result = []
    for folder in sorted(packages):
        info = directory / folder / "package-info.java"
        marked = info.is_file() and bool(NULL_MARKED.search(COMMENTS.sub("", info.read_text(encoding="utf-8"))))
        package = ("/" + folder.as_posix()).split("/src/main/java/", 1)[1].replace("/", ".") \
            if "/src/main/java/" in "/" + folder.as_posix() + "/" else ""
        result.append({"path": folder.as_posix(), "package": package, "nullMarked": marked})
    return result


def test_facts(directory, files):
    """Test source files that declare JUnit test methods."""
    result = []
    for relative in files:
        if relative.suffix != ".java" or "/src/test/java/" not in "/" + relative.as_posix():
            continue
        source = COMMENTS.sub("", (directory / relative).read_text(encoding="utf-8", errors="replace"))
        if TEST_ANNOTATION.search(source):
            name = relative.stem
            abstract = bool(re.search(rf"\babstract\s+(?:[\w@.]+\s+)*class\s+{re.escape(name)}\b", source))
            result.append({"path": relative.as_posix(), "name": name, "abstract": abstract})
    return result


def java_type_name(relative, marker):
    """Fully qualified name of the top-level type of a source file under `marker` (src/main/java/)."""
    posix = "/" + relative.as_posix()
    return posix.split(marker, 1)[1].removesuffix(".java").replace("/", ".") if marker in posix else None


def test_code_facts(directory, files, base_package, production_types):
    """Integration test facts of every test source file (DEC-007 Q3, Q5, Q6; DEC-008 Q3)."""
    result = []
    for relative in files:
        if relative.suffix != ".java" or "/src/test/java/" not in "/" + relative.as_posix():
            continue
        source = (directory / relative).read_text(encoding="utf-8", errors="replace")
        scanned = integration_tests.scan_test_source(source, relative.stem)
        package = scanned["package"]

        def qualified(name):
            return f"{package}.{name}" if package else name

        def own(name):
            resolved = integration_tests.resolve_type(name, package, scanned["imports"], production_types)
            return resolved if resolved and (resolved in production_types or (
                base_package and resolved.startswith(base_package + "."))) else None
        result.append({
            "path": relative.as_posix(),
            "integration": relative.stem.endswith("IT"),
            "tags": sorted({tag for test in scanned["tests"] for tag in test["tags"]}),
            "transactionalTests": [{"test": qualified(t["class"]) + (f".{t['method']}" if t["method"] else ""),
                                    "tags": next(x["tags"] for x in scanned["tests"]
                                                 if x["class"] == t["class"] and x["method"] == t["method"])}
                                   for t in scanned["transactionalTests"]],
            "mockedOwnTypes": sorted({o for o in map(own, scanned["mockedTypes"]) if o}),
            "unpinnedImages": [i for i in scanned["imageLiterals"] if integration_tests.unpinned(i)],
            "sleeps": scanned["sleeps"],
            "tokenShortcuts": scanned["tokenShortcuts"],
        })
    return result


def integration_facts(directory, architecture, contracts, adapters, poms, files, catalog, patterns):
    """integration-tests.json and the capabilities the service shows (DEC-007 Q2, Q3)."""
    config, problems = None, []
    path = directory / "integration-tests.json"
    if path.is_file():
        try:
            config = json.loads(path.read_text(encoding="utf-8"))
            problems = integration_tests.declaration_problems(REPO, catalog, directory.name, config)
        except ValueError as error:
            problems = [f"is not valid JSON: {error}"]
    sources = [COMMENTS.sub("", (directory / f).read_text(encoding="utf-8", errors="replace")) for f in files
               if f.suffix == ".java" and "/src/main/java/" in "/" + f.as_posix()]
    dependencies = {d for pom in poms.values() for d in pom.get("runtimeDependencies", [])}
    communication = architecture.get("communication", []) if isinstance(architecture, dict) else []
    detected = integration_tests.detect_capabilities(
        catalog, set(communication) if isinstance(communication, list) else set(), set(adapters), dependencies,
        integration_tests.production_annotations(sources), set(patterns), bool(contracts))
    declared = config.get("capabilities", []) if isinstance(config, dict) else []
    return {"present": path.is_file(),
            "declared": declared if isinstance(declared, list) else [],
            "problems": problems,
            "detected": detected}


def pattern_catalog():
    """Pattern IDs and relationships the declarations are checked against (DEC-005 Q5)."""
    registry = json.loads((REPO / "config/patterns/registry.json").read_text(encoding="utf-8"))
    return {"patterns": sorted(p["id"] for p in registry["patterns"]),
            "relationships": registry["relationships"]}


def pattern_decision_facts(name, architecture):
    """Each cited decision, and why it does not approve the relationship for this service."""
    citations = architecture.get("patternDecisions", []) if isinstance(architecture, dict) else []
    facts = []
    for citation in citations if isinstance(citations, list) else []:
        if not isinstance(citation, dict):
            continue
        relationship, decision = citation.get("relationship"), citation.get("decision")
        problem = None
        try:
            record = decision_records.read_decided(REPO, decision, relationship)
            scopes = [json.loads(body) for body in
                      re.findall(r"```pattern-decision\s*\n(.*?)\n```", record, re.S)]
            if {"service": name, "relationship": relationship} not in scopes:
                problem = (f"{decision} has no pattern-decision block "
                           f'{{"service": "{name}", "relationship": "{relationship}"}}')
        except ValueError as error:
            problem = str(error)
        facts.append({"relationship": relationship, "decision": decision, "problem": problem})
    return facts


def service_facts(directory, catalog=None):
    catalog = catalog or integration_tests.registry(REPO)
    files = list(files_under(directory))
    architecture = None
    if (directory / "architecture.json").is_file():
        try:
            architecture = json.loads((directory / "architecture.json").read_text(encoding="utf-8"))
        except ValueError:
            architecture = None
    contracts = []
    for relative in files:
        if contracts_module.is_candidate(relative.as_posix()):
            kind = contracts_module.kind(relative, (directory / relative).read_bytes())
            if kind:
                contracts.append({"path": relative.as_posix(), "kind": kind})
    sources = [("/" + f.as_posix()).split("/src/main/java/", 1)[1] for f in files
               if f.suffix == ".java" and "/src/main/java/" in "/" + f.as_posix()]
    adapters = {f"{m.group(1)}.{m.group(2)}" for m in map(ADAPTER.search, sources) if m}
    poms = {relative.as_posix(): pom_facts(directory / relative) for relative in files if relative.name == "pom.xml"}
    patterns = architecture.get("patterns", []) if isinstance(architecture, dict) else []
    patterns = [p for p in patterns if isinstance(p, str)] if isinstance(patterns, list) else []
    base_package = architecture.get("basePackage") if isinstance(architecture, dict) else None
    production_types = {java_type_name(f, "/src/main/java/") for f in files
                        if f.suffix == ".java" and "/src/main/java/" in "/" + f.as_posix()}
    return {
        "name": directory.name,
        "javaSources": bool(sources),
        "files": sorted(p.name for p in directory.iterdir() if p.is_file()),
        "mavenWrapper": (directory / ".mvn/wrapper/maven-wrapper.properties").is_file(),
        "gradleFiles": sorted(f.as_posix() for f in files if f.name in GRADLE),
        "architecture": architecture,
        "contracts": contracts,
        "adapters": sorted(adapters),
        "maven": {"root": poms.get("pom.xml"), "poms": poms},
        "jvmConfig": (directory / ".mvn/jvm.config").read_text(encoding="utf-8").split()
        if (directory / ".mvn/jvm.config").is_file() else None,
        "packages": package_facts(directory, files),
        "testSources": test_facts(directory, files),
        "patternDecisions": pattern_decision_facts(directory.name, architecture),
        "integrationTests": integration_facts(directory, architecture, contracts, adapters,
                                              {k: v for k, v in poms.items() if "error" not in v}, files,
                                              catalog, patterns),
        "testCode": test_code_facts(directory, files, base_package if isinstance(base_package, str) else None,
                                    production_types),
        "springConfigFiles": sorted(f.as_posix() for f in files if SPRING_CONFIG.search("/" + f.as_posix())),
    }


def main(argv):
    if len(argv) != 2:
        print(__doc__, file=sys.stderr)
        return 2
    root = Path(argv[1])
    catalog = integration_tests.registry(REPO)
    services = [service_facts(d, catalog)
                for d in sorted(p for p in root.iterdir() if p.is_dir() and not p.name.startswith("."))]
    print(json.dumps({"services": services, "patternCatalog": pattern_catalog(), "approvedBom": approved_bom(),
                      "integrationCatalog": integration_tests.catalog_facts(catalog)}, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
