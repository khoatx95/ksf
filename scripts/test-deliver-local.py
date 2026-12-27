#!/usr/bin/env python3
"""Self-test of local delivery (DEC-013 K24) and release versioning (DEC-013 K23 Q3).

- scripts/release_version.py: the bump of each commit type, the first release, tags per service,
  and commits counted only when they change the service (in a temporary Git repository).
- scripts/deliver-local.py with Docker, Cosign, the Keychain and HTTP replaced by a fake:
  build once and deploy by digest, check and sign before deploying, secrets never on a command
  line, rollback to the previous digest when the new one is unhealthy, keeping the data, no tag after a failure,
  a restore drill of the backup before deploying, and refusal with uncommitted changes, a failing image
  check or a backup that fails its drill.
"""
from contextlib import redirect_stdout
import atexit
import base64
import importlib.util
import io
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tarfile
import tempfile
from unittest.mock import patch

REPO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO / "scripts"))
import release_version as rv  # noqa: E402

spec = importlib.util.spec_from_file_location("deliver_local", REPO / "scripts/deliver-local.py")
deliver = importlib.util.module_from_spec(spec)
spec.loader.exec_module(deliver)


def expect(condition, message):
    if not condition:
        raise AssertionError(message)


# The services this repository deploys; their database networks are checked against the Compose file.
DEPLOYED = dict(deliver.SERVICES)
# A fixture service: no real service needs to exist for the delivery steps to be tested.
DEMO = {
    "image": "DEMO_IMAGE",
    "secrets": {"DEMO_DB_PASSWORD": "password", "DEMO_DB_RUNTIME_PASSWORD": "password",
                "DEMO_SIGNING_KEY": "rsa", "DEMO_TOKEN_KEY": "ec", "DEMO_DATA_KEY": "aes256"},
    "optional": ["DEMO_RETIRED_KEYS"],
    "settings": {"DEMO_ADMIN_USERNAME": "operator"},
    "public": {"DEMO_VERIFYING_KEY": "DEMO_SIGNING_KEY"},
    "sbom": "/app/META-INF/sbom/application.cdx.json",
    "health": "http://127.0.0.1:18080/actuator/health",
    "smoke": ["http://127.0.0.1:18080/actuator/health/readiness"],
    "database": {"container": "demo-db", "name": "demo", "owner": "demo", "ownerSecret": "DEMO_DB_PASSWORD",
                 "runtime": "demo_app", "runtimeSecret": "DEMO_DB_RUNTIME_PASSWORD", "backups": "demo-db-backups",
                 "network": "demo-data"},
}
FIXTURE = Path(tempfile.mkdtemp(prefix="kbi delivery "))
atexit.register(shutil.rmtree, FIXTURE, True)
(FIXTURE / "deploy/local").mkdir(parents=True)
for monitoring in ("prometheus.yml", "alertmanager.yml", "alertmanager.tmpl"):
    (FIXTURE / "deploy/local" / monitoring).write_bytes((REPO / "deploy/local" / monitoring).read_bytes())
(FIXTURE / "services/demo").mkdir(parents=True)
(FIXTURE / "services/demo/slo-rules.yaml").write_text("groups: []\n")


# Release versions.
for subject, body, part in (("feat(demo): add sessions", "", "minor"), ("fix: off by one", "", "patch"),
                            ("perf: cache keys", "", "patch"), ("feat!: drop v1", "", "major"),
                            ("refactor(demo): move", "BREAKING CHANGE: new table", "major"),
                            ("docs: typo", "", None), ("test: more", "", None), ("Add stuff", "", None)):
    expect(rv.bump(subject, body) == part, f"bump({subject!r}) should be {part}")
expect(rv.next_version(None, "0.1.0", [("docs: x", "")]) == "0.1.0", "first release takes the pom version")
expect(rv.next_version(None, "0.1.0", []) is None, "no commits, no release")
expect(rv.next_version("1.2.3", "0.1.0", [("fix: a", ""), ("feat: b", "")]) == "1.3.0", "highest bump wins")
expect(rv.next_version("1.2.3", "0.1.0", [("fix: a", ""), ("feat!: b", "")]) == "2.0.0", "breaking is major")
expect(rv.next_version("1.2.3", "0.1.0", [("docs: a", ""), ("chore: b", "")]) is None, "nothing releasable")

with tempfile.TemporaryDirectory(prefix="kbi release ") as temporary:
    repo = Path(temporary)
    git = ["git", "-c", "user.name=test", "-c", "user.email=test@example.invalid", "-c", "commit.gpgsign=false",
           "-c", "tag.gpgsign=false", "-C", str(repo)]

    def commit(path, subject):
        (repo / path).parent.mkdir(parents=True, exist_ok=True)
        (repo / path).write_text(subject)
        subprocess.run([*git, "add", "-A"], check=True)
        subprocess.run([*git, "commit", "-q", "-m", subject], check=True)

    subprocess.run([*git, "init", "-q"], check=True)
    commit("services/demo/pom.xml", "feat(demo): start")
    (repo / "services/demo/pom.xml").write_text(
        '<project xmlns="http://maven.apache.org/POM/4.0.0"><version>0.1.0-SNAPSHOT</version></project>')
    subprocess.run([*git, "commit", "-q", "-am", "build: version"], check=True)
    expect(rv.pom_version("demo", repo=repo) == "0.1.0", "pom version without -SNAPSHOT")
    expect(rv.last_release("demo", repo=repo) == (None, None), "no release yet")
    subprocess.run([*git, "tag", "demo-v0.1.0"], check=True)
    subprocess.run([*git, "tag", "orders-v9.0.0"], check=True)
    commit("services/orders/A.java", "feat(orders): unrelated")
    commit("services/demo/B.java", "fix(demo): bug")
    tag, version = rv.last_release("demo", repo=repo)
    commits = rv.commits_since("demo", tag, repo=repo)
    expect((tag, version) == ("demo-v0.1.0", "0.1.0") and commits == [("fix(demo): bug", "")],
           f"only the service's commits since its tag: {tag} {commits}")
    expect(rv.next_version(version, "0.1.0", commits) == "0.1.1", "fix after 0.1.0 is 0.1.1")


# Delivery, with every external effect faked.
DIGEST = "localhost:5005/kbi/demo@sha256:" + "a" * 64
OLD = "localhost:5005/kbi/demo@sha256:" + "b" * 64
BESIDE = "localhost:5005/kbi/demo-worker@sha256:" + "d" * 64


class FakeShell:
    def __init__(self, dirty=False, check_status=0, healthy=True, deploy_fails=False, state=None, e2e_status=0,
                 drill_status=0):
        self.commands, self.envs, self.inputs, self.keychain = [], [], [], {}
        self.states = {"demo": dict(state or {})}
        self.dirty, self.check_status, self.is_healthy, self.deploy_fails = dirty, check_status, healthy, deploy_fails
        self.saved, self.e2e_status, self.drill_status = None, e2e_status, drill_status

    def run(self, command, env=None, input=None, check=True):
        self.commands.append(list(command))
        self.envs.append(dict(env or {}))
        self.inputs.append(input or "")
        out, code = "", 0
        joined = " ".join(map(str, command))
        if command[:2] == ["git", "status"]:
            out = " M services/demo/pom.xml" if self.dirty else ""
        elif command[:2] == ["git", "rev-parse"]:
            out = "c" * 40
        elif command[:2] == ["docker", "inspect"]:
            name = command[-1].rsplit("/", 1)[1].split(":")[0]
            out = json.dumps([DIGEST if name == "demo" else BESIDE])
        elif "check-image.py" in joined:
            code = self.check_status
        elif "test-deployed.py" in joined:
            code = self.e2e_status
        elif "restore-drill.py" in joined:
            code = self.drill_status
            out = f"Restore drill of demo: {'failed' if code else 'passed'} (1 attempt(s))\n  recovery time 0.4 s\n"
        elif command[:2] == ["docker", "run"] and "stat" in command:
            out = "997\n"
        elif command[:2] == ["docker", "create"]:
            out = "container1"
        elif command[:2] == ["docker", "cp"]:
            Path(command[3]).write_text('{"bomFormat": "CycloneDX"}')
        elif "generate-key-pair" in command:
            prefix = Path(command[command.index("--output-key-prefix") + 1])
            prefix.with_suffix(".key").write_text("PRIVATE")
            prefix.with_suffix(".pub").write_text("PUBLIC")
        elif command[0] == "openssl":
            out = "-----BEGIN PRIVATE KEY-----\nAAAA\nBBBB\n-----END PRIVATE KEY-----\n"
        elif command[:2] == ["docker", "compose"] and "demo" in command and "up" in command:
            if self.deploy_fails and (env or {}).get("DEMO_IMAGE") == DIGEST:
                code = 1
        if check and code:
            raise deliver.DeliveryError(f"{joined} failed")
        return subprocess.CompletedProcess(command, code, out, "")

    def get(self, url):
        if not self.is_healthy and self.envs and self.envs[-1].get("DEMO_IMAGE") == DIGEST:
            return 503, ""
        return 200, '{"status":"UP"}' if "health" in url else "{}"

    def tool(self, name):
        return name

    def keychain_get(self, name):
        return self.keychain.get(name)

    def keychain_set(self, name, value):
        self.keychain[name] = value

    def state(self, service):
        return self.states.get(service, {})

    def save_state(self, service, state):
        self.saved = state

    def ran(self, *parts):
        return [c for c in self.commands if all(p in c for p in parts)]


def run_delivery(sh, version="0.1.0", config=DEMO):
    output = io.StringIO()
    with patch.object(rv, "last_release", return_value=(None, None)), \
            patch.object(rv, "commits_since", return_value=[("feat(demo): x", "")]), \
            patch.object(rv, "pom_version", return_value="0.1.0"), \
            patch.object(rv, "next_version", return_value=version), \
            patch.dict(deliver.SERVICES, {"demo": config}, clear=True), \
            patch.object(deliver, "REPO", FIXTURE), redirect_stdout(output):
        try:
            return deliver.deliver("demo", sh=sh, say=print), output.getvalue()
        except deliver.DeliveryError as error:
            return error, output.getvalue()


# A service with a command line releases it as a jar beside the deployment (PRD-013 FR-007).
with_cli = FakeShell()
result, text = run_delivery(with_cli, config=DEMO | {"cli": "/app/demo-cli.jar"})
released = FIXTURE / "deploy/local/.state/releases/demo-cli-0.1.0.jar"
expect(result == 0 and released.is_file() and str(released) in text,
       f"the command line is copied out of the released image: {result}\n{text}")


# A companion is built, checked, signed and deployed with the service, and rolled back with it.
COMPANION = DEMO | {"companions": {"demo-worker": {"image": "DEMO_WORKER_IMAGE",
                                                   "dockerfile": "services/demo/worker/Dockerfile"}}}
together = FakeShell()
result, text = run_delivery(together, config=COMPANION)
expect(result == 0 and len(together.ran("docker", "build", "services/demo/worker/Dockerfile")) == 1,
       f"a companion is built once: {result}\n{text}")
expect(any("check-image.py" in str(c) and BESIDE in c and c[-1] == "demo-worker" for c in together.commands),
       "a companion's image is checked")
expect(any(c[1:2] == ["sign"] and c[-1] == BESIDE for c in together.commands), "a companion's image is signed")
expect(together.ran("--companion", f"demo-worker={BESIDE}"), "the deployed tests use the companion that is released")
up = [env for c, env in zip(together.commands, together.envs) if c[:2] == ["docker", "compose"] and "demo" in c and "up" in c]
expect(up and up[-1]["DEMO_WORKER_IMAGE"] == BESIDE and together.saved["companions"] == {"demo-worker": BESIDE},
       "a companion is deployed by digest and recorded")
earlier = BESIDE.replace("d" * 64, "e" * 64)
back = FakeShell(deploy_fails=True, state={"current": OLD, "companions": {"demo-worker": earlier}})
result, text = run_delivery(back, version="0.2.0", config=COMPANION)
up = [env for c, env in zip(back.commands, back.envs) if c[:2] == ["docker", "compose"] and "demo" in c and "up" in c]
expect(up[-1]["DEMO_IMAGE"] == OLD and up[-1]["DEMO_WORKER_IMAGE"] == earlier, "a rollback takes the companion back as well")


# A successful first delivery.
sh = FakeShell()
result, text = run_delivery(sh)
expect(result == 0, f"delivery succeeds: {result}\n{text}")
expect(len(sh.ran("docker", "build")) == 1, "the image is built once")
deploys = [i for i, c in enumerate(sh.commands) if c[:2] == ["docker", "compose"] and "demo" in c and "up" in c]
expect(len(deploys) == 1 and sh.envs[deploys[0]]["DEMO_IMAGE"] == DIGEST, "deployed by digest, not by tag")
first_deploy = deploys[0]
for step in (("check-image.py",), ("test-deployed.py", DIGEST), ("sign",), ("attest", "cyclonedx"), ("attest", "slsaprovenance1"), ("verify",),
             ("verify-attestation", "cyclonedx"), ("verify-attestation", "slsaprovenance1")):
    positions = [i for i, c in enumerate(sh.commands) if all(any(p in str(a) for a in c) for p in step)]
    expect(positions and max(positions) < first_deploy, f"{step} runs before the deployment")
tags = sh.ran("git", "tag", "demo-v0.1.0")
expect(tags and "-a" in tags[0] and "### Features" in tags[0][tags[0].index("-m") + 1],
       "the release is tagged after a successful deployment, with notes in an annotated tag")
expect(sh.saved and sh.saved["current"] == DIGEST and sh.saved["previous"] is None, f"state recorded: {sh.saved}")
secrets = [v for k, v in sh.keychain.items() if k not in ("COSIGN_PUBLIC_KEY",)]
expect(len(sh.keychain) == 8 and all(v for v in secrets), f"secrets and signing key in the Keychain: {list(sh.keychain)}")
# A public key is derived over stdin from the private key in the Keychain.
compose_envs = [env for c, env in zip(sh.commands, sh.envs) if c[:2] == ["docker", "compose"] and "up" in c]
expect(compose_envs and all(env.get("DEMO_VERIFYING_KEY") for env in compose_envs),
       "a public key is derived from a private key in the Keychain")
expect(compose_envs and all(env.get("DEMO_ADMIN_USERNAME") == "operator" and env.get("DEMO_RETIRED_KEYS") == ""
                            for env in compose_envs), "settings are passed and missing optional values are empty")
pubout = [i for i, c in enumerate(sh.commands) if c[:3] == ["openssl", "pkey", "-pubout"]]
expect(pubout and "PRIVATE KEY" in sh.inputs[pubout[0]], "the private key reaches openssl on stdin only")
expect(not any(s in str(a) for c in sh.commands for a in c for s in secrets),
       "no secret appears on a command line")
expect(sh.keychain["DEMO_SIGNING_KEY"] == "AAAABBBB", "the RSA key is stored as its Base64 body")
expect(sh.keychain["DEMO_TOKEN_KEY"] == "AAAABBBB", "the elliptic curve key is stored as its Base64 body")
expect(["openssl", "genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256"] in sh.commands,
       "an elliptic curve key is a P-256 key")
expect(all(c[1] != "push" or c[-1].startswith("localhost:5005/") for c in sh.commands if c[0] == "docker"),
       "pushes go to the local registry only")

# The database: runtime role on stdin, a backup before deploying, and the backup image of the Compose file.
provision = [i for i, (c, text) in enumerate(zip(sh.commands, sh.inputs)) if "psql" in c and "create role demo_app" in text]
backups = [i for i, c in enumerate(sh.commands) if c[:2] == ["docker", "run"] and any("pg_dump" in a for a in c)]
expect(provision and backups and max(provision + backups) < first_deploy, "role and backup come before the deployment")
expect(sh.keychain["DEMO_DB_RUNTIME_PASSWORD"] in sh.inputs[provision[0]], "the runtime password travels on stdin")
expect(sh.envs[backups[0]].get("PGPASSWORD") == sh.keychain["DEMO_DB_PASSWORD"] and "-e" in sh.commands[backups[0]]
       and "PGPASSWORD" in sh.commands[backups[0]], "pg_dump gets the owner password from the environment")
expect(any(f"kbi-local_demo-db-backups:/backups" == a for a in sh.commands[backups[0]]), "backups go to the named volume")
expect(sh.commands[backups[0]][sh.commands[backups[0]].index("--network") + 1] == "kbi-local_demo-data",
       "the backup runs on the database's own network (DEC-013 K9)")
expect(not any("pg_restore" in str(c) for c in sh.commands), "a successful delivery restores nothing")
# The restore drill (STD-DB-09, STD-REL-09) restores the backup just taken, before the deployment.
drills = [i for i, c in enumerate(sh.commands) if "restore-drill.py" in " ".join(map(str, c))]
saved_backup = sh.commands[backups[0]][-1].split("/backups/", 1)[1].split()[0]
expect(drills and backups[0] < drills[0] < first_deploy and sh.commands[drills[0]][-3:] == ["demo", "--backup", saved_backup],
       f"the drill restores the backup just taken, before the deployment: {sh.commands[drills[0]] if drills else None}")
expect(sh.envs[drills[0]] == {"DEMO_DB_PASSWORD": sh.keychain["DEMO_DB_PASSWORD"],
                              "DEMO_DB_RUNTIME_PASSWORD": sh.keychain["DEMO_DB_RUNTIME_PASSWORD"]},
       "the drill gets the database passwords, and only them, from the environment")
expect("Restore drill of demo: passed" in text, "the drill's result is reported")
compose_text = (REPO / "deploy/local/compose.yaml").read_text()
databases = re.findall(r"^\s+image: (postgres:\S+)$", compose_text, re.M)
expect(all(image == deliver.DATABASE_IMAGE for image in databases),
       f"the backup image is the database image of the Compose file: {databases}")
# Prometheus (DEC-013 K38 Q2, Q3): its files reach its volume on stdin before the deployment, then it restarts.
expect(f"image: {deliver.PROMETHEUS_IMAGE}" in compose_text, "the copy uses Prometheus's image of the Compose file")
copies = [i for i, c in enumerate(sh.commands) if c[:2] == ["docker", "run"] and "kbi-local_prometheus-config:/etc/prometheus" in c]
expect(copies and copies[0] < first_deploy, "Prometheus's configuration is copied before the deployment")
expect(copies and not any("/" in a and Path(a).is_absolute() and Path(a).exists() for a in sh.commands[copies[0]]),
       "nothing from the host is mounted for Prometheus")
archive = tarfile.open(fileobj=io.BytesIO(base64.b64decode(sh.inputs[copies[0]])))
expect(sorted(archive.getnames()) == ["prometheus.yml", "rules/demo.yaml"],
       "Prometheus gets its configuration and every service's SLO rules")
expect(archive.extractfile("rules/demo.yaml").read() == (FIXTURE / "services/demo/slo-rules.yaml").read_bytes(),
       "the rules are the generated slo-rules.yaml")
expect(any(c[-1] == "prometheus" and "--force-recreate" in c for c in sh.commands[copies[0]:]),
       "Prometheus restarts with the new files")
# Alertmanager (PRD-023 FR-003) gets its files the same way, before Prometheus sends it alerts.
expect(f"image: {deliver.ALERTMANAGER_IMAGE}" in compose_text, "the copy uses Alertmanager's image of the Compose file")
mails = [i for i, c in enumerate(sh.commands) if c[:2] == ["docker", "run"] and "kbi-local_alertmanager-config:/etc/alertmanager" in c]
expect(mails and mails[0] < copies[0], "Alertmanager's configuration is copied before that of Prometheus")
archive = tarfile.open(fileobj=io.BytesIO(base64.b64decode(sh.inputs[mails[0]])))
expect(sorted(archive.getnames()) == ["alertmanager.tmpl", "alertmanager.yml"], "Alertmanager gets its configuration and its texts")
for service, config in DEPLOYED.items():
    if "database" not in config:
        continue
    expect(f"  {config['database']['container']}:\n    image: {deliver.database_image(config['database'])}\n" in compose_text,
           f"{service}'s database is backed up and restored with its own image")
    expect(f"  {config['database']['network']}:\n    internal: true" in compose_text,
           f"{service}'s database network is declared internal in the Compose file")

# A service without a database that mounts the engine's socket (the sandbox runner).
WORKER = {key: value for key, value in DEMO.items() if key != "database"} | {"socket": True}
worker = FakeShell(state={"current": OLD})
result, text = run_delivery(worker, config=WORKER)
expect(result == 0 and not worker.ran("restore-drill.py") and not any("pg_dump" in str(c) for c in worker.commands),
       f"nothing to back up without a database\n{text}")
expect(all(env.get("DOCKER_SOCKET_GID") == "997"
           for c, env in zip(worker.commands, worker.envs) if c[:2] == ["docker", "compose"] and "up" in c),
       "the service joins the group of the engine's socket")
stopped = FakeShell(state={"current": OLD}, healthy=False)
result, text = run_delivery(stopped, config=WORKER)
expect(isinstance(result, deliver.DeliveryError) and f"roll back to {OLD}\n" in text,
       f"a rollback without a backup names none\n{text}")

# A second delivery reuses the Keychain entries.
again = FakeShell(state={"current": OLD})
again.keychain = dict(sh.keychain)
result, text = run_delivery(again, "0.2.0")
expect(result == 0 and "created" not in text and not again.ran("generate-key-pair"), "existing secrets are reused")
expect(again.saved["previous"] == OLD, "the previous digest is kept for rollback")

# An unhealthy version rolls back to the previous digest and is not tagged.
for case in ({"healthy": False}, {"deploy_fails": True}):
    failing = FakeShell(state={"current": OLD}, **case)
    result, text = run_delivery(failing)
    rollbacks = [env for c, env in zip(failing.commands, failing.envs)
                 if c[:2] == ["docker", "compose"] and "up" in c and env.get("DEMO_IMAGE") == OLD]
    expect(isinstance(result, deliver.DeliveryError) and rollbacks, f"{case}: rolled back to the previous digest\n{text}")
    expect(not failing.ran("git", "tag") and failing.saved is None, f"{case}: no tag and no new state")

# The release deployed now runs against the schema the new digest migrated, before anything is
# deployed (DEC-013 K32 Q2); the first delivery has no previous release.
second = FakeShell(state={"current": OLD})
run_delivery(second)
tests = next(c for c in second.commands if "test-deployed.py" in " ".join(map(str, c)))
expect(tests[-2:] == ["--previous", OLD], "the previous release runs against the new schema")
first = FakeShell()
run_delivery(first)
expect("--previous" not in next(c for c in first.commands if "test-deployed.py" in " ".join(map(str, c))),
       "no previous release on the first delivery")
incompatible = FakeShell(state={"current": OLD}, e2e_status=1)
result, text = run_delivery(incompatible)
expect(isinstance(result, deliver.DeliveryError) and "previous release" in str(result)
       and not any(c[:2] == ["docker", "compose"] and "up" in c and c[-1] == "demo" for c in incompatible.commands),
       f"an incompatible schema stops the delivery before deploying\n{text}")

# A rollback keeps the data: no restore, the backup stays (DEC-013 K32 Q3).
failed = FakeShell(state={"current": OLD}, healthy=False)
result, text = run_delivery(failed)
expect(isinstance(result, deliver.DeliveryError) and not any("pg_restore" in str(c) for c in failed.commands),
       f"no restore on rollback\n{text}")
expect("keeping the data" in text and "before-0.1.0.dump stays available" in text, "the backup is named for a manual restore")

# Without a previous version, a failed deployment stops the service.
failing = FakeShell(healthy=False)
result, text = run_delivery(failing)
expect(isinstance(result, deliver.DeliveryError) and failing.ran("docker", "compose", "stop", "demo"),
       f"no previous version: the service is stopped\n{text}")

# A service with more containers deploys, rolls back and stops them all, and creates its buckets.
modular = {**DEMO, "containers": ["demo-worker"], "buckets": [{"container": "demo-lake", "bucket": "demo-lake"}]}
for state in ({"current": OLD}, None):
    failing = FakeShell(healthy=False, state=state)
    result, text = run_delivery(failing, config=modular)
    moves = [c for c in failing.commands if c[:2] == ["docker", "compose"] and c[-2:] == ["demo", "demo-worker"]]
    expect(isinstance(result, deliver.DeliveryError) and len(moves) == 2, f"all containers move together\n{text}")
    expect(("stop" in moves[-1]) == (state is None), "without a previous version all of them stop")
    expect(any("s3.bucket.create -name demo-lake" in str(c) for c in failing.commands), "the bucket is created")

# Refusals before anything is built or deployed.
dirty = FakeShell(dirty=True)
result, _ = run_delivery(dirty)
expect(isinstance(result, deliver.DeliveryError) and not dirty.ran("docker"), "uncommitted changes are refused")
bad = FakeShell(check_status=1)
result, _ = run_delivery(bad)
expect(isinstance(result, deliver.DeliveryError) and not bad.ran("cosign", "sign")
       and not bad.ran("docker", "compose", "demo"), "a failing image check stops before signing and deploying")
broken = FakeShell(e2e_status=1, state={"current": OLD})
result, _ = run_delivery(broken)
expect(isinstance(result, deliver.DeliveryError) and not broken.ran("docker", "compose", "demo")
       and not broken.ran("pg_dump") and not broken.ran("git", "tag"),
       "failing end-to-end tests stop before the backup and the deployment")
unrestorable = FakeShell(drill_status=1, state={"current": OLD})
result, text = run_delivery(unrestorable)
expect(isinstance(result, deliver.DeliveryError) and "restore drill" in str(result)
       and not any(c[:2] == ["docker", "compose"] and "up" in c and c[-1] == "demo" for c in unrestorable.commands)
       and not unrestorable.ran("git", "tag"), f"a backup that fails its restore drill stops the deployment\n{text}")
# Warning mode (DEC-012): failed checks are reported as warnings, and delivery goes on.
warned = FakeShell(check_status=1, e2e_status=1, drill_status=1, state={"current": OLD})
with patch.object(deliver, "verification_mode", return_value="warn"):
    result, text = run_delivery(warned)
expect(result == 0 and warned.ran("cosign", "sign") and warned.ran("docker", "compose", "demo")
       and text.count("WARNING") == 3, f"warning mode delivers despite failed checks\n{text}")
expect(not (FIXTURE / "verification").exists(), "warning mode writes no history")
quiet = FakeShell()
result, text = run_delivery(quiet, version=None)
expect(result == 0 and not quiet.ran("docker", "build") and "nothing to release" in text, "nothing to release")

# Release notes and version consistency (DEC-013 K27 Q1).
import changelog  # noqa: E402
text = changelog.notes([("feat(demo)!: drop v1", ""), ("feat: sessions", ""), ("fix(demo): off by one", ""),
                        ("perf: cache", ""), ("docs: typo", ""), ("refactor: move", "BREAKING CHANGE: table")])
expect(text.index("### Breaking changes") < text.index("### Features") < text.index("### Fixes")
       and "- **demo:** drop v1" in text and "- move" in text and "typo" not in text and "- cache" in text,
       f"notes are grouped by kind:\n{text}")
expect(changelog.notes([("docs: only", ""), ("ci: only", "")]) == "", "no releasable commits, no notes")
with tempfile.TemporaryDirectory(prefix="kbi changelog ") as temporary:
    repo = Path(temporary)
    git = ["git", "-c", "user.name=test", "-c", "user.email=test@example.invalid", "-c", "commit.gpgsign=false",
           "-c", "tag.gpgsign=false", "-C", str(repo)]
    subprocess.run([*git, "init", "-q"], check=True)
    for path, subject, tag in (("services/demo/a", "feat(demo): start", "demo-v0.1.0"), ("services/demo/b", "fix(demo): bug", "demo-v0.1.1"),
                               ("services/demo/c", "feat(demo): more", "demo-v0.3.0")):
        (repo / path).parent.mkdir(parents=True, exist_ok=True)
        (repo / path).write_text(subject)
        subprocess.run([*git, "add", "-A"], check=True)
        subprocess.run([*git, "commit", "-q", "-m", subject], check=True)
        subprocess.run([*git, "tag", tag], check=True)
    problems = changelog.inconsistent("demo", repo=repo)
    expect(problems == ["demo-v0.3.0: the commits since demo-v0.1.1 give 0.2.0"], f"version consistency: {problems}")
    log = changelog.changelog("demo", repo=repo)
    expect(log.index("## 0.3.0") < log.index("## 0.1.1") < log.index("## 0.1.0") and "- **demo:** bug" in log,
           f"changelog newest first:\n{log}")

# Gates of scripts/test-deployed.py (DEC-013 K25 Q2).
spec = importlib.util.spec_from_file_location("test_deployed", REPO / "scripts/test-deployed.py")
deployed = importlib.util.module_from_spec(spec)
spec.loader.exec_module(deployed)


def zap_report(*alerts):
    return {"site": [{"alerts": [{"pluginid": pid, "name": name, "riskcode": risk, "instances": [{"uri": uri}]}
                                 for pid, name, risk, uri in alerts]}]}


quiet_out = []
expect(deployed.zap_gate(zap_report(("10038", "CSP", "2", "http://demo:8080/")), [], out=quiet_out.append) == [],
       "Medium ZAP alerts are reported only")
blocking = deployed.zap_gate(zap_report(("40018", "SQL Injection", "3", "http://demo:8080/api/v1/users")), [],
                             out=quiet_out.append)
expect(len(blocking) == 1 and "SQL Injection" in blocking[0], "High ZAP alerts fail")
found = zap_report(("10062", "PII Disclosure", "3", "http://demo:8080/"))
found["site"][0]["alerts"][0]["instances"][0]["evidence"] = "4111"
expect(deployed.zap_gate(found, [], out=quiet_out.append)[0].endswith("evidence: 4111"), "a High alert shows its evidence")
with tempfile.TemporaryDirectory(prefix="kbi zap ") as temporary:
    root = Path(temporary)
    entry = {"pluginId": "40018", "uri": "http://demo:8080/api/v1/users", "decision": "knowledge/decisions/DEC-999-zap.md",
             "expires": "2999-01-01"}
    (root / "knowledge/decisions").mkdir(parents=True)
    (root / entry["decision"]).write_text("# DEC-999\n\n- Status: decided\n\n```zap-exception\n"
                                          + json.dumps(entry) + "\n```\n")
    expect(deployed.zap_gate(zap_report(("40018", "SQL Injection", "3", entry["uri"])), [entry], repo=root,
                             out=quiet_out.append) == [], "a decided exception accepts a High alert")
    (root / entry["decision"]).write_text((root / entry["decision"]).read_text().replace("decided", "pending"))
    try:
        deployed.zap_gate(zap_report(("40018", "SQL Injection", "3", entry["uri"])), [entry], repo=root,
                          out=quiet_out.append)
        raise AssertionError("an exception of a pending record must be rejected")
    except ValueError:
        pass

# A service without an API of its own is tested in the stack of the service that uses it.
with patch.dict(deployed.deliver.SERVICES, {"worker": {"test": {"port": "1", "testedBy": "demo"}}}):
    test_service, redirected = deployed.test_service, []
    with patch.object(deployed, "test_service", lambda *args, **kwargs: redirected.append((args, kwargs)) or 0), \
            redirect_stdout(io.StringIO()):
        test_service("worker", "worker:1", True, False, previous="worker:0")
expect(redirected == [(("demo", None, False, False), {"given": {"worker": "worker:1"}})],
       f"the tester's stack runs the given image, without fuzzing or a previous release: {redirected}")

# What only the running stack shows is asked of the database until it holds.
checks = {"test": {"checks": [{"name": "the worker asked", "sql": "select true"}]}, "database": DEMO["database"]}
with patch.dict(deployed.deliver.SERVICES, {"demo": checks}), redirect_stdout(io.StringIO()):
    answers = iter(["f", "t"])
    with patch.object(deployed.deliver, "psql", lambda *args, **kwargs: next(answers)):
        expect(deployed.stack_checks("demo", "p", {}, None, wait=lambda seconds: None) == [], "a later yes passes")
    with patch.object(deployed.deliver, "psql", lambda *args, **kwargs: "f"):
        expect(deployed.stack_checks("demo", "p", {}, None, wait=lambda seconds: None, attempts=2)
               == ["the worker asked"], "a check that never holds fails")


# PRD-026: the people of the deployment, with the directory, Keycloak and Metabase replaced by fakes.
spec = importlib.util.spec_from_file_location("people_access", REPO / "scripts/people_access.py")
access = importlib.util.module_from_spec(spec)
spec.loader.exec_module(access)


class FakePeople:
    """Keeps what the directory, Keycloak and Metabase were told."""

    def __init__(self):
        self.groups, self.users, self.realm, self.commands = {access.READERS: 1}, {}, {}, []
        self.setup, self.databases, self.boards, self.cards = False, {}, {}, []

    def http(self, method, url, body=None, headers=None):
        path = url.split("28000", 1)[1]
        if path == "/auth/simple/login":
            return {"token": "directory-token"}
        if path == "/api/graphql":
            return {"data": self.directory(body["query"], body["variables"])}
        if path == "/api/session/properties":
            return {"has-user-setup": self.setup, "setup-token": "setup"}
        if path == "/api/setup":
            self.setup = True
            return {}
        if path == "/api/session":
            return {"id": "session"}
        expect(headers == {"X-Metabase-Session": "session"}, "Metabase is asked as its administrator")
        if path == "/api/database" and method == "GET":
            return {"data": [{"name": name, "id": 7} for name in self.databases]}
        if path.startswith("/api/database"):
            self.databases[body["name"]] = body
            return {"id": 7}
        if path == "/api/dashboard" and method == "GET":
            return [{"id": key, "name": access.DASHBOARD} for key in self.boards]
        if path == "/api/dashboard":
            self.boards[3] = []
            return {"id": 3}
        if path == "/api/card":
            self.cards.append(body)
            return {"id": len(self.cards)}
        expect(path == "/api/dashboard/3", f"unexpected request {method} {path}")
        if method == "PUT":
            self.boards[3] = body["dashcards"]
        return {"dashcards": self.boards[3]}

    def directory(self, query, values):
        if query.startswith("{groups"):
            return {"groups": [{"id": key, "displayName": name} for name, key in self.groups.items()]}
        if query.startswith("{users"):
            return {"users": [{"id": name, "groups": [{"displayName": group} for group in groups]}
                              for name, groups in self.users.items()]}
        if "createGroup" in query:
            self.groups[values["name"]] = len(self.groups) + 1
            return {"createGroup": {"id": self.groups[values["name"]]}}
        if "createUser" in query:
            self.users[values["user"]["id"]] = []
            return {}
        self.users[values["user"]].append(next(n for n, key in self.groups.items() if key == values["group"]))
        return {}

    def compose(self, *arguments, input=None):
        self.commands.append((" ".join(arguments), input))
        expect("secret-" not in " ".join(arguments), "no password is on a command line")
        script = arguments[-1]
        if "kcadm.sh get " in script:
            kind, name = re.search(r"get (\w+) .*?=(\S+)", script).groups()
            query = "name" if kind == "components" else "clientId"
            return json.dumps([{"id": f"id-{name}", query: name}] if name in self.realm else [])
        if "kcadm.sh create " in script or "kcadm.sh update " in script:
            wanted = json.loads(input)
            self.realm[wanted.get("clientId") or wanted["name"]] = wanted
        return ""


fake = FakePeople()
env = {name: f"secret-{name}" for name in (
    "DIRECTORY_ADMIN_PASSWORD", "DIRECTORY_READER_PASSWORD", "ETL_KEYCLOAK_CLIENT_SECRET",
    "METABASE_ADMIN_PASSWORD", "ETL_WAREHOUSE_DASHBOARDS_PASSWORD")}
ports = {name: "28000" for name in ("DIRECTORY_PORT", "ETL_TRANSFORM_PORT", "METABASE_PORT")}
config = {"realm": "factory", "recipients": ["pretend-partner"]}
defaults = (access.Directory.__init__.__defaults__, access.provision_dashboards.__defaults__)
access.Directory.__init__.__defaults__ = access.provision_dashboards.__defaults__ = (fake.http,)
access.provision(env, fake.compose, ports, config, people={"a-person": "secret-person"})
expect(fake.users == {access.READER: [access.READERS], "a-person": [access.GROUP]},
       "only people are in the group that can sign in")
expect(any("lldap_set_password" in command and text.endswith("secret-person\n") for command, text in fake.commands),
       "passwords of people reach the directory on stdin")
source = fake.realm["directory"]["config"]
expect(source["editMode"] == ["READ_ONLY"] and f"cn={access.GROUP}," in source["customUserSearchFilter"][0]
       and source["cachePolicy"] == ["NO_CACHE"], "Keycloak asks the directory each time, for its members only")
expect(fake.realm["etl-boards"]["publicClient"] and not fake.realm["etl-boards"]["directAccessGrantsEnabled"]
       and fake.realm["etl-boards"]["redirectUris"] == ["http://127.0.0.1:28000/boards/"],
       "the live boards never see a password")
expect("secret" not in fake.realm["pretend-partner"] and not fake.realm["pretend-partner"]["fullScopeAllowed"],
       "a recipient starts without rights")
expect(fake.databases[access.DATABASE]["details"]["user"] == "etl_dashboards", "dashboards have a role of their own")
expect([card["name"] for card in fake.cards] == [title for title, _ in access.CHARTS.values()], "one chart a metric")

fake.realm["pretend-partner"]["secret"] = "made-by-keycloak"
fake.commands.clear()
access.provision(env, fake.compose, ports, config)
expect(fake.realm["pretend-partner"].get("secret") == "made-by-keycloak", "a recipient keeps its secret")
expect(any("kcadm.sh update clients/id-etl-provisioner" in command for command, _ in fake.commands),
       "the secret of the service is renewed")
expect(len(fake.cards) == len(access.CHARTS) and len(fake.users) == 2, "a second run adds nothing")
fake.boards[3] = []
access.provision(env, fake.compose, ports, config)
expect(len(fake.boards) == 1 and fake.boards[3], "a dashboard without charts is completed")
access.Directory.__init__.__defaults__, access.provision_dashboards.__defaults__ = defaults
with patch.object(access.urllib.request, "urlopen", side_effect=OSError("refused")):
    try:
        access.call("POST", "http://127.0.0.1:1/x", {"password": "secret-x"})
        raise AssertionError("an unreachable service is an error")
    except access.AccessError as error:
        expect("secret-x" not in str(error), "an error names no password")

print("Delivery checks passed: release versions from commit types and per-service tags; build once, check, "
      "sign and attest before deploying by digest; secrets only in the Keychain and never on a command line; "
      "the runtime role, a backup and its restore drill before deploying; rollback to the previous digest keeping "
      "the data, or a stop; no tag after a failure; "
      "refusal with uncommitted changes, a failing image check, failing end-to-end tests or a failed restore drill, and in warning mode "
      "(DEC-012) a reported warning instead; "
      "the ZAP gate and the stack checks of the deployed-service tests; release notes and version consistency.")
