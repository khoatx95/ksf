#!/usr/bin/env python3
"""Run repository verification by hand, and the local commit-msg hook (DEC-009).

No pre-commit hook exists: GitHub Actions runs these checks on every pushed branch. The hook in
scripts/hooks calls `commit-msg`; scripts/install-hooks.sh installs it.

- pre-commit (by hand only): every check that the staged paths select, the fast tier first. The slow tier
  (builds, integration tests, ArchUnit, Trivy, test quality, SonarQube) runs only when the fast
  tier passes. When two or more slow checks would each build a service and run its tests, the
  hook builds each service once first and the checks reuse that build (scripts/prebuilt_services.py).
- commit-msg: Conventional Commits for the message file.

A pre-commit run in which every check passed is recorded with the staged tree, the checks it ran
and the SonarQube mode. For up to six hours, a run with the same fingerprint and a working tree
equal to the staged tree skips the checks. A run with a failed, stopped or skipped check is never recorded, in warning mode too.

No check runs on push.

Warning mode (DEC-012): while config/verification/mode.json says "warn", a failed check is a
warning: the slow tier runs anyway and the run exits 0
(scripts/verification_mode.py). No history of results is kept.

A check that needs Docker does not start without enough free disk space and a Docker that answers,
and every check has a time limit (scripts/resource_guard.py): a check that is not run or is stopped
has failed.

Usage:
    python3 scripts/verify-local.py pre-commit
    python3 scripts/verify-local.py commit-msg FILE
    python3 scripts/verify-local.py pre-commit --all
    python3 scripts/verify-local.py pre-commit --list PATH...

--all runs every check. --list prints the checks the paths select and runs nothing. The checks
read the working tree, so unstaged changes are reported. A missing tool or Docker fails its
check, as in CI. Exit 0: all passed, or warning mode; 1: a check failed in block mode; 2: usage
error or an invalid mode file.
"""
from dataclasses import dataclass
from fnmatch import fnmatch
import json
import os
from pathlib import Path
import re
import signal
import subprocess
import sys
import time

sys.path.insert(0, str(Path(__file__).resolve().parent))
import prebuilt_services  # noqa: E402
import resource_guard  # noqa: E402
import verification_mode as verification  # noqa: E402

REPO = Path(__file__).resolve().parents[1]
ALWAYS = ("*",)
# Git sets these for hooks; checks that run Git in other repositories must not inherit them.
HOOK_ENV = ("GIT_DIR", "GIT_INDEX_FILE", "GIT_WORK_TREE", "GIT_PREFIX", "GIT_OBJECT_DIRECTORY",
            "GIT_ALTERNATE_OBJECT_DIRECTORIES", "GIT_COMMON_DIR")


@dataclass(frozen=True)
class Check:
    name: str
    command: tuple
    triggers: tuple
    hook_env: bool = False  # needs Git's hook environment (the staged index)
    cwd: Path = None  # the repository root when None
    docker: bool = False  # needs Docker: guarded by scripts/resource_guard.py


def self_test(script, *paths, docker=False):
    return Check(f"self-test {script}", ("python3", f"scripts/{script}"), (f"scripts/{script}", *paths),
                 docker=docker)


SERVICES = ("services/*", "config/maven/*", "config/tools/*", "scripts/tools.py")

FAST = (
    Check("docs", ("python3", "scripts/check-docs.py"), ALWAYS),
    Check("prd", ("python3", "scripts/check-prd.py"), ALWAYS),
    Check("C4 model", ("python3", "scripts/check-c4.py"),
          ("knowledge/architecture/c4/*", "services/*/pom.xml", "scripts/check-c4.py", "config/tools/tools.json"),
          docker=True),
    Check("SLOs", ("python3", "scripts/check-slo.py"),
          ("services/*/slo*.yaml", "services/*/pom.xml", "scripts/check-slo.py", "config/tools/tools.json")),
    Check("principle registry", ("python3", "scripts/check-principles.py"), ALWAYS),
    Check("pattern registry", ("python3", "scripts/check-pattern-registry.py"), ALWAYS),
    Check("standards registry", ("python3", "scripts/check-standards-registry.py"), ALWAYS),
    Check("architecture registry", ("python3", "scripts/check-architecture-registry.py"), ALWAYS),
    Check("verification follow-ups", ("python3", "scripts/follow-ups.py", "--check"), ALWAYS),
    Check("staged secrets", ("scripts/check-secrets.sh", "--staged"), ALWAYS, hook_env=True),
    Check("style", ("scripts/check-style.sh",), (*SERVICES, "config/checkstyle/*", "scripts/check-style.sh")),
    Check("structure (PMD)", ("scripts/check-structure.sh",),
          (*SERVICES, "config/pmd/*", "scripts/check-structure.sh", "scripts/pmd.sh", "scripts/pmd-report.py")),
    Check("semgrep", ("scripts/check-semgrep.sh",),
          (*SERVICES, "config/semgrep/*", "scripts/check-semgrep.sh", "scripts/semgrep.sh", "scripts/semgrep-report.py"),
          docker=True),
    Check("policies", ("scripts/check-policies.sh",),
          (*SERVICES, "config/conftest/*", "config/schemas/*", "scripts/check-policies.sh",
           "scripts/services-inventory.py", "deploy/*")),
    Check("sql", ("scripts/check-sql.sh",),
          ("services/*.sql", "config/sql/*", "tools/python/*", "scripts/check-sql.sh", "scripts/sql-conventions.py")),
    Check("api", ("scripts/check-api.sh",),
          ("services/*.yaml", "services/*.yml", "services/*.json", "config/spectral/*", "tools/spectral/*",
           "tools/asyncapi-diff/*", "tools/graphql-diff/*", "scripts/check-api.sh", "scripts/api-compatibility.py")),
    self_test("test-docs.py", "scripts/check-docs.py", "scripts/decision_records.py"),
    self_test("test-prd.py", "scripts/check-prd.py", "config/prd/*", "config/schemas/prd.schema.json",
              "config/conftest/policy/prd.rego", "config/conftest/policy/prd_test.rego", "tools/prd/*"),
    self_test("test-c4.py", "scripts/check-c4.py", "knowledge/architecture/c4/*"),
    self_test("test-slo.py", "scripts/check-slo.py", "services/*/slo*.yaml"),
    self_test("test-principles.py", "scripts/check-principles.py", "config/principles/*"),
    self_test("test-pattern-registry.py", "scripts/check-pattern-registry.py", "config/patterns/*"),
    self_test("test-standards-registry.py", "scripts/check-standards-registry.py", "config/standards/*"),
    self_test("test-architecture-registry.py", "scripts/check-architecture-registry.py", "config/architecture/*"),
    self_test("test-commits.py", "scripts/check-commits.py", "config/commits/*"),
    self_test("test-secrets.py", "scripts/check-secrets.sh", "config/gitleaks/*"),
    self_test("test-style.py", "scripts/check-style.sh", "config/checkstyle/*"),
    self_test("test-pmd.py", "scripts/check-structure.sh", "scripts/pmd.sh", "scripts/pmd-report.py", "config/pmd/*"),
    self_test("test-semgrep.py", "scripts/check-semgrep.sh", "scripts/semgrep.sh", "scripts/semgrep-report.py",
              "config/semgrep/*", docker=True),
    self_test("test-policies.py", "scripts/check-policies.sh", "scripts/services-inventory.py", "config/conftest/*",
              "config/schemas/*"),
    self_test("test-sql.py", "scripts/check-sql.sh", "scripts/sql-conventions.py", "config/sql/*"),
    self_test("test-api.py", "scripts/check-api.sh", "scripts/api-compatibility.py", "config/spectral/*"),
    self_test("test-deliver-local.py", "scripts/deliver-local.py", "scripts/object_storage.py",
              "scripts/release_version.py", "scripts/changelog.py", "deploy/*", "services/*/slo-rules.yaml"),
    self_test("test-restore-drill.py", "scripts/restore-drill.py", "scripts/deliver-local.py",
              "scripts/object_storage.py"),
    self_test("test-backup.py", "scripts/backup.py", "scripts/object_storage.py", "scripts/restore-drill.py",
              "scripts/deliver-local.py", "deploy/local/compose.yaml"),
    self_test("test-hooks.py", "scripts/verify-local.py", "scripts/resource_guard.py", "scripts/hooks/*", "scripts/install-hooks.sh",
              "scripts/prebuilt_services.py", "scripts/verification_mode.py", "config/verification/*"),
    self_test("test-verification-mode.py", "scripts/verification_mode.py", "config/verification/*"),
)

BUILD = (*SERVICES, "config/standards/integration-tests.json", "scripts/check-integration-tests.py",
         "scripts/integration_tests.py", "scripts/prebuilt_services.py")

SLOW = (
    Check("integration evidence", ("python3", "scripts/check-integration-tests.py"), BUILD, docker=True),
    Check("SBOM", ("python3", "scripts/check-sbom.py"), (*BUILD, "scripts/check-sbom.py")),
    Check("architecture (ArchUnit)", ("scripts/check-architecture.sh",),
          (*SERVICES, "config/archunit/*", "tools/archunit/*", "scripts/check-architecture.sh",
           "scripts/check-architecture.py", "scripts/prebuilt_services.py")),
    Check("dependencies (Trivy)", ("scripts/check-dependencies.sh",),
          ("services/*pom.xml", "config/maven/*", "config/trivy/*", "config/tools/*",
           "scripts/check-dependencies.sh", "scripts/dependency-gate.py")),
    Check("test quality (report)", ("python3", "scripts/check-test-quality.py"),
          (*SERVICES, "config/test-quality/*", "scripts/check-test-quality.py", "scripts/prebuilt_services.py"),
          docker=True),
    Check("starter", ("python3", "scripts/check-starter.py"),
          ("starters/*", "services/factory/*", "scripts/check-starter.py", "scripts/prebuilt_services.py"),
          docker=True),
    Check("container image", ("python3", "scripts/check-image.py"),
          ("services/*/Dockerfile", "services/*/container-structure-test.yaml", ".dockerignore", "deploy/container/*",
           "scripts/check-image.py", "scripts/dependency-gate.py", "config/trivy/*", "config/tools/tools.json"),
          docker=True),
    Check("deployed service", ("python3", "scripts/test-deployed.py", "--all"),
          ("services/*E2E.java", "services/*/api/*", "scripts/test-deployed.py", "config/zap/*",
           "tools/python/schemathesis.txt", "scripts/resource_guard.py", "deploy/*"), docker=True),
    Check("duplication (report)", ("scripts/check-duplication.sh",), (*SERVICES, "scripts/check-duplication.sh")),
    Check("quality", ("python3", "scripts/check-quality.py"), (*SERVICES, "config/sonarqube/*",
                                                               "scripts/check-quality.py", "scripts/sonar_reports.py",
                                                               "scripts/prebuilt_services.py"), docker=True),
    self_test("test-architecture.py", "scripts/check-architecture.sh", "scripts/check-architecture.py",
              "config/archunit/*", "tools/archunit/*", "scripts/prebuilt_services.py"),
    self_test("test-maven-enforcer.py", "config/maven/*"),
    self_test("test-null-safety.py", "config/maven/*", "services/*pom.xml"),
    self_test("test-integration-tests.py", "scripts/check-integration-tests.py", "scripts/integration_tests.py",
              "config/standards/integration-tests.json", "scripts/prebuilt_services.py"),
    self_test("test-sbom.py", "scripts/check-sbom.py"),
    self_test("test-dependencies.py", "scripts/check-dependencies.sh", "scripts/dependency-gate.py", "config/trivy/*"),
    self_test("test-test-quality.py", "scripts/check-test-quality.py", "config/test-quality/*",
              "scripts/prebuilt_services.py"),
    self_test("test-sonarqube.py", "scripts/check-quality.py", "scripts/sonar_reports.py", "config/sonarqube/*",
              "scripts/prebuilt_services.py"),
    self_test("test-performance.py", "scripts/check-performance.sh", "config/k6/*"),
)


# Slow checks that each build a service and run its tests. When two or more are selected, the hook
# builds each service once and they reuse it.
TEST_BUILDS = ("integration evidence", "test quality (report)", "quality")


def covers(build, command):
    """Whether `build` runs everything `command` runs: the same program, and all its goals and options."""
    return tuple(build[:1]) == tuple(command[:1]) and set(command[1:]) <= set(build[1:])


def service_builds():
    """One build per service that covers every slow check's own build: the architecture build, which
    cleans, then the test-quality build. Services whose declarations do not allow it are left out;
    their checks build themselves."""
    builds = []
    for service in sorted(p for p in (REPO / "services").iterdir() if p.is_dir()):
        try:
            def command(name, *keys):
                value = json.loads((service / name).read_text(encoding="utf-8"))
                for key in keys:
                    value = value[key]
                return tuple(value)
            architecture = command("architecture.json", "buildCommand")
            tests = command("test-quality.json", "buildCommand")
            others = [command("integration-tests.json", "buildCommand"), command("sonar.json", "coverage", "buildCommand")]
        except (OSError, KeyError, TypeError, ValueError):
            continue
        if all(covers(tests, other) for other in others):
            builds += [Check(f"service build: {service.name} (clean)", architecture, (), cwd=service),
                       Check(f"service build: {service.name} (tests)", tests, (), cwd=service, docker=True)]
    return builds


def git(*args, env=None):
    result = subprocess.run(["git", "-C", str(REPO), *args], text=True, capture_output=True, env=env)
    if result.returncode != 0:
        raise RuntimeError(f"git {' '.join(args)}: {result.stderr.strip()}")
    return result.stdout


def selected(checks, paths, everything):
    """Checks whose triggers match a path. Markdown only selects the checks that always run."""
    def matches(check):
        if check.triggers == ALWAYS:
            return True
        return any(fnmatch(p, t) for p in paths if not p.endswith(".md") for t in check.triggers)
    return [c for c in checks if everything or matches(c)]


def check_env():
    return {k: v for k, v in os.environ.items() if k not in HOOK_ENV}


def on_branch():
    """Whether a branch is checked out; a local analysis is published under its name (DEC-013 K18 Q2)."""
    return subprocess.run(["git", "-C", str(REPO), "symbolic-ref", "-q", "HEAD"], capture_output=True,
                          env=check_env()).returncode == 0


def quality_gap():
    """Why the SonarQube check can only prepare the analysis, or None when it runs in full."""
    url = os.environ.get("SONAR_HOST_URL", "")
    missing = [name for name in ("SONAR_HOST_URL", "SONAR_TOKEN") if not os.environ.get(name)]
    if re.fullmatch(r"https://(sonarcloud\.io|sonarqube\.us)/?", url.strip()) and not os.environ.get(
            "SONAR_ORGANIZATION"):
        missing.append("SONAR_ORGANIZATION")
    if missing:
        return f"{', '.join(missing)} not set"
    if not on_branch():
        return "HEAD is detached, and a local analysis is published under the checked-out branch"
    return None


def quality_command(command):
    """The full SonarQube check when the connection is configured, otherwise preparation only."""
    gap = quality_gap()
    if gap is None:
        return command
    print(f"  {gap}: preparing the analysis only; server verification remains unavailable.")
    return (*command, "--prepare")


# Checks whose reports the SonarQube check reuses (prebuilt_services.hook_result): the variable
# that names each report, and the reports it writes, relative to REPO.
REPORTED = {
    "structure (PMD)": ("PMD_REPORT_FILE", ("build/reports/hooks/pmd/structure.txt",
                                            "build/reports/hooks/pmd/structure.xml")),
    "architecture (ArchUnit)": ("ARCHUNIT_REPORT_FILE", ("build/reports/hooks/architecture/architecture.xml",)),
}
RESULTS = Path("build/reports/hooks/results.json")  # relative to REPO


def record_result(check, status):
    """Record the exit code and reports of a check in this run's results file."""
    results = json.loads((REPO / RESULTS).read_text(encoding="utf-8"))
    results["checks"][check.name] = {"exit": status, "reports": [str(REPO / r) for r in REPORTED[check.name][1]]}
    (REPO / RESULTS).write_text(json.dumps(results) + "\n", encoding="utf-8")


def execute(check, command, env):
    """Exit code and output of one check; a Docker check that must not start is not run."""
    if check.docker and (problem := resource_guard.problem(REPO)):
        return 2, f"Not run: {problem}\n"
    return resource_guard.bounded(command, cwd=check.cwd or REPO, env=env, disk=REPO if check.docker else None)


def run(checks, env=None):
    """Run the checks; return the names of the failed ones. `env` adds variables for the checks."""
    logs = REPO / "build/reports/hooks"
    logs.mkdir(parents=True, exist_ok=True)
    failed = []
    for check in checks:
        print(f"- {check.name} ...", flush=True)
        command = quality_command(check.command) if check.name == "quality" else check.command
        # Self-tests run their own fixtures; the hook's build stamp and results are for the real checks only.
        extra = {} if check.name.startswith("self-test ") else dict(env or {})
        if check.name in REPORTED:
            variable, reports = REPORTED[check.name]
            (REPO / reports[0]).parent.mkdir(parents=True, exist_ok=True)
            extra[variable] = str(REPO / reports[0])
        started = time.monotonic()
        status, output = execute(check, command, {**(dict(os.environ) if check.hook_env else check_env()), **extra})
        seconds = time.monotonic() - started
        if check.name in REPORTED and (REPO / RESULTS).is_file():
            record_result(check, status)
        log = logs / (re.sub(r"[^\w.-]+", "-", check.name).strip("-") + ".log")
        log.write_text(output, encoding="utf-8")
        outcome = verification.outcome(status, repo=REPO)
        if status == 0:
            print(f"  passed ({seconds:.0f} s)", flush=True)
            continue
        failed.append(check.name)
        tail = output.splitlines()[-40:]
        label = "WARNING" if outcome == "warning" else "FAILED"
        print(f"  {label} ({seconds:.0f} s, exit {status}); full output: {log.relative_to(REPO)}")
        print("\n".join("    " + line for line in tail), flush=True)
    return failed


RESULT = Path("build/reports/hooks/last-pass.json")  # relative to REPO
REUSE_SECONDS = 6 * 3600
def fingerprint(checks):
    """What a run verifies: the staged tree, the selected checks and the SonarQube mode.

    None when the working tree differs from the staged tree, or has untracked files, because the
    checks read the working tree: such a run is never recorded or reused.
    """
    env = dict(os.environ)  # Git's hook environment names the index being committed.
    try:
        tree = git("write-tree", env=env).strip()
        untracked = git("ls-files", "--others", "--exclude-standard", env=env).strip()
    except RuntimeError:
        return None
    changed = subprocess.run(["git", "-C", str(REPO), "diff", "--quiet", tree, "--"], env=env).returncode
    if changed or untracked:
        return None
    quality = any(check.name == "quality" for check in checks)
    return {"tree": tree, "checks": sorted(check.name for check in checks), "mode": verification.mode(REPO),
            "sonarqube": ("full" if quality_gap() is None else "prepare") if quality else None}


def previous_pass(key):
    """When a passing run with this fingerprint was recorded within REUSE_SECONDS, else None."""
    try:
        record = json.loads((REPO / RESULT).read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None
    if not isinstance(record, dict) or record.get("key") != key:
        return None
    passed = record.get("passedAt")
    return passed if isinstance(passed, (int, float)) and 0 <= time.time() - passed < REUSE_SECONDS else None


def verify(paths, everything):
    """Run the selected checks, unless they all passed for exactly this content (DEC-009)."""
    fast, slow = selected(FAST, paths, everything), selected(SLOW, paths, everything)
    key = fingerprint(fast + shared_builds(slow) + slow)
    passed = previous_pass(key) if key else None
    if passed is not None:
        print(f"Already verified at {time.strftime('%H:%M', time.localtime(passed))}: the same staged content "
              f"with a clean working tree passed the same {len(key['checks'])} check(s). Skipping them.")
        return 0
    status, clean = run_tiers(fast, slow)
    if clean and key and fingerprint(fast + shared_builds(slow) + slow) == key:
        (REPO / RESULT).parent.mkdir(parents=True, exist_ok=True)
        (REPO / RESULT).write_text(json.dumps({"key": key, "passedAt": time.time()}) + "\n", encoding="utf-8")
    return status


def run_tiers(fast, slow):
    """Exit status of the run, and whether every check ran and passed."""
    (REPO / RESULTS).parent.mkdir(parents=True, exist_ok=True)
    (REPO / RESULTS).write_text(json.dumps({"started": time.time(), "checks": {}}) + "\n", encoding="utf-8")
    warn = verification.mode(REPO) == "warn"
    warnings = run(fast)
    if warnings and not warn:
        print(f"{len(warnings)} of {len(fast)} fast check(s) failed: {', '.join(warnings)}")
        if slow:
            print(f"{len(slow)} slow check(s) skipped until the fast checks pass.")
        return 1, False
    env, builds = {prebuilt_services.RESULTS_ENV: str(REPO / RESULTS)}, shared_builds(slow)
    if builds:
        stamp = REPO / "build/reports/hooks/prebuilt-services.json"
        started = time.time()
        failed = run(builds)
        if failed and not warn:
            print(f"Service build failed: {', '.join(failed)}; {len(slow)} slow check(s) skipped.")
            return 1, False
        warnings += failed
        if not failed:
            stamp.write_text(json.dumps({"started": started, "services": sorted({str(b.cwd) for b in builds})})
                             + "\n", encoding="utf-8")
            env[prebuilt_services.ENV] = str(stamp)
    warnings += run(slow, env)
    total = len(fast) + len(builds) + len(slow)
    if warnings and warn:
        print(f"{len(warnings)} of {total} check(s) failed and are reported as warnings (DEC-012 warning mode): "
              f"{', '.join(warnings)}")
        print("This run is not recorded: the next run runs the checks again.")
        return 0, False
    if warnings:
        print(f"{len(warnings)} of {total} check(s) failed: {', '.join(warnings)}")
        return 1, False
    print(f"All {total} check(s) passed.")
    return 0, True


def shared_builds(slow):
    """The shared service builds when two or more selected slow checks would each build and test."""
    return service_builds() if sum(check.name in TEST_BUILDS for check in slow) >= 2 else []


def staged_paths():
    paths = git("diff", "--cached", "--name-only", "--no-renames", "-z", env=dict(os.environ)).split("\0")
    unstaged = [p for p in git("diff", "--name-only", "-z", env=check_env()).split("\0") if p]
    if unstaged:
        print(f"Note: {len(unstaged)} tracked file(s) have unstaged changes; the checks read the working tree, "
              "so stage or stash them for exact results.")
    return [p for p in paths if p]


def main(argv):
    args = argv[1:]
    if args[:1] == ["commit-msg"] and len(args) == 2:
        result = subprocess.run(["python3", "scripts/check-commits.py", "--message", args[1]], cwd=REPO,
                                env=check_env(), text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        print(result.stdout, end="")
        if verification.outcome(result.returncode, repo=REPO) == "warning":
            print("The message breaks the convention; reported as a warning (DEC-012 warning mode).")
            return 0
        return result.returncode
    if args[:1] != ["pre-commit"]:
        print(__doc__, file=sys.stderr)
        return 2
    rest = args[1:]
    if rest[:1] == ["--list"]:
        slow = selected(SLOW, rest[1:], False)
        for check in selected(FAST, rest[1:], False) + shared_builds(slow) + slow:
            print(check.name)
        return 0
    if rest not in ([], ["--all"]):
        print(__doc__, file=sys.stderr)
        return 2
    everything = rest == ["--all"]
    print("pre-commit verification (DEC-009)", flush=True)
    return verify([] if everything else staged_paths(), everything)


if __name__ == "__main__":
    for number in (signal.SIGTERM, signal.SIGHUP):  # exit normally, so a running check is stopped too
        signal.signal(number, lambda received, _: sys.exit(128 + received))
    try:
        sys.exit(main(sys.argv))
    except (RuntimeError, verification.ModeError) as error:
        print(f"ERROR: {error}")
        sys.exit(2)
