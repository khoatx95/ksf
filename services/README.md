# Applications

Each application, with its responsibility:

| Application | Responsibility |
|---|---|
| [factory](factory/README.md) | The control plane of the AI Software Factory: projects, runs, agent access, approvals and publishing |
| [sandbox-runner](sandbox-runner/README.md) | Builds, tests and scans the code that agents submit, in sandboxes; the only service that reaches the Docker socket |
| [etl](etl/README.md) | The data platform: collects data from registered sources, cleans it and serves it |

To take a first product from an input to a merged pull request, follow
[First real run](factory/FIRST-RUN.md).

Place each application in `services/<application-name>/`. An application may
contain multiple modules. Java production code belongs in `src/main/java/`
within the application or module; tests belong in `src/test/java/`.

Follow the repository's [Hexagonal Architecture](../knowledge/architecture/01-code-architecture.md):
domain and application code form the core, with ports and adapters for external
capabilities. Choose an application's build configuration when adding it.

The canonical [source structure and dependency rules](../knowledge/architecture/01-code-architecture.md#source-structure)
describe the package tree, permitted dependencies, a use-case example, and
verification requirements. Production packages have these roles:

| Package | Responsibility |
|---|---|
| `domain` | Business models, rules, and invariants |
| `application.port.in` | Operations exposed to inbound adapters |
| `application.port.out` | External capabilities required by use cases |
| `application.service` and `application.model` | Use-case orchestration and technology-neutral inputs/results |
| `adapter.in` | HTTP, messaging, and scheduling entry points |
| `adapter.out` | Persistence, message publication, and external clients |
| `bootstrap` | Entry point, configuration, and implementation wiring |

Create only packages needed by the application. Tests mirror these responsibilities
under `src/test/java`, including architecture tests for dependency boundaries.
Each application's README must document its base package, modules, applicable
standards, and build/test commands.

Agents must follow the [root workflow](../AGENTS.md) and
[application instructions](AGENTS.md) before writing code and during verification.

Register each Java application with `architecture.json` as described in the
[ArchUnit setup guide](../config/archunit/README.md). Run structural and
architectural responsibility checks from the repository root:

```sh
./scripts/check-structure.sh
./scripts/check-architecture.sh
```

See the [PMD configuration and verification guide](../config/pmd/README.md)
for rules, prerequisites, reports, and limitations.

For centralized quality verification, add `sonar.json` alongside `architecture.json`
and make dependency JARs available through the build as described in the
[SonarQube guide](../config/sonarqube/README.md). Run
`python3 scripts/check-quality.py` with a configured server and token to combine
the local responsibility checks with the SonarQube Quality Gate.
