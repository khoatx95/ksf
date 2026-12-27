# Local delivery

Services are delivered to Docker Compose on the developer's machine only
([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K24). Nothing is pushed to a remote
registry or deployed elsewhere.

```sh
python3 scripts/deliver-local.py <service>
```

The services are [factory](../../services/factory/README.md) and
[sandbox-runner](../../services/sandbox-runner/README.md), which builds the code the factory takes:
deliver both, or submitted code waits; and [etl](../../services/etl/README.md). A service becomes deployable when it has a `Dockerfile`, its
containers in [compose.yaml](compose.yaml) and an entry in `SERVICES` of
[scripts/deliver-local.py](../../scripts/deliver-local.py), which documents the fields. A service
that needs another is delivered after it.

The script:

1. refuses uncommitted changes, because a release is built from a commit;
2. computes the next version from the service's commits
   ([release versions](../../config/commits/README.md#release-versions)) and stops when nothing
   since the last release is releasable;
3. starts the local registry on `localhost:5005`, builds the image once, pushes it and uses only
   its digest from then on;
4. checks that digest: structure test and vulnerability gate (`scripts/check-image.py`), and runs
   the end-to-end tests against it in a throwaway stack (`scripts/test-deployed.py`, below), then
   the release deployed now against the schema the new digest migrated
   ([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K32 Q2);
5. signs it with Cosign, attests its SBOM and SLSA build provenance, and verifies all three;
6. for a service with a database, creates or updates its runtime role and, with object storage, its
   bucket, and backs the database and its objects up; deploys the digest with
   Compose, waits for the health check and runs smoke tests; on failure it redeploys the previous
   digest and keeps the data, which the previous release was shown to handle (DEC-013 K32 Q3);
   An image that is released together with a service (`companions` in `SERVICES`, such as `etl-connect`)
   goes through the same steps and is rolled back with it;
7. records the deployed and previous digest in `deploy/local/.state/` and tags the commit
   `<service>-v<version>` locally, with release notes generated from the commits
   ([release notes](../../config/commits/README.md#release-notes)).

How to operate a deployed service, including restore, manual rollback and key rotation, is in its
runbook, `services/<name>/RUNBOOK.md`
([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K27 Q2).

## Secrets

The first run creates every secret and the signing key in the macOS Keychain, under
`kbi-local/<NAME>`:

| Keychain item | Meaning |
|---|---|
| `kbi-local/COSIGN_PRIVATE_KEY`, `COSIGN_PASSWORD`, `COSIGN_PUBLIC_KEY` | Image signing key pair |
| `kbi-local/<SERVICE>_DB_PASSWORD` | Password of a service's database owner, which only Flyway uses |
| `kbi-local/<SERVICE>_DB_RUNTIME_PASSWORD` | Password of a service's runtime role, which reads and writes rows only |
| `kbi-local/<SERVICE>_<NAME>` | The other secrets a service declares in `SERVICES`: passwords, RSA 3072 keys or AES-256 keys |
| `kbi-local/KEYCLOAK_ADMIN_PASSWORD`, `KEYCLOAK_DB_PASSWORD` | The first Keycloak administrator and Keycloak's database ([DEC-016](../../knowledge/decisions/DEC-016-factory-identity.md)) |

Read one with `security find-generic-password -a "$USER" -s kbi-local/<NAME> -w`.
The script passes secrets to Compose as environment variables of its process; they are never
written to a file or put on a command line.

## Running services

| Service | Address | Notes |
|---|---|---|
| factory | `http://127.0.0.1:18100` | The control plane ([runbook](../../services/factory/RUNBOOK.md)); database `factory-db`, volumes `kbi-local_factory-db-data` and `-backups`; object storage `factory-store` (SeaweedFS, [DEC-017](../../knowledge/decisions/DEC-017-factory-object-storage-and-retention.md)), volumes `kbi-local_factory-store-data` and `-backups`; the throwaway test stack publishes it on `127.0.0.1:28100` |
| sandbox-runner | `http://127.0.0.1:18110` (health only) | Builds submitted code in sandboxes ([runbook](../../services/sandbox-runner/RUNBOOK.md)); no database; mounts the Docker socket, which no other container does; the throwaway test stack of factory runs it too |
| sandbox-mirror | only the runner and the sandboxes | The [library mirror](../sandbox/mirror/README.md) of the builds, volume `kbi-local_sandbox-mirror-data`, a cache |
| etl | `http://127.0.0.1:18120` | The data platform ([runbook](../../services/etl/RUNBOOK.md)); database `etl-db`, volumes `kbi-local_etl-db-data` and `-backups`; the throwaway test stack publishes it on `127.0.0.1:28120` |
| etl-extractor, etl-lake | none | The container of etl that reads sources, and its object storage; volume `kbi-local_etl-lake-data`, not backed up ([DEC-033](../../knowledge/decisions/DEC-033-etl-implementation-choices.md) 017-2) |
| etl-ingest | `http://127.0.0.1:18121` | The container of etl that takes events (`/v1/events/…`); the throwaway test stack publishes it on `127.0.0.1:28121` |
| etl-stream | `http://127.0.0.1:18122` | The container of etl that cleans events and answers `/v1/dead-letters/…`; volume `kbi-local_etl-stream-data`; the throwaway test stack publishes it on `127.0.0.1:28122` |
| etl-connect | none | Kafka Connect with the reviewed connectors of etl, an image of its own from `services/etl/connect`; its API is open to `etl-ingest` only, on the network `etl-capture` |
| etl-transform | `http://127.0.0.1:18123` | The container of etl that fills the lake and its tables and answers `/v1/tables/…`, `/v1/quality-results`, `/v1/erasures`, `/v1/shares/…`, `/v1/live-boards/…` and the page `/boards/`; volume `kbi-local_etl-transform-data`, empty between runs; the throwaway test stack publishes it on `127.0.0.1:28123` |
| etl-data-api | `http://127.0.0.1:18124` | The container of etl that answers applications (`/v1/datasets/…`, `/v1/graphql`) from the marts; the throwaway test stack publishes it on `127.0.0.1:28124` |
| etl-spark | none | Spark in one process for the datasets that `etl.lakehouse.engines` gives it, an image of its own from `services/etl/spark`; volume `kbi-local_etl-spark-data`, empty between jobs |
| directory | `http://127.0.0.1:18170` | LLDAP with the people of the deployment ([PRD-026](../../docs/prd/PRD-026-etl-dashboards-and-sharing.md)): Keycloak, Metabase and the warehouse ask it who may sign in; volume `kbi-local_directory-data`, not backed up; the throwaway test stack publishes it on `127.0.0.1:28170` |
| metabase, metabase-db | `http://127.0.0.1:18130` | Dashboards on the marts of etl; volumes `kbi-local_metabase-db-data`, not backed up, and `-plugins`; the throwaway test stack publishes it on `127.0.0.1:28130` |
| etl-warehouse | `127.0.0.1:15433` | PostgreSQL with the marts of etl, on the network `etl-marts`; the port is for the notebooks of analysts, and `127.0.0.1:25433` in the throwaway test stack; volume `kbi-local_etl-warehouse-data`, not backed up ([DEC-033](../../knowledge/decisions/DEC-033-etl-implementation-choices.md) 022-11) |
| etl-dbt | none | dbt, which `etl-transform` asks to build the marts, an image of its own from `services/etl/dbt`; no data |
| Schema registry | none | Apicurio Registry 3.4 with the schemas of etl's topics, on the `events` network; it keeps them in Kafka |
| Vault | only etl | HashiCorp Vault with the credentials of etl's sources, image built from `vault/`; volume `kbi-local_vault-data`, which also holds its unseal key; not backed up ([DEC-033](../../knowledge/decisions/DEC-033-etl-implementation-choices.md) 015-3) |
| Keycloak | `http://127.0.0.1:18180` | Single sign-on of factory and etl ([DEC-016](../../knowledge/decisions/DEC-016-factory-identity.md)), image built from `keycloak/`; database `keycloak-db`, volume `kbi-local_keycloak-db-data`, not backed up by delivery; the throwaway test stack publishes it on `127.0.0.1:28180` |
| Mailpit | `http://127.0.0.1:18025` | The SMTP server of the stack (`mailpit:1025`): keeps the newest 500 mails in memory, nothing leaves the machine. The throwaway test stack publishes it on `127.0.0.1:28025` |
| Kafka | `127.0.0.1:19094` | Apache Kafka 4.4, one KRaft node, volume `kbi-local_kafka-data`; services reach it as `kafka:9092` on the `events` network; no authentication until a hosted environment exists ([DEC-010](../../knowledge/decisions/DEC-010-sfpm-done-by-events.md) Q5); the throwaway test stack publishes it on `127.0.0.1:29094` |
| Registry | `http://localhost:5005` | Volume `kbi-local_registry-data`; port 5000 is taken by macOS AirPlay |
| Jaeger | `http://127.0.0.1:16686` | Traces of every request, kept in memory until Jaeger restarts |
| Alertmanager | `http://127.0.0.1:19093` | Mails alerts to their owners, through Mailpit; silences are in `kbi-local_alertmanager-data` ([PRD-023](../../docs/prd/PRD-023-etl-data-quality-and-retention.md)) |
| Prometheus | `http://127.0.0.1:19090` | The services' metrics over OTLP, kept 30 days in `kbi-local_prometheus-data`; SLIs, error budgets and SLO alerts ([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K38) |

Every container runs with a read-only root file system, no extra privileges, all capabilities
dropped, memory and CPU limits, a health check and at least 30 seconds to stop, and publishes
ports on `127.0.0.1` only ([compose.rego](../../config/conftest/policy/compose.rego)). Only named
volumes are used: on Docker Desktop for macOS, host directory mounts slow the Docker backend down
until it restarts.

Environment variables are named after their Compose service, `<SERVICE>_<NAME>` in upper snake
case (`ORDERS_TOKEN_ISSUER` for `orders`), unless a framework or image defines them: `SPRING_`,
`MANAGEMENT_`, `OTEL_`, `POSTGRES_` and `JAVA_TOOL_OPTIONS`
([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K28 Q4).

## Data

- **Roles** ([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K26 Q1): Flyway
  migrates as the owner `<name>`; the service connects as `<name>_app`, which cannot create, alter,
  drop or truncate anything. The script creates the role; migrations grant it data access.
- **Backups** (Q2): before each deployment, `pg_dump` writes a custom-format dump to the volume
  `kbi-local_<name>-db-backups`; the last 5 are kept. The recovery point is the last backup: the
  last delivery, or at most 24 hours ago with scheduled backups
  (`python3 scripts/backup.py <name> --schedule`,
  [PRD-002](../../docs/prd/PRD-002-versioned-specs-and-storage.md) NFR-002).
  Then a restore drill (`python3 scripts/restore-drill.py <name> [--backup <file>]`) restores
  that backup into the scratch database `<name>_restore_drill`, checks its Flyway history and the
  runtime role's grants and reads, dumps and restores the live database into
  `<name>_restore_check` and compares both (Flyway history, constraints, indexes, grants, row
  counts and content digests), measures the recovery point and time, and drops both scratch
  databases. A backup that fails its drill stops the delivery before the deployment; the report
  is in `build/reports/restore-drill/<name>.json`. A
  rollback keeps the data (DEC-013 K32 Q3); restoring is a manual step for real corruption, by hand
  with `pg_restore --clean --if-exists --single-transaction` from a container on the database's
  network (`kbi-local_<name>-data`) that mounts that volume.
- **Objects** ([DEC-017](../../knowledge/decisions/DEC-017-factory-object-storage-and-retention.md)):
  an object is written once and only ever deleted. After the dump, each object the database names is
  copied once, as a file named by its SHA-256 digest, into `kbi-local_<name>-store-backups`, with a
  manifest of the dump's name; 5 manifests are kept and unnamed files removed. The restore drill
  restores the manifest into an empty store inside a container without a network and checks every
  object the restored database names. `python3 scripts/backup.py <name> --restore-objects <file>`
  restores them into the running store. The store is on an internal network that only its service
  joins (`<name>-objects`).
- **Ownership** ([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K9): each
  database is on an internal network that only its own service joins (`<name>-data`); services
  and Jaeger talk on `services`. `compose.rego` refuses another service on a database's
  network or naming its database, and the deployed-service tests show, for every pair of services
  in a stack, that one service's network cannot reach the other's database and that its roles are
  refused there.
- **Events** ([DEC-010](../../knowledge/decisions/DEC-010-sfpm-done-by-events.md)): the broker keeps
  its log in `kbi-local_kafka-data` and its generated configuration in `kbi-local_kafka-config`.
  Topics are created by the service that consumes them, never automatically. Backups do not cover
  the broker: an event not yet consumed when its volume is lost is lost too.

## Testing a deployed service

```sh
python3 scripts/test-deployed.py <service>          # end-to-end tests, as delivery runs them
python3 scripts/test-deployed.py <service> --all    # plus contract fuzzing and the ZAP API scan
```

The script starts a throwaway stack, `kbi-test-<service>`, on its own ports (the service's `test`
settings in `SERVICES`) with secrets generated in memory, runs the suites and removes the stack with
its volumes ([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K25).
Your local deployment and its data are never touched. Any end-to-end failure, any 5xx or contract
violation, and any High ZAP alert fails; ZAP exceptions go in `config/zap/exceptions.json` with a
decided record. CI runs all three suites on `main` for every service with a `Dockerfile`. A service without an API
of its own, like sandbox-runner, is tested in the stack of the service that uses it (`testedBy`),
which also checks that the two work together.

The end-to-end tests read the mails the services sent from the stack's Mailpit
(`<NAME>_E2E_MAILPIT_URL`). For a service that authenticates callers, the script creates test
callers in the throwaway Keycloak with secrets generated in memory (the `identity` test setting);
the suites get tokens with the client credentials grant, and fuzzing and the ZAP scan sign in as
the first caller.

## Metrics and SLOs

The services push their metrics over OTLP to Prometheus, which keeps them 30 days and evaluates the
rules that Sloth generates from each service's `slo.yaml`
([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K38). The metrics endpoint of
the services stays closed. Delivery copies `deploy/local/prometheus.yml` and every
`services/<name>/slo-rules.yaml` and `alert-rules.yaml` into the volume `kbi-local_prometheus-config` on stdin, with no host
mount, and restarts Prometheus. Alertmanager gets `alertmanager.yml` and `alertmanager.tmpl` the same way. It mails each
alert to the owner in its label `owner`, and again when it is over; Mailpit holds these mails, so nothing leaves this
machine. For Slack, add a receiver as `alertmanager.yml` describes. Availability is measured only while the stack runs.

## Operating

- Status: `docker compose -f deploy/local/compose.yaml ps` (the variables must be set; use the
  script to change anything).
- Logs: `docker logs kbi-local-<service>-1`.
- Stop everything: `docker compose -f deploy/local/compose.yaml stop`.
- Verify a deployed image: `cosign verify --key <public key> --insecure-ignore-tlog=true
  --allow-http-registry <digest>`; the public key is the Keychain item `kbi-local/COSIGN_PUBLIC_KEY`,
  Base64-encoded.

## Limits

- Provenance reaches SLSA Build Level 1: this machine builds and signs.
- The image scan covers the operating-system packages; the Java libraries are scanned by the
  dependency check from the Maven build.
- Kubernetes manifests, GitOps and progressive delivery wait for a cluster.
