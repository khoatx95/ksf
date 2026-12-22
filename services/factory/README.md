# factory

The control plane of the AI Software Factory: who may use it, which projects they belong to and who
changed what ([PRD-001](../../docs/prd/PRD-001-access-and-projects.md)). Later milestones add to
this service ([roadmap](../../docs/prd/ROADMAP.md)).

People sign in at a single sign-on provider over OpenID Connect; factory validates the access token
and stores no password. The local deployment runs Keycloak
([DEC-016](../../knowledge/decisions/DEC-016-factory-identity.md)).

## Layout

Base package `com.kbi.factory`, one Maven module,
[Hexagonal Architecture](../../knowledge/architecture/01-code-architecture.md#source-structure):

| Package | Content |
|---|---|
| `domain.model`, `domain.exception` | Projects, members, roles, audit events and their rules |
| `application.port.in`, `application.service` | The use cases; `ProjectAccess` is the one place that decides who may do what |
| `application.port.out`, `application.model` | What the use cases need and exchange |
| `adapter.in.web` | REST controller, request and response types, error answers |
| `adapter.out.persistence` | JPA entities, repositories and the transactional store |
| `adapter.out.logging`, `.metrics`, `.tracing` | Audit log lines, business counters, the trace ID |
| `bootstrap` | Entry point, configuration, security and wiring |

Data: PostgreSQL tables `project`, `project_member` and the append-only `audit_event`, changed only
by the Flyway migrations in `src/main/resources/db/migration`.

## API

Contract: [api/openapi.yaml](api/openapi.yaml).

| Operation | Who |
|---|---|
| `POST /v1/projects` | Any signed-in person; becomes its first administrator |
| `GET /v1/projects`, `GET /v1/projects/{id}` | Members |
| `PATCH /v1/projects/{id}`, `PUT /v1/projects/{id}/members` | Project administrators |

- A project the caller does not belong to answers exactly like a missing one (404).
- A change names the `version` it was based on; a stale one answers 409 and changes nothing.
- A project has 1 to 100 members and at least one administrator.
- A member is identified by the `sub` claim of their token.

Every change to a project writes one audit event (who, what, project, target, trace ID) in the same
transaction, and logs it. The service's database role can add and read events but not change or
delete them; nothing purges them, so they outlive the required 365 days.

## Configuration

| Variable | Meaning | Default |
|---|---|---|
| `SPRING_DATASOURCE_URL`, `_USERNAME`, `_PASSWORD` | The database, as the data-only runtime role `factory_app` | none |
| `SPRING_FLYWAY_USER`, `_PASSWORD` | The schema owner, for migrations only | none |
| `FACTORY_SECURITY_ISSUER` | Issuer every token must name | none |
| `FACTORY_SECURITY_JWK_SET_URI` | Where the issuer's signing keys are fetched | none |
| `FACTORY_SECURITY_AUDIENCE` | Audience every token must name | none |
| `FACTORY_FEATURES_PROJECTS` | Whether the project endpoints exist | `false` (`true` in the local deployment) |

The service does not start without the required settings. It accepts RS256 tokens only.

## Build and test

Java 21 and Docker (the integration tests use a PostgreSQL container).

```sh
cd services/factory
./mvnw clean verify                 # compile with NullAway, unit and integration tests
```

From the repository root:

```sh
python3 scripts/verify-local.py pre-commit   # the checks of the commit hook, for staged files
python3 scripts/test-deployed.py factory     # end-to-end tests against the image, with Keycloak
python3 scripts/deliver-local.py factory     # build, check, sign and deploy (needs a clean tree)
```

[RUNBOOK.md](RUNBOOK.md) describes how to run it, add people and recover.

## Standards

The repository's [knowledge base](../../knowledge/) applies; in particular the
[coding](../../knowledge/standards/01-coding-standards.md),
[architecture](../../knowledge/standards/02-architecture-standards.md) and
[testing](../../knowledge/standards/08-testing-standards.md) standards, the conventions of
[DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md) and the declarations in
[architecture.json](architecture.json) and [integration-tests.json](integration-tests.json).
Objectives: [slo.yaml](slo.yaml).
