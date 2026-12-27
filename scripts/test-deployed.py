#!/usr/bin/env python3
"""Test a deployed service in a throwaway stack (DEC-013 K25).

Usage: test-deployed.py [service] [--image REF] [--companion NAME=REF ...] [--all] [--keep]

1. Builds the image like scripts/check-image.py, unless --image names one, and its companions
   (images released with the service), unless --companion names them.
2. Starts a throwaway Compose project, kbi-test-<service>, from deploy/local/compose.yaml on its own
   ports (the "test" settings of the service in scripts/deliver-local.py), with secrets generated in
   memory, and creates the database's runtime role. The persistent local deployment and its data
   are never touched.
   A service without an API of its own names the one that uses it ("testedBy"): that stack runs,
   with the image given.
3. When the stack runs several services, checks that each database is reachable only from its own
   service (DEC-013 K9): another service's network cannot reach it, and another service's
   credentials are refused by it.
4. Runs the end-to-end tests (*E2E, REST Assured) against the stack, with <NAME>_E2E_BASE_URL of
   every service in it, <NAME>_E2E_KAFKA and <NAME>_E2E_MAILPIT_URL (the stack's Mailpit, which
   keeps the mails the services send): any failure fails. A service with "identity" settings also
   gets <NAME>_E2E_TOKEN_URL and, for each test caller, <NAME>_E2E_<CALLER>_CLIENT_ID and
   _CLIENT_SECRET: confidential clients with service accounts, created in the stack's Keycloak
   with secrets generated in memory (DEC-016). Tokens come from the client credentials grant. A
   service with "access" (scripts/people_access.py) also gets the "people" of its test settings, the
   first with the "personRoles", and <NAME>_E2E_<PERSON>_PASSWORD.
5. With --all, then (they send arbitrary requests):
   - contract fuzzing with Schemathesis from the OpenAPI contract: a 5xx response or a response
     that breaks the contract fails;
   - the OWASP ZAP API scan with the contract: an alert of High risk fails, unless
     config/zap/exceptions.json accepts it with an unexpired entry that a decided record repeats
     in a fenced `zap-exception` block. Other alerts are reported only.
6. Removes the stack and its volumes, unless --keep. A stack an interrupted run left behind is
   removed before step 2. Nothing runs without enough free disk space and a Docker that answers
   (scripts/resource_guard.py).

Each service's "test" settings in SERVICES of scripts/deliver-local.py, all optional except the port:
"port" (published on 127.0.0.1, through the <NAME>_PORT variable of the Compose file), "testedBy",
"checks" (SQL on the service's database that must give true once the stack runs),
"dependencies" (services its stack also runs), "excluded" (Schemathesis options for operations the
fuzzer must not call), "identity" (the Keycloak container, realm, audience and test callers with
their roles, of the realm or as "<client>:<role>"; fuzzing and the scan sign in as the first
caller), "modules" (containers that answer some paths of the API on a port of their own, given to
the tests as <NAME>_E2E_<MODULE>_URL and fuzzed there), "vault" (random credentials written to the
stack's Vault, given to the tests as <NAME>_E2E_SENDER_<FIELD>), "settings" (instead of those of the
deployment), "people" and "personRoles" (see step 4) and "previousRelease" (a path the
previous release must answer with 200 on the new schema; the readiness probe by default).

Reports go to build/reports/deployed/. Exit codes: 0 every suite passed, 1 a suite failed,
2 the stack could not start or a tool failed.
"""
import argparse
import base64
import importlib.util
import json
import os
from pathlib import Path
import secrets
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

REPO = Path(__file__).resolve().parents[1]
REPORTS = REPO / "build/reports/deployed"
sys.path.insert(0, str(REPO / "scripts"))
import decision_records  # noqa: E402
import resource_guard  # noqa: E402

spec = importlib.util.spec_from_file_location("deliver_local", REPO / "scripts/deliver-local.py")
deliver = importlib.util.module_from_spec(spec)
spec.loader.exec_module(deliver)

# Ports of the shared infrastructure in a throwaway stack, beside the persistent deployment.
PORTS = {"JAEGER_PORT": "26686", "PROMETHEUS_PORT": "29090", "KAFKA_PORT": "29094", "MAILPIT_PORT": "28025",
         "KEYCLOAK_PORT": "28180", "ALERTMANAGER_PORT": "29093", "DIRECTORY_PORT": "28170",
         "METABASE_PORT": "28130", "ETL_WAREHOUSE_PORT": "25433"}


def settings(service):
    """The test settings of a deployable service (scripts/deliver-local.py)."""
    return deliver.SERVICES[service].get("test", {})


def service_url(service):
    return f"http://127.0.0.1:{settings(service)['port']}"


def modules(service):
    """The containers of a service that answer some paths of its API on a port of their own."""
    return settings(service).get("modules", [])


def port_variable(name):
    """The Compose variable with the published port of a container."""
    return f"{name.upper().replace('-', '_')}_PORT"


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
                    blocking.append(f"{alert.get('name')} ({alert.get('pluginid')}) at {instance.get('uri')}"
                                    + (f", evidence: {instance['evidence']}" if instance.get("evidence") else ""))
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


def token_url(realm):
    return f"http://127.0.0.1:{PORTS['KEYCLOAK_PORT']}/realms/{realm}/protocol/openid-connect/token"


def identity_clients(sh, env, project, identity):
    """Creates the test callers in the throwaway stack's own Keycloak and returns their client
    secrets by name. The administrator password stays in the container's environment, and the
    client secrets travel on stdin: neither appears on a command line."""
    def kcadm(arguments, input=None):
        script = ('KC_CLI_PASSWORD="$KEYCLOAK_ADMIN_PASSWORD" /opt/keycloak/bin/kcadm.sh '
                  f"{arguments} --config /tmp/kcadm.config")
        return deliver.compose(sh, env, "exec", "-T", identity["container"], "bash", "-c", script,
                               input=input, project=project)

    kcadm("config credentials --server http://127.0.0.1:8080 --realm master --user admin")
    # Realms do not have these scopes from the start; owners add them for their clients (RUNBOOK of etl).
    scopes = {scope: kcadm(f"create client-scopes -r {identity['realm']} -i -f -", input=json.dumps({
        "name": scope, "protocol": "openid-connect", "attributes": {"include.in.token.scope": "true"}})).stdout.strip()
        for scope in sorted({scope for names in identity.get("scopes", {}).values() for scope in names})}
    created = {}
    for name, roles in identity["clients"].items():
        created[name] = secrets.token_urlsafe(32)
        audience = {"name": "audience", "protocol": "openid-connect", "protocolMapper": "oidc-audience-mapper",
                    "config": {"included.custom.audience": identity["audience"], "access.token.claim": "true"}}
        client_id = kcadm(f"create clients -r {identity['realm']} -i -f -", input=json.dumps({
            "clientId": name, "secret": created[name], "enabled": True, "publicClient": False,
            "serviceAccountsEnabled": True, "standardFlowEnabled": False, "directAccessGrantsEnabled": False,
            # Longer than the suites take.
            "attributes": {"access.token.lifespan": "3600"}, "protocolMappers": [audience]})).stdout.strip()
        for scope in identity.get("scopes", {}).get(name, []):
            kcadm(f"update clients/{client_id}/default-client-scopes/{scopes[scope]} -r {identity['realm']}")
        for role in roles:
            # "<client>:<role>" is a role of a client; without a client it is one of the realm.
            client, _, role_name = role.rpartition(":")
            of = f"--cclientid {client} " if client else ""
            kcadm(f"add-roles -r {identity['realm']} --uusername service-account-{name} {of}--rolename {role_name}")
    return created


def vault_credentials(sh, env, project, vault):
    """Stores random credentials in the throwaway stack's Vault and returns them by field. They
    travel on stdin; the token to write them is read inside the container."""
    created = {field: base64.b64encode(secrets.token_bytes(24)).decode() for field in vault["fields"]}
    script = ('export VAULT_ADDR=http://127.0.0.1:8200 VAULT_TOKEN='
              '$(sed -n "s/^Initial Root Token: //p" /vault/file/keys); '
              f"vault kv put secret/{vault['path']} - > /dev/null")
    deliver.compose(sh, env, "exec", "-T", vault["container"], "sh", "-c", script,
                    input=json.dumps(created), project=project)
    return created


def identity_users(sh, env, project, identity):
    """Creates the people of the browser tests in the throwaway stack's Keycloak, after
    identity_clients signed in, and returns their passwords by name. The passwords travel on
    stdin."""
    created = {}
    for name in identity.get("users", []):
        created[name] = secrets.token_urlsafe(32)
        user = {"username": name, "enabled": True, "emailVerified": True, "email": f"{name}@example.test",
                "firstName": "End", "lastName": "To end",
                "credentials": [{"type": "password", "value": created[name], "temporary": False}]}
        script = (f"/opt/keycloak/bin/kcadm.sh create users -r {identity['realm']} -f - "
                  "--config /tmp/kcadm.config")
        deliver.compose(sh, env, "exec", "-T", identity["container"], "bash", "-c", script,
                        input=json.dumps(user), project=project)
    return created


def access_people(service, sh, env, project, access):
    """Prepares the directory, the sign-on and the dashboards with the people of the tests, and returns
    how the tests reach them. The administrator's password lets a test lock a person out."""
    prefix, test = f"{service.upper()}_E2E", settings(service)
    people = {name: secrets.token_urlsafe(32) for name in test.get("people", [])}
    ports = {**PORTS, **{port_variable(module["container"]): module["port"] for module in modules(service)}}
    sh.provision_access(env, access, ports=ports, project=project, people=people)
    # A person exists in Keycloak once it looked them up in the directory; then they can have a role.
    for name in list(people)[:1]:
        for role in test.get("personRoles", []):
            client, _, role_name = role.rpartition(":")
            script = (f"/opt/keycloak/bin/kcadm.sh get users -r {access['realm']} -q username={name} "
                      f"--config /tmp/kcadm.config > /dev/null && /opt/keycloak/bin/kcadm.sh add-roles -r "
                      f"{access['realm']} --uusername {name} --cclientid {client} --rolename {role_name} "
                      "--config /tmp/kcadm.config")
            deliver.compose(sh, env, "exec", "-T", "keycloak", "bash", "-c", script, project=project)
    e2e = {f"{prefix}_{name.removeprefix('e2e-').upper()}_PASSWORD": password for name, password in people.items()}
    return {**e2e, f"{prefix}_KEYCLOAK_URL": f"http://127.0.0.1:{PORTS['KEYCLOAK_PORT']}/realms/{access['realm']}",
            f"{prefix}_DIRECTORY_URL": f"http://127.0.0.1:{PORTS['DIRECTORY_PORT']}",
            f"{prefix}_DIRECTORY_PASSWORD": env["DIRECTORY_ADMIN_PASSWORD"],
            f"{prefix}_METABASE_URL": f"http://127.0.0.1:{PORTS['METABASE_PORT']}",
            f"{prefix}_WAREHOUSE_PORT": PORTS["ETL_WAREHOUSE_PORT"]}


def console_tests(service, users, env):
    """The browser tests of a service's web console (services/<name>/console), in the installed
    Chrome with a virtual authenticator. The console is opened by the name "localhost": passkeys
    need a host name."""
    console = REPO / "services" / service / "console"
    if not (console / "e2e").is_dir() or not users:
        return []
    name, password = next(iter(users.items()))
    env = {**env, "CONSOLE_E2E_URL": f"http://localhost:{settings(service)['port']}",
           "CONSOLE_E2E_USER": name, "CONSOLE_E2E_PASSWORD": password}
    for command in (["npm", "ci", "--no-audit", "--no-fund"], ["npx", "--no-install", "playwright", "test"]):
        if run(command, env=env, cwd=console).returncode != 0:
            return ["console tests"]
    return []


def access_token(identity, clients):
    """A token of the first test caller, for the suites that send one header with every request."""
    name = next(iter(identity["clients"]))
    form = urllib.parse.urlencode({"grant_type": "client_credentials", "client_id": name,
                                   "client_secret": clients[name]}).encode()
    with urllib.request.urlopen(token_url(identity["realm"]), data=form, timeout=15) as response:
        return json.load(response)["access_token"]


def end_to_end(service, env):
    result = run(["./mvnw", "--batch-mode", "--no-transfer-progress", "-Pe2e", "test-compile",
                  "failsafe:integration-test@e2e", "failsafe:verify@e2e"], env=env, cwd=REPO / "services" / service)
    return [] if result.returncode == 0 else ["end-to-end tests"]


def fuzz(service, token=None):
    """Fuzzes the API; the paths of each module at the container that answers them."""
    schemathesis = subprocess.run([sys.executable, str(REPO / "scripts/tools.py"), "path", "schemathesis"],
                                  text=True, capture_output=True, check=True).stdout.strip()
    REPORTS.mkdir(parents=True, exist_ok=True)
    targets = [(service, service_url(service),
                [option for module in modules(service) for option in ("--exclude-path-regex", module["paths"])])]
    targets += [(module["container"], f"http://127.0.0.1:{module['port']}", ["--include-path-regex", module["paths"]])
                for module in modules(service)]
    failed = False
    for name, url, paths in targets:
        result = run([schemathesis, "run", str(contract(service)), "--url", url, *paths,
                      "--checks", "not_a_server_error,status_code_conformance,content_type_conformance,"
                                  "response_headers_conformance,response_schema_conformance",
                      "--max-examples", "25", "--report", "junit", "--report-dir", str(REPORTS / "schemathesis" / name),
                      # A token of the throwaway stack, worthless once the stack is removed.
                      *(["--header", f"Authorization: Bearer {token}"] if token else []),
                      *settings(service).get("excluded", [])])
        failed = failed or result.returncode != 0
    return ["contract fuzzing"] if failed else []


def dast(service, project, token=None):
    image = json.loads((REPO / "config/tools/tools.json").read_text())["zap"]["image"]
    name = f"kbi-zap-{os.getpid()}"
    # The contract arrives on stdin and the report is copied out: nothing from the host is mounted.
    script = ("mkdir -p /zap/wrk && cat > /zap/wrk/openapi.yaml && /zap/zap-api-scan.py -t /zap/wrk/openapi.yaml "
              f"-f openapi -O http://{service}:8080 -J zap.json -I")
    document = contract(service).read_text()
    try:
        # ZAP adds this header to its requests; the value comes from this process's environment.
        authorization = ["-e", "ZAP_AUTH_HEADER_VALUE"] if token else []
        run(["docker", "run", "-i", "--name", name, "--network", f"{project}_services", *authorization,
             "--entrypoint", "sh", image, "-c", script], input=document,
            env={"ZAP_AUTH_HEADER_VALUE": f"Bearer {token}"} if token else None)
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


def stack_checks(service, project, env, sh, wait=time.sleep, attempts=30):
    """What only the running stack shows, asked of the service's database."""
    failures = []
    for check in settings(service).get("checks", []):
        database = deliver.SERVICES[service]["database"]
        for attempt in range(attempts):
            if deliver.psql(sh, env, database, check["sql"], project=project) == "t":
                print(f"  {check['name']}")
                break
            if attempt + 1 < attempts:
                wait(2)
        else:
            failures.append(check["name"])
    return failures


def data_isolation(project, env, services):
    """Each database is reachable only from its own service (DEC-013 K9, ARCH-011, ARCH-DB-008,
    STD-ARCH-06): from another service's data network it cannot be reached, and with another
    service's credentials it refuses the login. Positive controls make sure a refusal is not just
    a broken probe. Returns the failed suites."""
    failures = []
    databases = {name: deliver.SERVICES[name]["database"] for name in services if "database" in deliver.SERVICES[name]}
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
    members = deliver.containers(service, config)
    deliver.compose(sh, env, "stop", *members, project=project)
    env[config["image"]] = previous
    try:
        deliver.compose(sh, env, "up", "-d", "--wait", "--wait-timeout", "300", *members, project=project)
    except deliver.DeliveryError as error:
        print(f"{service}: the previous release does not work against the new schema: {error}")
        return ["previous release"]
    check = settings(service).get("previousRelease", "/actuator/health/readiness")
    status = request("GET", check, service_url(service))
    if status != 200:
        print(f"{service}: the previous release cannot answer {check} on the new schema ({status})")
        return ["previous release"]
    return []


def test_service(service, image, everything, keep, previous=None, given=None, beside=None):
    """Run the suites against one service in its throwaway stack; returns 0, 1 or 2. `given` names the
    images of dependencies that are built already."""
    if tester := settings(service).get("testedBy"):
        # It has no API to fuzz or scan and no schema for a previous release to meet.
        print(f"{service}: tested in the stack of {tester}")
        return test_service(tester, None, False, keep, given={service: image} if image else None)
    config, sh = deliver.SERVICES[service], deliver.Shell()
    images = {}
    for name in settings(service).get("dependencies", []) + [service]:
        built = image if name == service else (given or {}).get(name)
        images[name] = built or f"kbi-check/{name}:latest"
        if not built and run(
                ["docker", "build", "--quiet", "-f", f"services/{name}/Dockerfile", "-t", images[name], "."]).returncode:
            return 2
    companions = {}
    for name in images:
        for companion, its in deliver.companions(deliver.SERVICES[name]).items():
            ref = (beside or {}).get(companion)
            companions[its["image"]] = ref or f"kbi-check/{companion}:latest"
            if not ref and run(["docker", "build", "--quiet", "-f", its["dockerfile"], "-t",
                                companions[its["image"]], "."]).returncode:
                return 2
    project = f"kbi-test-{service}"
    env = {**PORTS, **{port_variable(name): settings(name)["port"] for name in deliver.SERVICES},
           **{port_variable(module["container"]): module["port"]
              for name in deliver.SERVICES for module in modules(name)},
           **{k: v for s in deliver.SERVICES.values() for k, v in s["settings"].items()},
           **settings(service).get("settings", {})}
    for other in deliver.SERVICES.values():
        for name, kind in other["secrets"].items():
            env[name] = deliver.generate(kind, sh)
        env[other["image"]] = "scratch"
        env.update({its["image"]: "scratch" for its in deliver.companions(other).values()})
    deliver.derived(env, sh)
    for name, ref in images.items():
        env[deliver.SERVICES[name]["image"]] = ref
    env.update(companions)
    failed = []
    try:
        # An interrupted run leaves its stack behind, with volumes that refuse this run's passwords.
        deliver.compose(sh, env, "down", "-v", project=project)
        if any(deliver.SERVICES[name].get("socket") for name in images):
            env["DOCKER_SOCKET_GID"] = deliver.socket_group(sh)
        for name in images:
            if not (database := deliver.SERVICES[name].get("database")):
                continue
            deliver.compose(sh, env, "up", "-d", "--wait", database["container"], project=project)
            deliver.provision_runtime_role(sh, env, database, project=project)
            deliver.provision_buckets(sh, env, deliver.SERVICES[name], project=project)
        deliver.provision_monitoring(sh, env, project=project)
        for name in images:
            deliver.compose(sh, env, "up", "-d", "--wait", "--wait-timeout", "300",
                            *deliver.containers(name, deliver.SERVICES[name]), project=project)
        print(f"{service}: throwaway stack {project} at {service_url(service)}", flush=True)
        if len(images) > 1:
            failed += data_isolation(project, env, list(images))
        failed += stack_checks(service, project, env, sh)
        e2e = {}
        for name in images:
            e2e[f"{name.upper()}_E2E_BASE_URL"] = service_url(name)
            e2e[f"{name.upper()}_E2E_KAFKA"] = "127.0.0.1:" + PORTS["KAFKA_PORT"]
            e2e[f"{name.upper()}_E2E_MAILPIT_URL"] = "http://127.0.0.1:" + PORTS["MAILPIT_PORT"]
        identity = settings(service).get("identity")
        clients = identity_clients(sh, env, project, identity) if identity else {}
        if identity:
            prefix = f"{service.upper()}_E2E"
            e2e[f"{prefix}_TOKEN_URL"] = token_url(identity["realm"])
            for name, secret in clients.items():
                caller = name.removeprefix("e2e-").upper().replace("-", "_")
                e2e[f"{prefix}_{caller}_CLIENT_ID"] = name
                e2e[f"{prefix}_{caller}_CLIENT_SECRET"] = secret
        if access := config.get("access"):
            e2e.update(access_people(service, sh, env, project, access))
        for module in modules(service):
            name = module["container"].removeprefix(f"{service}-").upper().replace("-", "_")
            e2e[f"{service.upper()}_E2E_{name}_URL"] = f"http://127.0.0.1:{module['port']}"
        if vault := settings(service).get("vault"):
            for field, value in vault_credentials(sh, env, project, vault).items():
                e2e[f"{service.upper()}_E2E_SENDER_{field.upper()}"] = value
        users = identity_users(sh, env, project, identity) if identity else {}
        failed += end_to_end(service, e2e)
        failed += console_tests(service, users, e2e)
        # Fuzzing and the scan send arbitrary requests, so they run after the workflows.
        if everything:
            token = access_token(identity, clients) if identity else None
            failed += fuzz(service, token)
            failed += dast(service, project, token)
        if previous and not failed:
            failed += previous_release(service, project, env, sh, previous)
    except (deliver.DeliveryError, SuiteError, subprocess.CalledProcessError, urllib.error.URLError) as error:
        print(f"{service}: deployed tests could not run: {error}")
        return 2
    finally:
        if not keep:
            try:
                deliver.compose(sh, env, "down", "-v", project=project)
            except deliver.DeliveryError as error:
                print(f"{service}: the stack {project} was not removed: {error}")
    print(f"{service}: deployed tests passed." if not failed else f"{service}: failed: {', '.join(failed)}")
    return 1 if failed else 0


def main(argv):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("service", nargs="?", help="one service; every deployable service by default")
    parser.add_argument("--image", help="test this image instead of building one (needs a service)")
    parser.add_argument("--companion", action="append", default=[], metavar="NAME=REF",
                        help="use this image of a companion instead of building one (needs a service)")
    parser.add_argument("--all", action="store_true", help="also run contract fuzzing and the ZAP scan")
    parser.add_argument("--keep", action="store_true", help="leave the stack running")
    parser.add_argument("--previous", help="then run this previous release against the migrated schema (DEC-013 K32)")
    args = parser.parse_args(argv)
    testable = [s for s in deliver.SERVICES if contract(s).is_file() or settings(s).get("testedBy")]
    # A service with "testedBy" runs in the other's stack, so it needs no run of its own.
    services = [args.service] if args.service else [s for s in testable if contract(s).is_file()]
    if (args.image or args.previous or args.companion) and not args.service:
        parser.error("--image, --companion and --previous need a service")
    if not all("=" in companion for companion in args.companion):
        parser.error("--companion is NAME=REF")
    beside = dict(companion.split("=", 1) for companion in args.companion)
    unknown = [s for s in services if s not in testable]
    if unknown:
        print(f"unknown service {', '.join(unknown)}")
        return 2
    if not services:
        print("No deployable service: nothing to test.")
        return 0
    if problem := resource_guard.problem(REPO):
        print(f"deployed tests could not run: {problem}")
        return 2
    return max(test_service(service, args.image, args.all, args.keep, args.previous, beside=beside) for service in services)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
