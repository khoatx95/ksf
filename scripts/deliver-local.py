#!/usr/bin/env python3
"""Deliver a service to the local deployment (DEC-013 K24 Q3, Q4): build once, check, sign, deploy by
digest, and roll back when the new version is unhealthy.

Usage: python3 scripts/deliver-local.py <service>

1. Refuses to run with uncommitted changes: a release is built from a commit.
2. Computes the next version from the service's commits (scripts/release_version.py); stops when
   nothing since the last release is releasable.
3. Starts the local registry (deploy/local/compose.yaml), then builds the image once, pushes it and
   from then on uses only its digest.
4. Checks that digest: structure test and vulnerability gate (scripts/check-image.py).
5. Signs it with Cosign and attests its SBOM and its SLSA build provenance, then verifies all three
   with the public key. Nothing goes to a public transparency log; the provenance reaches SLSA
   Build Level 1, because this machine both builds and signs.
6. Runs the end-to-end tests against the digest in a throwaway stack (scripts/test-deployed.py),
   then the release deployed now against the schema the digest migrated (DEC-013 K32 Q2). Then creates
   or updates the database's runtime role and backs the database up (pg_dump, the last 5 kept in a
   volume) and restores that backup in a restore drill (scripts/restore-drill.py). Then deploys the
   digest with Docker Compose, waits for the health check and runs smoke tests. On failure it redeploys the previous digest and keeps the data, which the previous
   release was shown to handle (DEC-013 K32 Q3), and exits 1; the backup stays for a manual restore.
   A service with object storage (DEC-017) gets its bucket, its objects are backed up with the
   database (scripts/object_storage.py) and the restore drill restores both.
7. Records the deployed and previous digest in deploy/local/.state/, copies the command line of a
   service that has one to deploy/local/.state/releases/ and tags the commit
   `<service>-v<version>` in the local Git repository with an annotated tag that carries the
   release notes (scripts/changelog.py, DEC-013 K27); it pushes nothing.

Warning mode (DEC-012): while config/verification/mode.json says "warn", a failed image check,
failed end-to-end tests, a failed restore drill or a failed signature check is reported as a
warning and delivery goes on. A deployment that is not healthy is still rolled back: that keeps
the running service, it does not judge the change.

Secrets (database password, keys, the first administrator) and the signing key are created on the
first run and kept only in the macOS Keychain under `kbi-local/<NAME>`. They reach Docker Compose
as environment variables of its process, never as files or command-line arguments.
"""
import base64
import io
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import re
import secrets as random
import subprocess
import sys
import tarfile
import tempfile
import urllib.error
import urllib.request
import uuid

import changelog
import object_storage
import people_access
import release_version
import verification_mode as verification

REPO = Path(__file__).resolve().parents[1]
COMPOSE = REPO / "deploy/local/compose.yaml"
STATE = REPO / "deploy/local/.state"
REGISTRY = "localhost:5005"
KEYCHAIN = "kbi-local/"
COSIGN_FLAGS = ["--use-signing-config=false", "--tlog-upload=false", "--allow-http-registry", "--yes"]
VERIFY_FLAGS = ["--insecure-ignore-tlog=true", "--allow-http-registry"]
BUILDER = "https://kbi.local/builders/developer-machine"
SAFE = re.compile(r"^[A-Za-z0-9+/=_.-]+$")

# What each deployable service needs, by service name. Each entry:
#   "image":    the Compose variable that holds the deployed digest, for example "ORDERS_IMAGE";
#   "secrets":  generated once and kept in the Keychain: "password", "rsa" (RSA 3072 private key,
#               PKCS#8 Base64 body), "ec" (P-256 private key, PKCS#8 Base64 body) or "aes256" (32 random
#               bytes in Base64);
#   "optional": read from the Keychain when present, never generated;
#   "settings": fixed values;
#   "public":   variables that get the Base64 public key of one of the secrets ("rsa");
#   "socket":   the service mounts the engine's socket: delivery passes DOCKER_SOCKET_GID, its group;
#   "sbom":     the SBOM's path in the image, for example "/app/META-INF/sbom/application.cdx.json";
#   "health" and "smoke": URLs that must answer 200 after the deployment;
#   "database": "container", "name", "owner", "ownerSecret", "runtime", "runtimeSecret" (owner for
#               Flyway, data-only runtime role for the service, DEC-013 K26 Q1), "backups" (the volume,
#               DEC-013 K26 Q2) and "network" (the internal network that only the service and its
#               database join, DEC-013 K9), all as declared in deploy/local/compose.yaml; "image" when it
#               is not DATABASE_IMAGE;
#   "objects":  optional object storage (DEC-017): "container" and "port" of the store, "bucket",
#               "image" (the one Compose runs), "network" (only the service and its store join),
#               "backups" (the volume), "accessKey" and "secretKey" (names of secrets), "table" and
#               "listing" (SQL giving "<key> <SHA-256>" of every object that must be restorable);
#   "access":   optional: the deployment has people (scripts/people_access.py): the "realm" they sign in
#               to and the clients of the "recipients" of shares;
#   "test":     settings of its throwaway test stack (scripts/test-deployed.py).
# A service without a database has no "database" entry: nothing is backed up or drilled for it.
DATASETS = ["dataset:orders-by-day", "dataset:order-deliveries", "dataset:customer-changes", "dataset:order-totals"]
SERVICES = {
    "factory": {
        "image": "FACTORY_IMAGE",
        # Keycloak, the single sign-on provider of the stack (DEC-016), has its secrets here too.
        "secrets": {"FACTORY_DB_PASSWORD": "password", "FACTORY_DB_RUNTIME_PASSWORD": "password",
                    "KEYCLOAK_DB_PASSWORD": "password", "KEYCLOAK_ADMIN_PASSWORD": "password",
                    "FACTORY_STORE_ACCESS_KEY": "password", "FACTORY_STORE_SECRET_KEY": "password",
                    "FACTORY_KEYCLOAK_CLIENT_SECRET": "password"},
        "settings": {"FACTORY_FEATURES_PROJECTS": "true", "FACTORY_FEATURES_SPECS": "true",
                     "FACTORY_FEATURES_RUNS": "true", "FACTORY_FEATURES_MCP": "true",
                     "FACTORY_FEATURES_DESIGN_STAGES": "true", "FACTORY_FEATURES_CONSOLE": "true",
                     "FACTORY_FEATURES_SCAFFOLDING": "true",
                     "FACTORY_FEATURES_CODE_SUBMISSION": "true", "FACTORY_FEATURES_SANDBOX": "true",
                     "FACTORY_FEATURES_REVIEW": "true",
                     "FACTORY_FEATURES_CODE_APPROVAL": "true"},
        "sbom": "/app/META-INF/sbom/application.cdx.json",
        "cli": "/app/kbi-factory-cli.jar",
        "health": "http://127.0.0.1:18100/actuator/health",
        "smoke": ["http://127.0.0.1:18100/actuator/health/readiness"],
        "database": {"container": "factory-db", "name": "factory", "owner": "factory",
                     "ownerSecret": "FACTORY_DB_PASSWORD", "runtime": "factory_app",
                     "runtimeSecret": "FACTORY_DB_RUNTIME_PASSWORD", "backups": "factory-db-backups",
                     "network": "factory-data"},
        "objects": {"container": "factory-store", "port": "8333", "bucket": "factory-artifacts",
                    "image": "chrislusf/seaweedfs:4.59@sha256:"
                             "99e4fa17c0e5e449e75faa67957a6216b4c342f9c5ab868474c25d5f028c3aef",
                    "network": "factory-objects", "backups": "factory-store-backups",
                    "accessKey": "FACTORY_STORE_ACCESS_KEY", "secretKey": "FACTORY_STORE_SECRET_KEY",
                    "table": "artifact",
                    # Content that expired or is being deleted is not part of a backup (PRD-002 FR-006).
                    "listing": "select 'projects/' || project_id || '/artifacts/' || id || ' ' || sha256 "
                               "from artifact where content_deleted_at is null and expired_at is null "
                               "and (expires_at is null or expires_at > now()) order by 1"},
        "test": {
            "port": "28100",
            # The sandbox runner runs beside the factory and signs in to the stack's Keycloak.
            "dependencies": ["sandbox-runner"],
            "checks": [{"name": "the sandbox runner asks the factory for work",
                        "sql": "select count(*) > 0 from sandbox_runner"}],
            # Callers the end-to-end tests sign in as, each with its realm roles.
            "identity": {"container": "keycloak", "realm": "factory", "audience": "factory-api",
                         "clients": {"e2e-admin": [], "e2e-user": []},
                         # People who sign in at the web console in the browser tests.
                         "users": ["e2e-person"]},
        },
    },
    # Builds submitted code (PRD-009). It has no API and no database of its own.
    "sandbox-runner": {
        "image": "SANDBOX_RUNNER_IMAGE",
        "secrets": {"SANDBOX_RUNNER_KEYCLOAK_CLIENT_SECRET": "password"},
        "settings": {},
        "socket": True,
        "sbom": "/app/META-INF/sbom/application.cdx.json",
        "health": "http://127.0.0.1:18110/actuator/health",
        "smoke": ["http://127.0.0.1:18110/actuator/health/readiness"],
        "test": {"port": "28110", "testedBy": "factory"},
    },
    # The data platform (PRD-015 and later): sources, pipelines and what they feed.
    "etl": {
        "image": "ETL_IMAGE",
        "secrets": {"ETL_DB_PASSWORD": "password", "ETL_DB_RUNTIME_PASSWORD": "password",
                    # How the service signs in to Vault, which holds the credentials of the sources.
                    "ETL_VAULT_SECRET_ID": "password",
                    # The same for Kafka Connect, which may read only the captured sources (PRD-020).
                    "ETL_CONNECT_VAULT_SECRET_ID": "password",
                    "ETL_LAKE_ACCESS_KEY": "password", "ETL_LAKE_SECRET_KEY": "password",
                    # What the service shows to Spark, which works for whoever knows it (PRD-021).
                    "ETL_SPARK_PASSWORD": "password",
                    # The roles of the warehouse, and what the service shows to dbt (PRD-022).
                    "ETL_WAREHOUSE_PASSWORD": "password", "ETL_WAREHOUSE_SINK_PASSWORD": "password",
                    "ETL_WAREHOUSE_DBT_PASSWORD": "password", "ETL_WAREHOUSE_READER_PASSWORD": "password",
                    "ETL_WAREHOUSE_API_PASSWORD": "password", "ETL_WAREHOUSE_DASHBOARDS_PASSWORD": "password",
                    # How the service changes the scopes of recipients in Keycloak (PRD-026).
                    "ETL_KEYCLOAK_CLIENT_SECRET": "password",
                    # The directory of people and the dashboards that they sign in to (PRD-026).
                    "DIRECTORY_ADMIN_PASSWORD": "password", "DIRECTORY_READER_PASSWORD": "password",
                    "DIRECTORY_JWT_SECRET": "password", "DIRECTORY_KEY_SEED": "password",
                    "METABASE_DB_PASSWORD": "password", "METABASE_ADMIN_PASSWORD": "password",
                    "METABASE_SESSION_KEY": "password",
                    "ETL_DBT_PASSWORD": "password"},
        "settings": {"ETL_FEATURES_SOURCE_REGISTRY": "true", "ETL_FEATURES_ORCHESTRATOR": "true",
                     "ETL_FEATURES_BATCH_EXTRACTION": "true", "ETL_FEATURES_EVENT_INGESTION": "true",
                     "ETL_FEATURES_STREAM_PROCESSING": "true", "ETL_FEATURES_CHANGE_CAPTURE": "true",
                     "ETL_FEATURES_LAKEHOUSE": "true", "ETL_FEATURES_WAREHOUSE": "true",
                     "ETL_FEATURES_DATA_QUALITY": "true", "ETL_FEATURES_DATA_API": "true",
                     "ETL_FEATURES_DASHBOARDS_AND_SHARING": "true",
                     # Who gets a workspace in the warehouse, by name in the directory, separated by commas.
                     "ETL_SHARING_ANALYSTS": ""},
        # More containers of the same image, each with its own modules on (DEC-032 Q1).
        "containers": ["etl-extractor", "etl-ingest", "etl-stream", "etl-connect", "etl-transform",
                       "etl-spark", "etl-warehouse", "etl-dbt", "etl-data-api", "directory", "metabase", "metabase-db"],
        # People, their sign-on and the dashboards (scripts/people_access.py), with the clients of recipients.
        "access": {"realm": "factory", "recipients": ["pretend-partner"]},
        # Images of its own beside the service's, released with it: Kafka Connect with the reviewed
        # connectors (PRD-020), Spark (PRD-021) and dbt (PRD-022).
        "companions": {"etl-connect": {"image": "ETL_CONNECT_IMAGE",
                                       "dockerfile": "services/etl/connect/Dockerfile"},
                       "etl-spark": {"image": "ETL_SPARK_IMAGE",
                                     "dockerfile": "services/etl/spark/Dockerfile"},
                       "etl-dbt": {"image": "ETL_DBT_IMAGE",
                                   "dockerfile": "services/etl/dbt/Dockerfile"}},
        # Object storage that is not backed up: the lake can be read again from its sources (DEC-033).
        "buckets": [{"container": "etl-lake", "bucket": "etl-lake"}],
        "sbom": "/app/META-INF/sbom/application.cdx.json",
        "health": "http://127.0.0.1:18120/actuator/health",
        "smoke": ["http://127.0.0.1:18120/actuator/health/readiness"],
        "database": {"container": "etl-db", "name": "etl", "owner": "etl",
                     "ownerSecret": "ETL_DB_PASSWORD", "runtime": "etl_app",
                     "runtimeSecret": "ETL_DB_RUNTIME_PASSWORD", "backups": "etl-db-backups",
                     "network": "etl-data",
                     # PostgreSQL 17 with pgvector, which later milestones need (DEC-033).
                     "image": "pgvector/pgvector:pg17@sha256:"
                              "5b07d56d9dff59b4dcfa6bb385f1870c9c4a2f30389bab4444e8d361e0739061"},
        "test": {
            "port": "28120",
            "identity": {"container": "keycloak", "realm": "factory", "audience": "etl-api",
                         # "<client>:<role>" is a role of a client, here of the service itself.
                         "clients": {"e2e-admin": ["etl-api:administrator"],
                                     "e2e-operator": ["etl-api:operator"], "e2e-user": ["etl-api:reader"],
                                     "e2e-application": [], "e2e-partner": [],
                                     # Its rights come from a share (PRD-026).
                                     "pretend-partner": []},
                         # What each may read through the data API (PRD-024); the first caller, whom the
                         # fuzzer uses, everything.
                         "scopes": {"e2e-admin": DATASETS + ["dataset:customer-changes:restricted"],
                                    "e2e-application": DATASETS, "e2e-partner": ["dataset:orders-by-day"]}},
            # Containers that answer some paths of the API, on ports of their own.
            "modules": [{"container": "etl-ingest", "port": "28121", "paths": "^/v1/events/"},
                        {"container": "etl-stream", "port": "28122", "paths": "^/v1/dead-letters/"},
                        {"container": "etl-transform", "port": "28123", "paths": "^/v1/(tables/|quality-results|erasures|shares|live-boards/)"},
                        {"container": "etl-data-api", "port": "28124", "paths": "^/v1/(datasets|graphql)"}],
            # Credentials that the end-to-end tests need in the throwaway stack's Vault.
            "vault": {"container": "vault", "path": "etl/e2e/sender", "fields": ["signing_key", "key"]},
            # People in the stack's directory; the first one is an analyst and may see the live boards.
            "people": ["e2e-analyst", "e2e-leaver"],
            "personRoles": ["etl-api:reader"],
            "settings": {"ETL_SHARING_ANALYSTS": "e2e-analyst"},
        },
    },
}
PROJECT = "kbi-local"  # the Compose project name in deploy/local/compose.yaml
# The PostgreSQL image of the databases, used to take and restore backups; the self-test keeps it in
# step with deploy/local/compose.yaml.
PROMETHEUS_IMAGE = "prom/prometheus:v3.16.0@sha256:e04987641b57704f408e31f6373ba4138ecf27cb4a165d24aabb6c38fddd0f06"
ALERTMANAGER_IMAGE = "prom/alertmanager:v0.35.1@sha256:4e3d029e69c7f61dd53a2b31a3dc427a2b81736cffca185c0854075e07969e36"
DATABASE_IMAGE = "postgres:17-alpine@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73"
BACKUPS_KEPT = 5
# Where people_access.py reaches the containers of the local deployment.
ACCESS_PORTS = {"DIRECTORY_PORT": "18170", "METABASE_PORT": "18130", "ETL_TRANSFORM_PORT": "18123"}
COMMAND_TIMEOUT = 1800  # seconds; a Docker that stopped answering must not hang a run for hours


class DeliveryError(Exception):
    pass


class Shell:
    """External effects, replaced in scripts/test-deliver-local.py."""

    def run(self, command, env=None, input=None, check=True):
        try:
            result = subprocess.run(command, cwd=REPO, text=True, capture_output=True, input=input,
                                    env={**os.environ, **(env or {})}, timeout=COMMAND_TIMEOUT)
        except subprocess.TimeoutExpired:
            raise DeliveryError(f"{' '.join(command[:3])} ... did not finish within {COMMAND_TIMEOUT} s") from None
        if check and result.returncode != 0:
            raise DeliveryError(f"{' '.join(command[:3])} ... failed ({result.returncode}): "
                                f"{(result.stderr or result.stdout).strip()[-600:]}")
        return result

    def get(self, url):
        """HTTP status and body of a GET, or (0, error) when nothing answers."""
        try:
            with urllib.request.urlopen(url, timeout=10) as response:
                return response.status, response.read().decode("utf-8", "replace")
        except urllib.error.HTTPError as error:
            return error.code, ""
        except OSError as error:
            return 0, str(error)

    def provision_access(self, env, config, ports=ACCESS_PORTS, project=None, people=None):
        """Prepares the directory, the sign-on and the dashboards (scripts/people_access.py)."""
        def execute(*args, input=None):
            return compose(self, env, *args, input=input, project=project).stdout

        try:
            people_access.provision(env, execute, ports, config, people)
        except people_access.AccessError as error:
            raise DeliveryError(str(error)) from None

    def tool(self, name):
        return self.run([sys.executable, str(REPO / "scripts/tools.py"), "path", name]).stdout.strip()

    def keychain_get(self, name):
        result = self.run(["security", "find-generic-password", "-a", os.environ.get("USER", ""), "-s",
                           KEYCHAIN + name, "-w"], check=False)
        return result.stdout.strip() if result.returncode == 0 else None

    def keychain_set(self, name, value):
        if not SAFE.fullmatch(value):
            raise DeliveryError(f"{name}: refusing to store a value with unexpected characters")
        # Through stdin, so the value never appears in a process list.
        self.run(["security", "-i"], input=f"add-generic-password -U -a {os.environ.get('USER', '')} "
                                           f"-s {KEYCHAIN}{name} -w {value}\n")

    def state(self, service):
        file = STATE / f"{service}.json"
        return json.loads(file.read_text(encoding="utf-8")) if file.is_file() else {}

    def save_state(self, service, state):
        STATE.mkdir(parents=True, exist_ok=True)
        (STATE / f"{service}.json").write_text(json.dumps(state, indent=2) + "\n", encoding="utf-8")


def generate(kind, sh):
    if kind == "password":
        return random.token_urlsafe(32)
    if kind == "aes256":
        return base64.b64encode(os.urandom(32)).decode()
    if kind == "rsa":
        pem = sh.run(["openssl", "genpkey", "-algorithm", "RSA", "-pkeyopt", "rsa_keygen_bits:3072"]).stdout
        return "".join(line for line in pem.splitlines() if line and not line.startswith("-----"))
    if kind == "ec":
        pem = sh.run(["openssl", "genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256"]).stdout
        return "".join(line for line in pem.splitlines() if line and not line.startswith("-----"))
    raise DeliveryError(f"unknown secret kind {kind}")


def public_key(private_key, sh):
    """The Base64 SubjectPublicKeyInfo of an RSA private key (PKCS#8 Base64 body); the key travels
    to openssl on stdin, never on a command line."""
    pem = "-----BEGIN PRIVATE KEY-----\n" + private_key + "\n-----END PRIVATE KEY-----\n"
    out = sh.run(["openssl", "pkey", "-pubout"], input=pem).stdout
    return "".join(line for line in out.splitlines() if line and not line.startswith("-----"))


def derived(env, sh):
    """What the environment derives from its secrets: the public keys services get of a private key."""
    for config in SERVICES.values():
        for name, private in config.get("public", {}).items():
            env[name] = public_key(env[private], sh)
    return env


def socket_group(sh):
    """The group that owns the engine's socket inside a container (0 on Docker Desktop): a service
    that mounts it, and does not run as root, joins that group."""
    result = sh.run(["docker", "run", "--rm", "--network", "none", "-v", "/var/run/docker.sock:/var/run/docker.sock",
                     DATABASE_IMAGE, "stat", "-c", "%g", "/var/run/docker.sock"])
    return result.stdout.strip() or "0"


def prometheus_files():
    """Prometheus's configuration and the SLO rules Sloth generated from each service's slo.yaml
    (DEC-013 K38 Q2, Q3) with the service's own alerts, by their path in the configuration volume."""
    files = {"prometheus.yml": (REPO / "deploy/local/prometheus.yml").read_bytes()}
    for name in SERVICES:
        files[f"rules/{name}.yaml"] = (REPO / "services" / name / "slo-rules.yaml").read_bytes()
        alerts = REPO / "services" / name / "alert-rules.yaml"
        if alerts.is_file():
            files[f"rules/{name}-alerts.yaml"] = alerts.read_bytes()
    return files


def alertmanager_files():
    """Whom Alertmanager mails, and what (PRD-023 FR-003)."""
    return {name: (REPO / "deploy/local" / name).read_bytes() for name in ("alertmanager.yml", "alertmanager.tmpl")}


def provision_monitoring(sh, env, project=None):
    """Fill the configuration volumes of Prometheus and Alertmanager."""
    provision(sh, env, "alertmanager", ALERTMANAGER_IMAGE, alertmanager_files(), project)
    provision(sh, env, "prometheus", PROMETHEUS_IMAGE, prometheus_files(), project)


def provision(sh, env, name, image, files, project):
    """Copy the files into the container's configuration volume, as a tar on stdin (no host mount), and
    restart it so that it loads them."""
    buffer = io.BytesIO()
    with tarfile.open(fileobj=buffer, mode="w") as archive:
        for path, data in sorted(files.items()):
            info = tarfile.TarInfo(path)
            info.size, info.mode = len(data), 0o444
            archive.addfile(info, io.BytesIO(data))
    compose(sh, env, "create", name, project=project)
    old = " ".join(sorted({f"/etc/{name}/{path.split('/')[0]}" for path in files}))
    sh.run(["docker", "run", "--rm", "-i", "--network", "none", "--entrypoint", "sh",
            "-v", f"{project or PROJECT}_{name}-config:/etc/{name}", image, "-c",
            f"rm -rf {old} && base64 -d | tar -x -C /etc/{name}"],
           input=base64.b64encode(buffer.getvalue()).decode("ascii"))
    compose(sh, env, "up", "-d", "--force-recreate", "--wait", name, project=project)


def ensure_secrets(sh, say):
    """The environment of every deployable service, creating missing secrets in the Keychain."""
    env = {}
    for service in SERVICES.values():
        env.update(service["settings"])
        for name in service.get("optional", []):
            env[name] = sh.keychain_get(name) or ""
        for name, kind in service["secrets"].items():
            value = sh.keychain_get(name)
            if value is None:
                value = generate(kind, sh)
                sh.keychain_set(name, value)
                say(f"  created {name} in the Keychain ({KEYCHAIN}{name})")
            env[name] = value
    return derived(env, sh)


def ensure_signing_key(sh, directory, say):
    """Cosign's environment and public key file; the key pair is created once, in the Keychain."""
    password = sh.keychain_get("COSIGN_PASSWORD")
    private = sh.keychain_get("COSIGN_PRIVATE_KEY")
    public = sh.keychain_get("COSIGN_PUBLIC_KEY")
    if not (password and private and public):
        password = random.token_urlsafe(32)
        sh.run([sh.tool("cosign"), "generate-key-pair", "--output-key-prefix", str(directory / "cosign")],
               env={"COSIGN_PASSWORD": password})
        private = base64.b64encode((directory / "cosign.key").read_bytes()).decode()
        public = base64.b64encode((directory / "cosign.pub").read_bytes()).decode()
        (directory / "cosign.key").unlink()
        for name, value in (("COSIGN_PASSWORD", password), ("COSIGN_PRIVATE_KEY", private),
                            ("COSIGN_PUBLIC_KEY", public)):
            sh.keychain_set(name, value)
        say("  created the Cosign signing key in the Keychain (kbi-local/COSIGN_*)")
    key = directory / "cosign.pub"
    key.write_bytes(base64.b64decode(public))
    return {"COSIGN_PASSWORD": password, "COSIGN_PRIVATE_KEY": base64.b64decode(private).decode()}, key


def compose(sh, env, *args, input=None, project=None):
    """docker compose on deploy/local/compose.yaml; another project name gives a separate stack."""
    named = ["-p", project] if project else []
    return sh.run(["docker", "compose", "-f", str(COMPOSE), *named, *args], env=env, input=input)


def psql(sh, env, database, sql, project=None):
    """Run SQL as the owner inside the database container; the SQL travels on stdin."""
    return compose(sh, env, "exec", "-T", database["container"], "psql", "-v", "ON_ERROR_STOP=1", "-At", "-q",
                   "-U", database["owner"], "-d", database["name"], input=sql, project=project).stdout.strip()


def provision_runtime_role(sh, env, database, project=None):
    """Create or update the runtime role; migrations grant it data access (DEC-013 K26 Q1)."""
    role, password = database["runtime"], env[database["runtimeSecret"]]
    psql(sh, env, database, project=project, sql=f"""
do $$ begin
  if not exists (select from pg_roles where rolname = '{role}') then create role {role} login; end if;
end $$;
alter role {role} with login nosuperuser nocreatedb nocreaterole noinherit password '{password}';
""")


def database_image(database):
    """The image that runs, backs up and restores a service's database."""
    return database.get("image", DATABASE_IMAGE)


def backup_command(database, sql_tool, arguments):
    """A one-off container on the database's network with the backups volume; PGPASSWORD comes from
    the environment of this process, never from a command line."""
    return ["docker", "run", "--rm", "--network", f"{PROJECT}_{database['network']}", "-e", "PGPASSWORD",
            "-v", f"{PROJECT}_{database['backups']}:/backups", database_image(database), "sh", "-c",
            f"{sql_tool} -h {database['container']} -U {database['owner']} -d {database['name']} {arguments}"]


def backup(sh, env, database, label):
    """pg_dump in custom format before a deployment; only the last BACKUPS_KEPT are kept (DEC-013 K26 Q2)."""
    name = f"{datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%SZ')}-{label}.dump"
    prune = f"&& ls -1t /backups/*.dump | tail -n +{BACKUPS_KEPT + 1} | xargs -r rm --"
    sh.run(backup_command(database, "pg_dump", f"-Fc -f /backups/{name} {prune}"),
           env={"PGPASSWORD": env[database["ownerSecret"]]})
    return name


def containers(service, config):
    """Every container that a release of the service replaces; the first answers its health checks."""
    return [service, *config.get("containers", [])]


def provision_buckets(sh, env, config, project=None):
    """Start the service's object stores and create the buckets that are missing."""
    for objects in ([config["objects"]] if config.get("objects") else []) + config.get("buckets", []):
        provision_bucket(sh, env, objects, project=project)


def provision_bucket(sh, env, objects, project=None):
    """Start the object store and create its bucket if it is missing."""
    compose(sh, env, "up", "-d", "--wait", objects["container"], project=project)
    compose(sh, env, "exec", "-T", objects["container"], "sh", "-c", object_storage.bucket_script(objects),
            project=project)


def object_listing(sh, env, database, objects):
    """The "<key> <SHA-256>" lines of the objects the database names; empty before the schema has them."""
    command = ["docker", "run", "--rm", "-i", "--network", f"{PROJECT}_{database['network']}",
               "-e", "PGPASSWORD", DATABASE_IMAGE, "psql", "-X", "-v", "ON_ERROR_STOP=1", "-At", "-q",
               "-h", database["container"], "-U", database["owner"], "-d", database["name"]]

    def query(sql):
        return sh.run(command, env={"PGPASSWORD": env[database["ownerSecret"]]}, input=sql).stdout.strip()

    if query(f"select to_regclass('public.{objects['table']}') is not null") != "t":
        return ""
    return query(objects["listing"])


def backup_all(sh, env, config, label):
    """Back up the database and, after it, the objects it names; returns the dump's name."""
    database, objects = config["database"], config.get("objects")
    saved = backup(sh, env, database, label)
    if objects:
        try:
            object_storage.backup(sh, env, objects, f"{PROJECT}_{objects['network']}",
                                  f"{PROJECT}_{objects['backups']}",
                                  object_listing(sh, env, database, objects), saved)
        except object_storage.ObjectStorageError as error:
            raise DeliveryError(str(error)) from None
    return saved


def companions(config):
    """The images that a release of the service carries beside its own, by name."""
    return config.get("companions", {})


def build_and_push(sh, name, dockerfile, version, commit, say):
    """Build an image once, push it to the local registry and return its reference by digest."""
    tagged = f"{REGISTRY}/kbi/{name}:{version}"
    sh.run(["docker", "build", "--quiet", "-f", dockerfile, "-t", tagged,
            "--label", f"org.opencontainers.image.version={version}",
            "--label", f"org.opencontainers.image.revision={commit}", "."])
    sh.run(["docker", "push", "--quiet", tagged])
    digests = sh.run(["docker", "inspect", "--format", "{{json .RepoDigests}}", tagged]).stdout
    image = next((d for d in json.loads(digests) if d.startswith(f"{REGISTRY}/kbi/{name}@sha256:")), None)
    if image is None:
        raise DeliveryError(f"{tagged} has no digest in {REGISTRY}")
    say(f"  {image}")
    return image


def sign_and_verify(sh, name, image, sbom, statement, say):
    """Sign the image, attest its SBOM and provenance, and verify all three with the public key."""
    cosign = sh.tool("cosign")
    with tempfile.TemporaryDirectory(prefix="kbi-delivery-") as temporary:
        directory = Path(temporary)
        os.chmod(directory, 0o700)
        signing, public_key = ensure_signing_key(sh, directory, say)
        container = sh.run(["docker", "create", image]).stdout.strip()
        try:
            sh.run(["docker", "cp", f"{container}:{sbom}", str(directory / "sbom.json")])
        finally:
            sh.run(["docker", "rm", container], check=False)
        (directory / "provenance.json").write_text(json.dumps(statement))
        key = ["--key", "env://COSIGN_PRIVATE_KEY"]
        sh.run([cosign, "sign", *key, *COSIGN_FLAGS, image], env=signing)
        sh.run([cosign, "attest", *key, *COSIGN_FLAGS, "--type", "cyclonedx", "--predicate",
                str(directory / "sbom.json"), image], env=signing)
        sh.run([cosign, "attest", *key, *COSIGN_FLAGS, "--type", "slsaprovenance1", "--predicate",
                str(directory / "provenance.json"), image], env=signing)
        result = sh.run([cosign, "verify", "--key", str(public_key), *VERIFY_FLAGS, image], check=False)
        checked(f"signature {name}", result.returncode, result.stdout,
                f"{image}: the signature does not verify; nothing was deployed", say)
        for kind in ("cyclonedx", "slsaprovenance1"):
            result = sh.run([cosign, "verify-attestation", "--key", str(public_key), *VERIFY_FLAGS, "--type", kind,
                             image], check=False)
            checked(f"attestation {kind} {name}", result.returncode, result.stdout,
                    f"{image}: the {kind} attestation does not verify; nothing was deployed", say)


def provenance(service, version, commit, started, dockerfile=None):
    """An SLSA v1 provenance predicate: what was built, from which commit, by which builder."""
    return {
        "buildDefinition": {
            "buildType": "https://kbi.local/deliver-local/v1",
            "externalParameters": {"service": service, "version": version,
                                   "dockerfile": dockerfile or f"services/{service}/Dockerfile"},
            "resolvedDependencies": [{"uri": "git+local", "digest": {"gitCommit": commit}}],
        },
        "runDetails": {
            "builder": {"id": BUILDER},
            "metadata": {"invocationId": str(uuid.uuid4()), "startedOn": started,
                         "finishedOn": datetime.now(timezone.utc).isoformat(timespec="seconds")},
        },
    }


def healthy(sh, config):
    status, body = sh.get(config["health"])
    if status != 200 or '"UP"' not in body:
        return f"health {config['health']} answered {status}"
    for url in config["smoke"]:
        status, _ = sh.get(url)
        if status != 200:
            return f"smoke test {url} answered {status}"
    return None


def verification_mode():
    """Whether delivery blocks on a failed check or reports a warning (DEC-012)."""
    return verification.mode(REPO)


def checked(name, status, output, refusal, say):
    """Judge a delivery check; refuse in block mode, warn in warning mode (DEC-012)."""
    result = verification.outcome(status, repo=REPO, current_mode=verification_mode())
    if result == "failed":
        raise DeliveryError(refusal)
    if result == "warning":
        say(f"  WARNING: {refusal.split(';')[0]} (DEC-012 warning mode)")


def release_cli(sh, image, path, service, version):
    """Copies the command line out of the released image (PRD-013 FR-007)."""
    releases = REPO / "deploy/local/.state/releases"
    releases.mkdir(parents=True, exist_ok=True)
    jar = releases / f"{service}-cli-{version}.jar"
    container = sh.run(["docker", "create", image]).stdout.strip()
    try:
        sh.run(["docker", "cp", f"{container}:{path}", str(jar)])
    finally:
        sh.run(["docker", "rm", container], check=False)
    return jar


def deliver(service, sh=None, say=print):
    sh = sh or Shell()
    if service not in SERVICES:
        raise DeliveryError(f"unknown service {service}; deployable: {', '.join(SERVICES)}")
    config = SERVICES[service]
    if sh.run(["git", "status", "--porcelain"]).stdout.strip():
        raise DeliveryError("uncommitted changes: commit them first, a release is built from a commit")
    commit = sh.run(["git", "rev-parse", "HEAD"]).stdout.strip()
    tag, previous_version = release_version.last_release(service)
    version = release_version.next_version(previous_version, release_version.pom_version(service),
                                           release_version.commits_since(service, tag))
    if version is None:
        say(f"{service}: nothing to release since {tag}.")
        return 0
    started = datetime.now(timezone.utc).isoformat(timespec="seconds")
    say(f"{service} {version} from {commit[:12]}")

    env = ensure_secrets(sh, say)
    state = sh.state(service)
    for other, other_config in SERVICES.items():
        deployed = sh.state(other)
        env[other_config["image"]] = deployed.get("current", "scratch")
        for name, companion in companions(other_config).items():
            env[companion["image"]] = deployed.get("companions", {}).get(name, "scratch")
    if config.get("socket"):
        env["DOCKER_SOCKET_GID"] = socket_group(sh)
    compose(sh, env, "up", "-d", "--wait", "registry")

    say("- build once and push")
    image = build_and_push(sh, service, f"services/{service}/Dockerfile", version, commit, say)
    beside = {name: build_and_push(sh, name, companion["dockerfile"], version, commit, say)
              for name, companion in companions(config).items()}

    say("- check the image")
    for name, reference in {service: image, **beside}.items():
        result = sh.run([sys.executable, str(REPO / "scripts/check-image.py"), "--image", reference, name], check=False)
        checked(f"image {name}", result.returncode, result.stdout,
                f"{reference} failed its checks (scripts/check-image.py); nothing was deployed", say)

    say("- sign, attest and verify")
    sign_and_verify(sh, service, image, config["sbom"], provenance(service, version, commit, started), say)
    for name, reference in beside.items():
        sign_and_verify(sh, name, reference, config["sbom"],
                        provenance(name, version, commit, started, companions(config)[name]["dockerfile"]), say)

    say("- end-to-end tests against a throwaway stack")
    # The digest runs with fresh data and its own ports; the deployment below happens only after
    # its workflows pass (DEC-013 K25 Q3), so the persistent data is never used by tests. Then the
    # release deployed now runs against the schema the new digest migrated (DEC-013 K32 Q2).
    previous = state.get("current")
    tests = [sys.executable, str(REPO / "scripts/test-deployed.py"), service, "--image", image]
    tests += [part for name, reference in beside.items() for part in ("--companion", f"{name}={reference}")]
    if previous:
        tests += ["--previous", previous]
    result = sh.run(tests, check=False)
    checked(f"deployed tests {service}", result.returncode, result.stdout,
            f"{image} failed its end-to-end tests or the previous release failed against its "
            "schema (scripts/test-deployed.py); nothing was deployed", say)

    database, saved = config.get("database"), None
    if database:
        say("- database: runtime role and backup")
        compose(sh, env, "up", "-d", "--wait", database["container"])
        provision_runtime_role(sh, env, database)
        provision_buckets(sh, env, config)
        saved = backup_all(sh, env, config, f"before-{version}")
        say(f"  backup {saved} in volume {PROJECT}_{database['backups']}")

        say("- restore drill of the backup")
        # The backup must restore before the new release migrates the data (STD-DB-09, STD-REL-09);
        # the passwords reach the drill as environment variables.
        secrets = {name: env[name] for name in (database["ownerSecret"], database["runtimeSecret"])}
        result = sh.run([sys.executable, str(REPO / "scripts/restore-drill.py"), service, "--backup", saved],
                        env=secrets, check=False)
        for line in result.stdout.splitlines()[:2]:
            say(f"  {line.strip()}")
        checked(f"restore drill {service}", result.returncode, result.stdout,
                f"backup {saved} failed its restore drill (scripts/restore-drill.py); nothing was deployed", say)

    say("- metrics: configuration of Prometheus and Alertmanager, SLO rules and alerts")
    provision_monitoring(sh, env)

    say("- deploy by digest")
    env[config["image"]] = image
    env.update({companions(config)[name]["image"]: reference for name, reference in beside.items()})
    problem = None
    try:
        compose(sh, env, "up", "-d", "--wait", "--wait-timeout", "300", *containers(service, config))
        if config.get("access"):
            say("- people: directory, sign-on and dashboards")
            sh.provision_access(env, config["access"])
    except DeliveryError as error:
        problem = f"not healthy: {error}"
    problem = problem or healthy(sh, config)
    if problem:
        say(f"  {problem}")
        if previous:
            # The previous release passed against this schema before deploying (DEC-013 K32 Q2), so the
            # rollback keeps what was written meanwhile; the backup stays for a manual restore (Q3).
            kept = f", keeping the data; backup {saved} stays available" if saved else ""
            say(f"- roll back to {previous}{kept}")
            env[config["image"]] = previous
            before = state.get("companions", {})
            env.update({companion["image"]: before[name] for name, companion in companions(config).items()
                        if name in before})
            compose(sh, env, "up", "-d", "--wait", "--wait-timeout", "300", *containers(service, config))
        else:
            say("  no previous version to roll back to; stopping the service")
            compose(sh, env, "stop", *containers(service, config))
        raise DeliveryError(f"{service} {version} was not deployed: {problem}")

    sh.save_state(service, {"current": image, "previous": previous, "companions": beside, "version": version, "commit": commit,
                            "deployedAt": datetime.now(timezone.utc).isoformat(timespec="seconds")})
    if config.get("cli"):
        say(f"- command line: {release_cli(sh, image, config['cli'], service, version)}")
    # An annotated tag carries the release notes from the commits (DEC-013 K27 Q1).
    release_notes = changelog.notes(release_version.commits_since(service, tag)) or "No releasable changes."
    sh.run(["git", "tag", "-a", "--cleanup=verbatim", f"{service}-v{version}", "-m", f"{service} {version}\n\n{release_notes}", commit])
    say(f"{service} {version} is deployed: {image}; tagged {service}-v{version}.")
    return 0


def main(argv):
    if len(argv) != 1 or argv[0].startswith("-"):
        print(__doc__, file=sys.stderr)
        return 2
    try:
        return deliver(argv[0])
    except DeliveryError as error:
        print(f"Delivery failed: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
