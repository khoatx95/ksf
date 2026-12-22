#!/usr/bin/env python3
"""Test a deployed service in a throwaway stack (DEC-013 K25).

Usage: test-deployed.py [service] [--image REF] [--all] [--keep]

1. Builds the image like scripts/check-image.py, unless --image names one.
2. Starts a throwaway Compose project, kbi-test-<service>, from deploy/local/compose.yaml on its own
   ports (the "test" settings of the service in scripts/deliver-local.py), with secrets generated in
   memory, and creates the database's runtime role. The persistent local deployment and its data
   are never touched.
3. When the stack runs several services, checks that each database is reachable only from its own
   service (DEC-013 K9): another service's network cannot reach it, and another service's
   credentials are refused by it.
4. Runs the end-to-end tests (*E2E, REST Assured) against the stack, with <NAME>_E2E_BASE_URL of
   every service in it, <NAME>_E2E_KAFKA and <NAME>_E2E_MAILPIT_URL (the stack's Mailpit, which
   keeps the mails the services send): any failure fails.
5. With --all, then (they send arbitrary requests):
   - contract fuzzing with Schemathesis from the OpenAPI contract: a 5xx response or a response
     that breaks the contract fails;
   - the OWASP ZAP API scan with the contract: an alert of High risk fails, unless
     config/zap/exceptions.json accepts it with an unexpired entry that a decided record repeats
     in a fenced `zap-exception` block. Other alerts are reported only.
6. Removes the stack and its volumes, unless --keep.

No service authenticates requests yet: the suites call the services without a token. The first
service that needs one adds how the stack obtains it here.

Each service's "test" settings in SERVICES of scripts/deliver-local.py, all optional except the port:
"port" (published on 127.0.0.1, through the <NAME>_PORT variable of the Compose file),
"dependencies" (services its stack also runs), "excluded" (Schemathesis options for operations the
fuzzer must not call) and "previousRelease" (a path the previous release must answer with 200 on
the new schema; the readiness probe by default).

Reports go to build/reports/deployed/. Exit codes: 0 every suite passed, 1 a suite failed,
2 the stack could not start or a tool failed.
"""
import argparse
import importlib.util
import json
import os
from pathlib import Path
import subprocess
import sys
import urllib.error
import urllib.request

REPO = Path(__file__).resolve().parents[1]
REPORTS = REPO / "build/reports/deployed"
sys.path.insert(0, str(REPO / "scripts"))
import decision_records  # noqa: E402

spec = importlib.util.spec_from_file_location("deliver_local", REPO / "scripts/deliver-local.py")
deliver = importlib.util.module_from_spec(spec)
spec.loader.exec_module(deliver)

# Ports of the shared infrastructure in a throwaway stack, beside the persistent deployment.
PORTS = {"JAEGER_PORT": "26686", "PROMETHEUS_PORT": "29090", "KAFKA_PORT": "29094", "MAILPIT_PORT": "28025"}


def settings(service):
    """The test settings of a deployable service (scripts/deliver-local.py)."""
    return deliver.SERVICES[service].get("test", {})


def service_url(service):
    return f"http://127.0.0.1:{settings(service)['port']}"


def contract(service):
    return REPO / "services" / service / "api/openapi.yaml"


class SuiteError(Exception):
    pass


def zap_gate(report, exceptions, repo=REPO, out=print):
    """High-risk ZAP alerts that no valid exception accepts; others are reported only."""
    accepted = []
    for entry in exceptions:
        decision_records.require_unexpired(entry, "ZAP exception")
        decision_records.require_scope(repo, entry, "zap-exception", "ZAP exception")
        accepted.append((str(entry["pluginId"]), entry["uri"]))
    blocking, counts = [], {}
    for site in report.get("site", []):
        for alert in site.get("alerts", []):
            risk = {"3": "High", "2": "Medium", "1": "Low", "0": "Informational"}.get(str(alert.get("riskcode")), "?")
            counts[risk] = counts.get(risk, 0) + 1
            if risk != "High":
                continue
            for instance in alert.get("instances", []) or [{"uri": ""}]:
                if (str(alert.get("pluginid")), instance.get("uri", "")) in accepted:
                    out(f"  APPROVED {alert.get('name')} {instance.get('uri')}")
                else:
                    blocking.append(f"{alert.get('name')} ({alert.get('pluginid')}) at {instance.get('uri')}")
    out("ZAP alerts: " + (", ".join(f"{risk} {count}" for risk, count in sorted(counts.items())) or "none")
        + ". Gate (DEC-013 K25 Q2): High fails; the rest is reported only.")
    return blocking


def request(method, path, base):
    try:
        with urllib.request.urlopen(urllib.request.Request(base + path, method=method), timeout=15) as response:
            return response.status
    except urllib.error.HTTPError as error:
        return error.code


def run(command, env=None, cwd=REPO, input=None):
    return subprocess.run(command, cwd=cwd, env={**os.environ, **(env or {})}, text=True, input=input)


def end_to_end(service, env):
    result = run(["./mvnw", "--batch-mode", "--no-transfer-progress", "-Pe2e", "test-compile",
                  "failsafe:integration-test@e2e", "failsafe:verify@e2e"], env=env, cwd=REPO / "services" / service)
    return [] if result.returncode == 0 else ["end-to-end tests"]


def fuzz(service):
    schemathesis = subprocess.run([sys.executable, str(REPO / "scripts/tools.py"), "path", "schemathesis"],
                                  text=True, capture_output=True, check=True).stdout.strip()
    REPORTS.mkdir(parents=True, exist_ok=True)
    result = run([schemathesis, "run", str(contract(service)), "--url", service_url(service),
                  "--checks", "not_a_server_error,status_code_conformance,content_type_conformance,"
                              "response_headers_conformance,response_schema_conformance",
                  "--max-examples", "25", "--report", "junit", "--report-dir", str(REPORTS / "schemathesis" / service),
                  *settings(service).get("excluded", [])])
    return [] if result.returncode == 0 else ["contract fuzzing"]


def dast(service, project):
    image = json.loads((REPO / "config/tools/tools.json").read_text())["zap"]["image"]
    name = f"kbi-zap-{os.getpid()}"
    # The contract arrives on stdin and the report is copied out: nothing from the host is mounted.
    script = ("mkdir -p /zap/wrk && cat > /zap/wrk/openapi.yaml && /zap/zap-api-scan.py -t /zap/wrk/openapi.yaml "
              f"-f openapi -O http://{service}:8080 -J zap.json -I")
    document = contract(service).read_text()
    try:
        run(["docker", "run", "-i", "--name", name, "--network", f"{project}_services", "--entrypoint", "sh", image,
             "-c", script], input=document)
        REPORTS.mkdir(parents=True, exist_ok=True)
        copied = run(["docker", "cp", f"{name}:/zap/wrk/zap.json", str(REPORTS / f"zap-{service}.json")])
        if copied.returncode != 0:
            raise SuiteError("the ZAP scan produced no report")
    finally:
        subprocess.run(["docker", "rm", "-f", name], capture_output=True)
    report = json.loads((REPORTS / f"zap-{service}.json").read_text())
    exceptions = json.loads((REPO / "config/zap/exceptions.json").read_text())
    blocking = zap_gate(report, exceptions)
    for finding in blocking:
        print(f"  FAIL {finding}")
    return ["DAST"] if blocking else []


def database_probe(project, network, host, command, password=None):
    """Exit code of a PostgreSQL client in a one-off container on one of the stack's networks; the
    password comes from this process's environment, never from a command line."""
    env = {**os.environ, "PGPASSWORD": password} if password else None
    return subprocess.run(["docker", "run", "--rm", "--network", f"{project}_{network}", "-e", "PGPASSWORD",
                           deliver.DATABASE_IMAGE, *command, "-h", host], env=env, capture_output=True).returncode


def data_isolation(project, env, services):
    """Each database is reachable only from its own service (DEC-013 K9, ARCH-011, ARCH-DB-008,
    STD-ARCH-06): from another service's data network it cannot be reached, and with another
    service's credentials it refuses the login. Positive controls make sure a refusal is not just
    a broken probe. Returns the failed suites."""
    failures = []
    databases = {name: deliver.SERVICES[name]["database"] for name in services}
    for owner, own in databases.items():
        if database_probe(project, own["network"], own["container"], ["pg_isready", "-t", "5"]) != 0:
            failures.append(f"{owner}'s database is not reachable on its own network")
        login = ["psql", "-v", "ON_ERROR_STOP=1", "-d", own["name"], "-c", "select 1"]
        if database_probe(project, own["network"], own["container"], login + ["-U", own["runtime"]],
                          env[own["runtimeSecret"]]) != 0:
            failures.append(f"{owner}'s runtime role cannot log in to its own database")
        for other, theirs in databases.items():
            if other == owner:
                continue
            if database_probe(project, theirs["network"], own["container"], ["pg_isready", "-t", "5"]) == 0:
                failures.append(f"{other}'s network reaches {owner}'s database")
            for role, secret in ((theirs["runtime"], theirs["runtimeSecret"]), (theirs["owner"], theirs["ownerSecret"])):
                if database_probe(project, own["network"], own["container"], login + ["-U", role], env[secret]) == 0:
                    failures.append(f"{other}'s role {role} logs in to {owner}'s database")
    for failure in failures:
        print(f"  FAIL {failure}")
    if len(databases) > 1 and not failures:
        print(f"  databases isolated: {', '.join(databases)}")
    return ["data isolation"] if failures else []


def previous_release(service, project, env, sh, previous):
    """The previous release against the schema the new one migrated (DEC-013 K32 Q2): it must become
    ready and answer its check path. Returns the failed suites."""
    print(f"{service}: previous release {previous} against the new schema", flush=True)
    config = deliver.SERVICES[service]
    deliver.compose(sh, env, "stop", service, project=project)
    env[config["image"]] = previous
    try:
        deliver.compose(sh, env, "up", "-d", "--wait", "--wait-timeout", "300", service, project=project)
    except deliver.DeliveryError as error:
        print(f"{service}: the previous release does not work against the new schema: {error}")
        return ["previous release"]
    check = settings(service).get("previousRelease", "/actuator/health/readiness")
    status = request("GET", check, service_url(service))
    if status != 200:
        print(f"{service}: the previous release cannot answer {check} on the new schema ({status})")
        return ["previous release"]
    return []


def test_service(service, image, everything, keep, previous=None):
    """Run the suites against one service in its throwaway stack; returns 0, 1 or 2."""
    config, sh = deliver.SERVICES[service], deliver.Shell()
    images = {}
    for name in settings(service).get("dependencies", []) + [service]:
        images[name] = image if name == service and image else f"kbi-check/{name}:latest"
        if not (name == service and image) and run(
                ["docker", "build", "--quiet", "-f", f"services/{name}/Dockerfile", "-t", images[name], "."]).returncode:
            return 2
    project = f"kbi-test-{service}"
    env = {**PORTS, **{f"{name.upper()}_PORT": settings(name)["port"] for name in deliver.SERVICES},
           **{k: v for s in deliver.SERVICES.values() for k, v in s["settings"].items()}}
    for other in deliver.SERVICES.values():
        for name, kind in other["secrets"].items():
            env[name] = deliver.generate(kind, sh)
        env[other["image"]] = "scratch"
    deliver.derived(env, sh)
    for name, ref in images.items():
        env[deliver.SERVICES[name]["image"]] = ref
    failed = []
    try:
        for name in images:
            database = deliver.SERVICES[name]["database"]
            deliver.compose(sh, env, "up", "-d", "--wait", database["container"], project=project)
            deliver.provision_runtime_role(sh, env, database, project=project)
        deliver.provision_prometheus(sh, env, project=project)
        for name in images:
            deliver.compose(sh, env, "up", "-d", "--wait", "--wait-timeout", "300", name, project=project)
        print(f"{service}: throwaway stack {project} at {service_url(service)}", flush=True)
        if len(images) > 1:
            failed += data_isolation(project, env, list(images))
        e2e = {}
        for name in images:
            e2e[f"{name.upper()}_E2E_BASE_URL"] = service_url(name)
            e2e[f"{name.upper()}_E2E_KAFKA"] = "127.0.0.1:" + PORTS["KAFKA_PORT"]
            e2e[f"{name.upper()}_E2E_MAILPIT_URL"] = "http://127.0.0.1:" + PORTS["MAILPIT_PORT"]
        failed += end_to_end(service, e2e)
        # Fuzzing and the scan send arbitrary requests, so they run after the workflows.
        if everything:
            failed += fuzz(service)
            failed += dast(service, project)
        if previous and not failed:
            failed += previous_release(service, project, env, sh, previous)
    except (deliver.DeliveryError, SuiteError, subprocess.CalledProcessError) as error:
        print(f"{service}: deployed tests could not run: {error}")
        return 2
    finally:
        if not keep:
            deliver.compose(sh, env, "down", "-v", project=project)
    print(f"{service}: deployed tests passed." if not failed else f"{service}: failed: {', '.join(failed)}")
    return 1 if failed else 0


def main(argv):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("service", nargs="?", help="one service; every deployable service by default")
    parser.add_argument("--image", help="test this image instead of building one (needs a service)")
    parser.add_argument("--all", action="store_true", help="also run contract fuzzing and the ZAP scan")
    parser.add_argument("--keep", action="store_true", help="leave the stack running")
    parser.add_argument("--previous", help="then run this previous release against the migrated schema (DEC-013 K32)")
    args = parser.parse_args(argv)
    services = [args.service] if args.service else [s for s in deliver.SERVICES if contract(s).is_file()]
    if (args.image or args.previous) and not args.service:
        parser.error("--image and --previous need a service")
    unknown = [s for s in services if s not in deliver.SERVICES or not contract(s).is_file()]
    if unknown:
        print(f"unknown service {', '.join(unknown)}")
        return 2
    if not services:
        print("No deployable service: nothing to test.")
        return 0
    return max(test_service(service, args.image, args.all, args.keep, args.previous) for service in services)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
