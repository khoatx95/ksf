# etl

The data platform: it collects data from registered sources, cleans it and serves it
([roadmap](../../docs/prd/ROADMAP-ETL.md)). It keeps the registry of sources, their credentials'
places in Vault and the audit trail
([PRD-015](../../docs/prd/PRD-015-etl-foundation-and-source-registry.md)). Later milestones add
modules.

The service is one build and one image; each container turns its own modules on with feature flags
([DEC-032](../../knowledge/decisions/DEC-032-etl-platform.md) Q1). The choices that the PRDs leave
open are in [DEC-033](../../knowledge/decisions/DEC-033-etl-implementation-choices.md).

## Modules

| Flag (`etl.features.`) | Module | PRD |
|---|---|---|
| `source-registry` | The sources, their versions, and the audit trail | [015](../../docs/prd/PRD-015-etl-foundation-and-source-registry.md) |

## Layout

Base package `com.kbi.etl`, one Maven module,
[Hexagonal Architecture](../../knowledge/architecture/01-code-architecture.md#source-structure):

| Package | Content |
|---|---|
| `domain.model`, `domain.exception` | Sources and their definitions, allowed hosts, roles, audit events |
| `application.port.in`, `application.service` | The use cases; each names the role it needs |
| `application.port.out`, `application.model` | What the use cases need and exchange |
| `adapter.in.web` | REST controllers, request and response types, error answers, the request limit |
| `adapter.out.persistence` | The PostgreSQL stores, in plain SQL |
| `adapter.out.client` | Vault and name lookups |
| `adapter.out.calendar`, `.logging`, `.metrics`, `.tracing` | Cron expressions, audit log lines, business counters, the trace ID |
| `bootstrap` | Entry point, configuration, security and wiring |

Data: PostgreSQL tables `source`, `source_version` and the append-only `audit_event`, changed only by
the Flyway migrations in `src/main/resources/db/migration`.

## API

Contract: [api/openapi.yaml](api/openapi.yaml).

| Operation | Role |
|---|---|
| `GET /v1/sources`, `GET /v1/sources/{name}`, `GET /v1/sources/{name}/versions/{version}` | reader |
| `GET /v1/sources/{name}/credential` | operator |
| `POST /v1/sources`, `PUT /v1/sources/{name}` | administrator |
| `GET /v1/audit-events` | administrator |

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
