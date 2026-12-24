#!/usr/bin/env python3
"""Verify the commit-msg hook and the check runner (scripts/verify-local.py, scripts/hooks, DEC-009).

- Parity: CI and the runner run the same checks and self-tests, and every workflow runs on every
  pushed branch, because no pre-commit hook exists.
- References: every script a hook check runs or names as a trigger exists.
- Selection: staged paths select the expected fast and slow checks.
- Running: a failing check fails the run and shows its output; a failing fast check skips the
  slow checks.
- Git's hook environment is not passed to the checks.
- Resource guard (scripts/resource_guard.py): a Docker check does not start on a nearly full disk
  or with a Docker that does not answer; a check is stopped, with everything it started, after the
  time limit or when free space runs low.
- The commit-msg hook checks Conventional Commits; no pre-commit or pre-push hook exists.
- The installer sets core.hooksPath.
- Warning mode (DEC-012): with "warn", failed checks are reported as warnings, the slow tier still
  runs and the run passes; no history of results is written.
- The SonarQube publishing job runs on every pushed branch unless SONAR_BRANCH names one; the
  runner runs the full SonarQube check only with a complete connection (an organization for SonarQube Cloud) and a
  checked-out branch, under whose name the analysis is published (DEC-013 K18 Q2).
"""
import contextlib
import importlib.util
import io
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import time

REPO = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("verify_local", REPO / "scripts/verify-local.py")
hooks = importlib.util.module_from_spec(spec)
spec.loader.exec_module(hooks)
# This self-test starts in block mode (DEC-012).
os.environ["KBI_VERIFICATION_MODE"] = "block"
GIT = ["git", "-c", "user.name=test", "-c", "user.email=test@example.invalid", "-c", "commit.gpgsign=false"]


def git(repo, *args):
    return subprocess.run([*GIT, "-C", str(repo), *args], text=True, capture_output=True, check=True).stdout.strip()


def names(*paths):
    return {c.name for c in hooks.selected(hooks.FAST + hooks.SLOW, list(paths), False)}


def expect(condition, message):
    if not condition:
        raise AssertionError(message)


# Parity with CI and existing references.
all_checks = hooks.FAST + hooks.SLOW
commands = {part for check in all_checks for part in check.command if part.startswith("scripts/")}
workflows = "\n".join(p.read_text(encoding="utf-8") for p in (REPO / ".github/workflows").glob("*.yml"))
ci_scripts = set(re.findall(r"scripts/(?:check|test)-[\w-]+\.(?:py|sh)|scripts/follow-ups\.py", workflows))
missing = sorted(ci_scripts - commands - {"scripts/check-commits.py", "scripts/test-hooks.py"})
expect(not missing, f"CI runs checks that the runner does not run: {missing}")
unverified = sorted(commands - ci_scripts)
expect(not unverified, f"No workflow runs: {unverified}")
expect("scripts/test-hooks.py" in workflows, "CI must run this self-test")
# GitHub replaces the pre-commit hook, so every workflow must run on every pushed branch.
for workflow in (REPO / ".github/workflows").glob("*.yml"):
    expect("  push:\n    branches: ['**']\n" in workflow.read_text(encoding="utf-8"),
           f"{workflow.name} must run on every pushed branch")
quality = (REPO / ".github/workflows/centralized-quality.yml").read_text(encoding="utf-8")
expect("(!vars.SONAR_BRANCH || github.ref_name == vars.SONAR_BRANCH)" in quality,
       "The SonarQube job must run on every pushed branch unless SONAR_BRANCH names one")
for check in all_checks:
    for part in [p for p in check.command if p.startswith("scripts/")] + \
            [t for t in check.triggers if "*" not in t and "?" not in t]:
        expect((REPO / part).is_file(), f"{check.name}: {part} does not exist")
path = REPO / "scripts/hooks/commit-msg"
expect(os.access(path, os.X_OK) and "verify-local.py\" commit-msg" in path.read_text(), "commit-msg hook wiring")
expect([p.name for p in (REPO / "scripts/hooks").iterdir()] == ["commit-msg"],
       "Only the commit-msg hook exists; no checks run before a commit or on push")

# Selection.
always = {c.name for c in hooks.FAST if c.triggers == hooks.ALWAYS}
expect(names("knowledge/decisions/DEC-001.md") == always, "Markdown runs only the always-checks")
expect(names("services/orders/README.md") == always, "Markdown in a service runs only the always-checks")
java = names("services/orders/src/main/java/com/kbi/orders/App.java")
expect({"style", "structure (PMD)", "semgrep", "policies", "integration evidence", "SBOM", "architecture (ArchUnit)",
        "test quality (report)", "quality"} <= java and "sql" not in java, f"Java change: {java}")
expect("sql" in names("services/orders/src/main/resources/db/migration/V1__init.sql"), "SQL change")
expect("self-test test-semgrep.py" in names("config/semgrep/rules/java.yaml"), "Semgrep rule change")
expect("dependencies (Trivy)" in names("services/orders/pom.xml"), "A POM change runs Trivy")

# SonarQube: the full check needs URL and token, an organization for SonarQube Cloud, and a checked-out
# branch, under whose name the analysis is published (DEC-013 K18 Q2).
complete = {"SONAR_HOST_URL": "https://sonarcloud.io", "SONAR_TOKEN": "t", "SONAR_ORGANIZATION": "kbi"}
real_on_branch = hooks.on_branch
for environment, branch, full in (({}, True, False),
                                  ({"SONAR_HOST_URL": "https://sonar.example", "SONAR_TOKEN": "t"}, True, True),
                                  ({"SONAR_HOST_URL": "https://sonarcloud.io", "SONAR_TOKEN": "t"}, True, False),
                                  (complete, True, True), (complete, False, False)):
    saved = {k: os.environ.pop(k) for k in ("SONAR_HOST_URL", "SONAR_TOKEN", "SONAR_ORGANIZATION") if k in os.environ}
    os.environ.update(environment)
    hooks.on_branch = lambda checked_out=branch: checked_out
    output = io.StringIO()
    with contextlib.redirect_stdout(output):
        command = hooks.quality_command(("python3", "scripts/check-quality.py"))
    hooks.on_branch = real_on_branch
    for key in environment:
        del os.environ[key]
    os.environ.update(saved)
    expect(("--prepare" not in command) == full, f"quality command for {environment}, branch={branch}: {command}")
    expect(branch or "HEAD is detached" in output.getvalue(), output.getvalue())
expect(isinstance(real_on_branch(), bool), "on_branch reads the repository's HEAD")

# Resource guard: what keeps a Docker check from starting, and what stops a running check.
guard = hooks.resource_guard


def no_reply(command, **_):
    raise subprocess.TimeoutExpired(command, 1)


def answers(code):
    return lambda command, **_: subprocess.CompletedProcess(command, code)


real_free = guard.free_gb
guard.free_gb = lambda path: 100.0
expect(guard.problem(REPO, run=answers(0)) is None, "enough space and an answering Docker")
expect("not running" in guard.problem(REPO, run=answers(1)), "Docker stopped")
expect("did not answer" in guard.problem(REPO, run=no_reply), "Docker hung")
guard.free_gb = lambda path: 2.1
expect("2.1 GB free" in guard.problem(REPO, run=answers(0)), "nearly full disk")
ran = hooks.execute(hooks.Check("heavy", ("echo", "ran"), (), docker=True), ("echo", "ran"), dict(os.environ))
expect(ran[0] == 2 and ran[1].startswith("Not run:"), f"a Docker check does not start on a full disk: {ran}")
light = hooks.execute(hooks.Check("light", ("echo", "ran"), ()), ("echo", "ran"), dict(os.environ))
expect(light == (0, "ran\n"), f"other checks still run: {light}")

with tempfile.TemporaryDirectory() as directory:
    marker = Path(directory) / "marker"
    # The child of the command would write the marker if it outlived the command.
    lingering = ("sh", "-c", f'echo started; (sleep 2; touch "{marker}") & wait')
    guard.free_gb = lambda path: 0.5
    status, output = guard.bounded(lingering, directory, dict(os.environ), disk=directory, poll=0.2)
    expect(status == guard.TIMED_OUT and "started" in output and "free on the disk" in output, output)
    os.environ["KBI_CHECK_TIMEOUT"] = "0.5"
    status, output = guard.bounded(lingering, directory, dict(os.environ))
    del os.environ["KBI_CHECK_TIMEOUT"]
    expect(status == guard.TIMED_OUT and "time limit" in output, output)
    time.sleep(2.5)
    expect(not marker.exists(), "what a stopped check started is stopped too")
guard.free_gb = real_free

# The checks that run containers are guarded.
docker_checks = {c.name for c in hooks.FAST + hooks.SLOW if c.docker}
expect({"C4 model", "semgrep", "integration evidence", "test quality (report)", "container image",
        "deployed service", "quality", "self-test test-semgrep.py"} <= docker_checks, docker_checks)
expect(all(b.docker for b in hooks.service_builds() if b.name.endswith("(tests)")), "test builds use Testcontainers")

# Shared service build (DEC-009): the real declarations allow one build per service, the clean
# architecture build and then the test-quality build, which covers the slow checks' own builds.
expect(all(b.cwd.parent == REPO / "services" for b in hooks.service_builds()), "the repository's services build")
with tempfile.TemporaryDirectory() as directory:
    fixture = Path(directory)
    declarations = {
        "architecture.json": {"buildCommand": ["./mvnw", "--batch-mode", "clean", "process-classes"]},
        "test-quality.json": {"buildCommand": ["./mvnw", "--batch-mode", "verify", "org.pitest:pitest-maven:mutationCoverage"]},
        "integration-tests.json": {"buildCommand": ["./mvnw", "--batch-mode", "verify"]},
        "sonar.json": {"coverage": {"buildCommand": ["./mvnw", "--batch-mode", "verify"]}},
    }
    for name in ("billing", "orders", "undeclared"):
        (fixture / "services" / name).mkdir(parents=True)
        for file, content in declarations.items() if name != "undeclared" else ():
            (fixture / "services" / name / file).write_text(json.dumps(content), encoding="utf-8")
    real_repo, hooks.REPO = hooks.REPO, fixture
    try:
        builds = hooks.service_builds()
        expect(hooks.shared_builds(hooks.selected(hooks.SLOW, ["services/orders/src/main/java/com/kbi/orders/App.java"], False)),
               "A Java change shares one service build")
    finally:
        hooks.REPO = real_repo
# Every service under services/ with its declarations gets its two builds, in directory order.
expect([b.name for b in builds] == [f"service build: {name} ({step})" for name in ("billing", "orders")
                                    for step in ("clean", "tests")], builds)
expect("clean" in builds[0].command and builds[0].cwd == fixture / "services/billing", builds)
expect(hooks.covers(("./mvnw", "-B", "verify", "pit"), ("./mvnw", "-B", "verify"))
       and not hooks.covers(("./mvnw", "verify"), ("./mvnw", "verify", "site"))
       and not hooks.covers(("mvn", "verify"), ("./mvnw", "verify")), "covers")
expect(not hooks.shared_builds(hooks.selected(hooks.SLOW, ["config/standards/integration-tests.json"], False)),
       "A single test-running check builds itself")

# Running: failures are reported with their output, and Git's hook environment is removed.
with tempfile.TemporaryDirectory(prefix="kbi hooks ") as temporary:
    base = Path(temporary)
    hooks.REPO = base
    output = io.StringIO()
    os.environ["GIT_INDEX_FILE"] = str(base / "index")
    with contextlib.redirect_stdout(output):
        failed = hooks.run([
            hooks.Check("passes", ("true",), hooks.ALWAYS),
            hooks.Check("fails", ("sh", "-c", "echo boom-output; exit 3"), hooks.ALWAYS),
            hooks.Check("hook env", ("sh", "-c", 'test -z "${GIT_INDEX_FILE:-}"'), hooks.ALWAYS),
        ])
    del os.environ["GIT_INDEX_FILE"]
    text = output.getvalue()
    expect(failed == ["fails"] and "boom-output" in text, text)

    # Tiers: a failing fast check skips the slow ones; passing fast checks let them run.
    marker = base / "slow-ran"
    hooks.SLOW = (hooks.Check("slow", ("touch", str(marker)), hooks.ALWAYS),)
    for fast_command, status, ran in ((("false",), 1, False), (("true",), 0, True)):
        hooks.FAST = (hooks.Check("fast", fast_command, hooks.ALWAYS),)
        marker.unlink(missing_ok=True)
        output = io.StringIO()
        with contextlib.redirect_stdout(output):
            result = hooks.verify([], False)
        text = output.getvalue()
        expect(result == status and marker.exists() == ran, f"tiers {fast_command}: {text}")
        expect(ran or "1 slow check(s) skipped until the fast checks pass" in text, text)

    # Warning mode (DEC-012): a failing fast check is a warning, the slow tier still runs, and the
    # hook passes.
    os.environ["KBI_VERIFICATION_MODE"] = "warn"
    hooks.FAST = (hooks.Check("fast", ("sh", "-c", "echo finding-line; exit 5"), hooks.ALWAYS),)
    marker.unlink(missing_ok=True)
    output = io.StringIO()
    with contextlib.redirect_stdout(output):
        result = hooks.verify([], False)
    text = output.getvalue()
    expect(result == 0 and marker.exists(), f"warning mode: {text}")
    expect("WARNING" in text and "finding-line" in text and "reported as warnings" in text, text)
    os.environ["KBI_VERIFICATION_MODE"] = "block"
    with contextlib.redirect_stdout(io.StringIO()):
        expect(hooks.verify([], False) == 1, "block mode fails again")

    # The shared build runs before the slow checks, which receive its stamp; a failed build skips them.
    seen = base / "seen-env"
    hooks.FAST = (hooks.Check("fast", ("true",), hooks.ALWAYS),)
    hooks.SLOW = tuple(hooks.Check(name, ("sh", "-c", f'echo "${{KBI_PREBUILT_SERVICES:-none}}" >> "{seen}"'),
                                   hooks.ALWAYS) for name in ("integration evidence", "quality"))
    real_service_builds = hooks.service_builds
    for build_command, status, runs in ((("true",), 0, 2), (("false",), 1, 0)):
        hooks.service_builds = lambda command=build_command: [
            hooks.Check("service build: demo (tests)", command, (), cwd=base)]
        seen.unlink(missing_ok=True)
        output = io.StringIO()
        with contextlib.redirect_stdout(output):
            result = hooks.verify([], False)
        text = output.getvalue()
        lines = seen.read_text().splitlines() if seen.exists() else []
        expect(result == status and len(lines) == runs, f"shared build {build_command}: {text} {lines}")
        if runs:
            stamp = json.loads(Path(lines[0]).read_text())
            expect(stamp["services"] == [str(base)] and stamp["started"] <= time.time(), stamp)
        else:
            expect("Service build failed" in text and "2 slow check(s) skipped" in text, text)
    hooks.SLOW = hooks.SLOW[:1]  # one test-running check builds itself, without a stamp
    seen.unlink(missing_ok=True)
    with contextlib.redirect_stdout(io.StringIO()):
        hooks.verify([], False)
    expect(seen.read_text().splitlines() == ["none"], seen.read_text())
    hooks.service_builds = real_service_builds

    # PMD and ArchUnit write their reports to the hook's paths, their results are recorded, and the
    # slow checks receive the results file, so the SonarQube check can reuse them.
    received = base / "received-results"
    hooks.FAST = (hooks.Check("structure (PMD)", ("sh", "-c", 'echo summary > "$PMD_REPORT_FILE"; '
                                                   'echo "<pmd/>" > "${PMD_REPORT_FILE%.txt}.xml"; exit 4'),
                              hooks.ALWAYS),)
    hooks.SLOW = ()
    with contextlib.redirect_stdout(io.StringIO()):
        hooks.verify([], False)
    pmd = json.loads((base / hooks.RESULTS).read_text())["checks"]["structure (PMD)"]
    expect(pmd["exit"] == 4 and all(Path(r).is_file() for r in pmd["reports"]), pmd)
    hooks.FAST = (hooks.Check("structure (PMD)", ("sh", "-c", 'echo ok > "$PMD_REPORT_FILE"; '
                                                   'echo "<pmd/>" > "${PMD_REPORT_FILE%.txt}.xml"'), hooks.ALWAYS),)
    hooks.SLOW = (hooks.Check("duplication (report)", ("sh", "-c", f'echo "$KBI_HOOK_RESULTS" > "{received}"'),
                              hooks.ALWAYS),)
    with contextlib.redirect_stdout(io.StringIO()):
        hooks.verify([], False)
    results = Path(received.read_text().strip())
    # Self-tests get neither the build stamp nor the results: they run their own fixtures.
    hooks.SLOW = (hooks.Check("self-test fixture", ("sh", "-c", f'echo "${{KBI_HOOK_RESULTS:-none}}" > "{received}"'),
                              hooks.ALWAYS),)
    with contextlib.redirect_stdout(io.StringIO()):
        hooks.verify([], False)
    expect(received.read_text().strip() == "none", received.read_text())
    expect(results == base / hooks.RESULTS, received.read_text())
    expect(json.loads(results.read_text())["checks"]["structure (PMD)"]["exit"] == 0, results.read_text())
    hooks.REPO = REPO

    # Reuse (DEC-009): a passing run is recorded with the staged tree, the checks and the SonarQube
    # mode; the same fingerprint with a clean working tree skips the checks. Anything else runs them.
    repo = base / "reuse"
    repo.mkdir()
    git(repo, "init", "-q")
    (repo / ".gitignore").write_text("build/\n")
    (repo / "a.txt").write_text("one\n")
    git(repo, "add", "-A")
    git(repo, "commit", "-q", "-m", "chore: start")
    (repo / "a.txt").write_text("two\n")
    git(repo, "add", "a.txt")
    runs = repo / "build/runs"
    hooks.REPO = repo
    hooks.SLOW = ()
    hooks.FAST = (hooks.Check("count", ("sh", "-c", f'echo run >> "{runs}"'), hooks.ALWAYS),)

    def verify_counting(label, expect_run, status=0):
        before = len(runs.read_text().splitlines()) if runs.exists() else 0
        output = io.StringIO()
        with contextlib.redirect_stdout(output):
            result = hooks.verify([], False)
        after = len(runs.read_text().splitlines()) if runs.exists() else 0
        expect(result == status and (after > before) == expect_run, f"reuse, {label}: {output.getvalue()}")
        return output.getvalue()

    verify_counting("first run", True)
    expect(not (repo / "verification").exists(), "pre-commit writes no history")
    expect("Already verified" in verify_counting("same content", False), "a repeated run is skipped")
    (repo / "a.txt").write_text("three\n")  # unstaged change: the checks would read other content
    verify_counting("unstaged change", True)
    verify_counting("unstaged change again", True)
    git(repo, "add", "a.txt")
    verify_counting("newly staged content", True)
    (repo / "new.txt").write_text("untracked\n")
    verify_counting("untracked file", True)
    (repo / "new.txt").unlink()
    verify_counting("clean again", False)
    hooks.FAST = (*hooks.FAST, hooks.Check("second", ("true",), hooks.ALWAYS))
    verify_counting("other checks", True)
    record = json.loads((repo / hooks.RESULT).read_text())
    record["passedAt"] -= hooks.REUSE_SECONDS + 1
    (repo / hooks.RESULT).write_text(json.dumps(record))
    verify_counting("expired record", True)
    hooks.FAST = (hooks.Check("count", ("sh", "-c", f'echo run >> "{runs}"; exit 1'), hooks.ALWAYS),)
    verify_counting("failing run", True, 1)
    verify_counting("failing run is never recorded", True, 1)
    real_gap = hooks.quality_gap
    hooks.FAST = (hooks.Check("quality", ("sh", "-c", f'echo run >> "{runs}"'), hooks.ALWAYS),)
    hooks.quality_gap = lambda: "SONAR_TOKEN not set"
    verify_counting("SonarQube prepared", True)
    hooks.quality_gap = lambda: None
    verify_counting("SonarQube now in full", True)
    hooks.quality_gap = real_gap
    # Warning mode: a run with a warning lets the commit go on but is never recorded, so the checks
    # run again; a clean run is recorded and reused as in block mode.
    hooks.FAST = (hooks.Check("count", ("sh", "-c", f'echo run >> "{runs}"; exit 1'), hooks.ALWAYS),)
    os.environ["KBI_VERIFICATION_MODE"] = "warn"
    expect("not recorded" in verify_counting("warning run", True), "a warning run says it is not recorded")
    verify_counting("warning run is never recorded", True)
    hooks.FAST = (hooks.Check("count", ("sh", "-c", f'echo run >> "{runs}"'), hooks.ALWAYS),)
    verify_counting("clean run in warning mode", True)
    expect("Already verified" in verify_counting("clean run again", False), "a clean run is reused")
    os.environ["KBI_VERIFICATION_MODE"] = "block"
    hooks.REPO = REPO

    # commit-msg through the real hook entry point.
    for text, mode, status in (("feat(hooks): check messages\n", "block", 0), ("Add hooks\n", "block", 1),
                               ("Add hooks\n", "warn", 0)):
        message = base / "MSG"
        message.write_text(text)
        result = subprocess.run(["python3", str(REPO / "scripts/verify-local.py"), "commit-msg", str(message)],
                                text=True, capture_output=True, env={**os.environ, "KBI_VERIFICATION_MODE": mode})
        expect(result.returncode == status, f"commit-msg {text!r} {mode}: {result.returncode}\n{result.stdout}")
        if mode == "warn":
            expect("reported as a warning" in result.stdout, result.stdout)

    # The installer sets and unsets core.hooksPath of its own clone.
    clone = base / "clone"
    (clone / "scripts").mkdir(parents=True)
    git(clone, "init", "-q")
    shutil.copy(REPO / "scripts/install-hooks.sh", clone / "scripts")
    shutil.copytree(REPO / "scripts/hooks", clone / "scripts/hooks")
    subprocess.run([str(clone / "scripts/install-hooks.sh")], check=True, capture_output=True)
    expect(git(clone, "config", "core.hooksPath") == "scripts/hooks", "installer sets core.hooksPath")
    subprocess.run([str(clone / "scripts/install-hooks.sh"), "--uninstall"], check=True, capture_output=True)
    expect(subprocess.run(["git", "-C", str(clone), "config", "core.hooksPath"]).returncode == 1, "uninstall")

print("Hook checks passed: warning mode without a history (DEC-012), CI parity on every branch, references, path selection, failure reporting, fast and slow tiers, "
      "the shared service build, recorded PMD and ArchUnit results, reuse of a clean run only for the same content, hook environment removal, commit-msg, no pre-commit or push hook, the installer, and the "
      "SonarQube publishing branches.")
