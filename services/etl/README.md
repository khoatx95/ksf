# etl

The data platform: it collects data from registered sources, cleans it and serves it
([roadmap](../../docs/prd/ROADMAP-ETL.md)). It keeps the registry of sources, their credentials'
places in Vault and the audit trail
([PRD-015](../../docs/prd/PRD-015-etl-foundation-and-source-registry.md)), and runs jobs on schedules,
after other jobs and on request ([PRD-016](../../docs/prd/PRD-016-etl-orchestrator.md)). The
extractor reads REST and GraphQL sources into the lake
([PRD-017](../../docs/prd/PRD-017-etl-batch-extraction.md)). Later milestones add modules.

The service is one build and one image; each container turns its own modules on with feature flags
([DEC-032](../../knowledge/decisions/DEC-032-etl-platform.md) Q1). The choices that the PRDs leave
open are in [DEC-033](../../knowledge/decisions/DEC-033-etl-implementation-choices.md).

## Modules

| Flag (`etl.features.`) | Module | PRD |
|---|---|---|
| `source-registry` | The sources, their versions, and the audit trail | [015](../../docs/prd/PRD-015-etl-foundation-and-source-registry.md) |
| `orchestrator` | Jobs, schedules, runs and cursors, and the workers that run them | [016](../../docs/prd/PRD-016-etl-orchestrator.md) |
| `batch-extraction` | Reads REST and GraphQL sources into the lake; needs `orchestrator`. On in the container `etl-extractor` | [017](../../docs/prd/PRD-017-etl-batch-extraction.md) |

## Layout

Base package `com.kbi.etl`, one Maven module,
[Hexagonal Architecture](../../knowledge/architecture/01-code-architecture.md#source-structure):

| Package | Content |
|---|---|
| `domain.model`, `domain.exception` | Sources, jobs, runs and their state machine, cursors, allowed hosts, roles, audit events |
| `application.port.in`, `application.service` | The use cases, each naming the role it needs; the workers and the runners, one per kind of job |
| `application.service.extraction` | How a source is read, chunk by chunk |
| `application.port.out`, `application.model` | What the use cases need and exchange |
| `adapter.in.scheduling` | The planner's timer, the lease heartbeat and the worker threads |
| `adapter.in.web` | REST controllers, request and response types, error answers, the request limit |
| `adapter.out.persistence` | The PostgreSQL stores, in plain SQL, and the lake over the S3 API |
| `adapter.out.client` | Vault, name lookups and the sources that are pulled |
| `adapter.out.json`, `.validation` | The documents of an extraction, and the check of records against JSON Schemas |
| `adapter.out.calendar`, `.logging`, `.metrics`, `.tracing` | Cron expressions, audit log lines, business counters, the trace ID |
| `bootstrap` | Entry point, configuration, security and wiring |

Data: PostgreSQL tables `source`, `source_version` and `source_schema`; `job`, `job_version`, `job_schedule`,
`job_cursor`, `job_run`, `job_run_input` and `job_run_transition`; and the append-only `audit_event`.
Only the Flyway migrations in `src/main/resources/db/migration` change them.

## How runs work

- A **job** has a schedule, or starts after other jobs, or only on request. Each REST or GraphQL
  source has the job `extract-<source>`; administrators define the others.
- The planner of every container looks for due runs; a unique index allows one live run per job. Times
  missed during an outage or a long run give one run together.
- A worker takes a queued run under a lease that it renews. It runs one **step** after another and stores
  each result with the lease, so a step whose worker was replaced is not stored twice. After 3 failed
  attempts of a step the run fails.
- A step's output must be durable, and the same when the step is repeated, before its runner returns.
  The cursor moves only with the last step, and never for a backfill.
- A run whose worker went silent is queued again within about 65 seconds. A container that stops hands
  its runs back at once.

## How a source is read

The job of a source reads it in **chunks**: each step reads one of every partition, in parallel, until
none has more. A chunk ends at 32 MB of text or 5 minutes, so that is the most a crash repeats.

| Object in the bucket `etl-lake` | Content |
|---|---|
| `raw/source=<name>/dt=<day of the run>/run_id=<id>/part-NNNN.jsonl.gz` | one record per line |
| `…/rejected-NNNN.jsonl.gz` | `{"violations":[…],"record":{…}}` for each record that breaks the schema |
| `…/_manifest.json` | written last: the parts with counts and checksums, the versions of source and schema, the range of changes. **A run without one is not complete: ignore it** |
| `work/run_id=<id>/…` | what each partition did, while the run is not finished |

The cursor holds the latest change that was read and the fingerprints of the records of that moment, so
a source that answers "since" inclusively gives no record twice.

A source needs a **schema** (`PUT /v1/sources/{name}/schema`) before its first run, and these options:

| Option | Default | Meaning |
|---|---|---|
| `pagination` | `none` | `none`, `link` (the `Link` header), `offset` or `cursor` |
| `records.field` | the whole answer | where the list of records is, as a JSON pointer |
| `next.field`, `next.param` | none; `cursor` or `offset` | where the answer has the next cursor, and the parameter that sends it |
| `page.size`, `page.size-param` | `100`; not sent | records per page |
| `changes.field`, `changes.param` | none: read in full each time | where a record says when it changed, and the parameter that asks for changes since then |
| `partitions.values`, `partitions.param` | none; `partition` | parts of the source that are read in parallel and restart alone |
| `rate.per-minute` | `60` | the most requests in a minute |
| `personal.fields` | none | fields that are never stored, as JSON pointers; `*` is every element |
| `masked.fields` | none | text in which `@names` and email addresses are masked |
| `auth` | `none` | `bearer` (credential field `token`), `header` (`key`, sent as `auth.header`) or `oauth2` (`client_id`, `client_secret`, with `oauth.endpoint` and `oauth.scope`) |
| `graphql.query` | required for GraphQL | the query; parameters become its variables |

## API

Contract: [api/openapi.yaml](api/openapi.yaml).

| Operation | Role |
|---|---|
| `GET /v1/sources`, `GET /v1/sources/{name}`, `…/versions/{version}`, `…/schema` | reader |
| `GET /v1/sources/{name}/credential` | operator |
| `POST /v1/sources`, `PUT /v1/sources/{name}`, `PUT /v1/sources/{name}/schema` | administrator |
| `GET /v1/audit-events` | administrator |
| `GET /v1/jobs`, `GET /v1/jobs/{name}`, `…/cursor`, `…/runs`, `GET /v1/runs/{id}` | reader |
| `POST /v1/jobs/{name}/runs`, `PUT /v1/jobs/{name}/cursor`, `POST /v1/runs/{id}/stop`, `/restart`, `/abandon` | operator |
| `PUT /v1/jobs/{name}` | administrator |

- Callers present an access token of Keycloak for the audience `etl-api`. Its roles are those of the
  client `etl-api`; an administrator may do what an operator may, and an operator what a reader may.
- A change names the `version` it was based on; a stale one answers 409. Every change makes a new
  version, and earlier ones stay readable. A source is disabled with `enabled: false`.
- An endpoint uses TLS, and its host is on the operator's list `etl.sources.allowed-hosts`. An exact
  name may lead to a private address; a host that only `*.example.com` covers may not.
- A credential is a path in Vault below `etl/`. No request, answer, log line or table holds its value.

## Configuration

Each setting is an environment variable too: `etl.vault.url` is `ETL_VAULT_URL`.

| Property (`etl.`) | Default | Meaning |
|---|---|---|
| `security.issuer`, `security.jwk-set-uri`, `security.audience` | required | whose tokens are accepted |
| `sources.allowed-hosts` | none | the hosts that sources may use |
| `vault.url`, `vault.role-id`, `vault.secret-id` | required | Vault and the AppRole that reads it |
| `vault.mount` | `secret` | the key-value engine, version 2 |
| `vault.refresh-after` | `60s` | how long a credential that was read is reused, at most 5 minutes |
| `orchestrator.workers` | `4` | how many runs a container works on at the same time |
| `orchestrator.plan-interval`, `.poll-interval` | `5s`, `1s` | how often due and queued runs are looked for |
| `orchestrator.lease`, `.heartbeat-interval` | `60s`, `15s` | when a silent worker loses its runs, and how often leases are renewed |
| `orchestrator.max-step-duration`, `.retry-delay` | `30m`, `5s` | when a step loses its lease, and the pause before its second attempt |
| `extraction.parallel-partitions` | `4` | how many partitions of a source are read at the same time |
| `extraction.chunk-size` | `32MB` | the text of a part before compression |
| `extraction.retry-delay` | `1s` | the pause after the first failed request; it doubles |
| `extraction.ssl-bundle` | none | a Spring SSL bundle with the certificates to trust in place of the public ones |
| `lake.endpoint`, `lake.access-key`, `lake.secret-key` | required with `batch-extraction` | the object storage |
| `lake.region`, `lake.bucket` | `us-east-1`, `etl-lake` | where in it |

## Build and test

Java 21 and Docker, for the containers of the integration tests.

```sh
cd services/etl
./mvnw clean verify                 # compile with NullAway, unit and integration tests
```

From the repository root:

```sh
python3 scripts/test-deployed.py etl    # the image in a throwaway stack
python3 scripts/deliver-local.py etl    # build, check, sign and deploy (needs a clean tree)
```

[RUNBOOK.md](RUNBOOK.md) describes how to run it and recover.

## Standards

The repository's [knowledge base](../../knowledge/) applies; in particular the
[coding](../../knowledge/standards/01-coding-standards.md),
[architecture](../../knowledge/standards/02-architecture-standards.md) and
[testing](../../knowledge/standards/08-testing-standards.md) standards and the declarations in
[architecture.json](architecture.json) and [integration-tests.json](integration-tests.json).
Objectives: [slo.yaml](slo.yaml).
