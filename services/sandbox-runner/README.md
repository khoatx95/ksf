# sandbox-runner

Builds and tests the code that agents submit, in sandboxes (PRD-009). It is the only service that
reaches the Docker socket. It has no API: it asks [factory](../factory/README.md) for builds, runs
them and reports each verdict (DEC-025).

## A build

For each build the runner makes a Docker network with no route out, and on it:

1. the library mirror ([deploy/sandbox/mirror](../../deploy/sandbox/mirror/README.md)), under the
   name `mirror`;
2. a PostgreSQL database that lives as long as the build, under the name `db`;
3. a container that runs `mvn verify` on the project;
4. if that passed, a second container with the project's files again and the built `target/app.jar`,
   which runs `mvn -f api-tests/pom.xml verify`: nothing the first build left in its container can
   influence the API tests.

## The review of a build that passed

When the factory asks for it (PRD-010), three more containers follow, each with the project's files:

1. gitleaks, over everything, with the starter's `quality/gitleaks.toml`;
2. Semgrep, over `src/main`, with the starter's `quality/semgrep` rules;
3. the build image running PIT once for each rule named, with only the tests tagged with that rule.

The scanners have no network at all, and inline suppressions and `.semgrepignore` files do not count.
The review is stopped after `sandbox.runner.limits.review-time`, at most 10 minutes. A scan that
cannot run is an `OUTAGE`; mutation testing that fails or runs out of time is the code's `FAILED`.
The mutation reports come from a container that runs the project's tests, so code that means to cheat
could forge its scores (DEC-025).

## Every container

Every container runs without capabilities and with `no-new-privileges`, under memory, CPU and process
limits; the build containers run as a user that is not root. None has a secret or the Docker socket.
The build is stopped after `sandbox.runner.limits.time`, at most 15 minutes, and the network and
containers are removed however it ends. At its start the runner removes what an earlier run left.

| Outcome | When |
|---|---|
| `PASSED` | both Maven runs succeeded |
| `FAILED` | the code is at fault; the errors start with the failed tests |
| `LIBRARY_MISSING` | the mirror does not have a library that the project or the run asked for |
| `OUTAGE` | Docker or the mirror could not do their part; the code was not judged |

The limit of this isolation: the built application runs in the same container as the API tests that
call it, so code that means to cheat could interfere with its own tests (DEC-025).

## Layout

| Package (`com.kbi.sandbox`) | Holds |
|---|---|
| `domain/model` | a build, its verdict, a library, how a Maven log is read |
| `application` | judging one build; taking work and reporting it |
| `adapter/in/scheduling` | the poll for work and the cleanup at the start |
| `adapter/out/client` | the factory, the identity provider and the mirror, over HTTP |
| `adapter/out/docker` | the sandbox, over the Docker Engine API |
| `adapter/out/metrics` | the build timer |
| `bootstrap` | configuration and wiring |

## Configuration

Each setting is an environment variable too: `sandbox.runner.factory-url` is
`SANDBOX_RUNNER_FACTORY_URL`.

| Property (`sandbox.runner.`) | Default | Meaning |
|---|---|---|
| `factory-url` | required | where the factory answers |
| `identity.token-uri`, `identity.client-id`, `identity.client-secret` | required | the runner's confidential client; its tokens carry the factory's sandbox audience |
| `mirror.url` | required | the mirror, as the runner asks it |
| `mirror.container` | required | the mirror's container, which joins each sandbox |
| `mirror.sandbox-url` | `http://mirror:8080` | the mirror, as a build sees it |
| `poll-interval` | `2s` | how often the runner asks for work and shows it is alive |
| `http.connect-timeout`, `http.read-timeout` | `2s`, `30s` | the bounds of its HTTP calls |
| `concurrency` | `1` | builds at once (1 to 8) |
| `scope` | `default` | marks this runner's containers, so two runners on one engine leave each other's alone |
| `docker.host` | `unix:///var/run/docker.sock` | the engine |
| `docker.runtime` | engine's default | for example `runsc` (gVisor) on a Linux host |
| `docker.build-image`, `docker.database-image` | pinned by digest | what builds and what stores |
| `docker.build-command`, `docker.test-command`, `docker.artifact` | Maven | what runs, and what the first run hands to the second |
| `docker.gitleaks-image`, `docker.semgrep-image` | pinned by digest | the scanners of the review |
| `docker.gitleaks-command`, `docker.semgrep-command`, `docker.mutation-command` | | what the review runs |
| `limits.time` | `15m` | the longest build, at most 15 minutes |
| `limits.review-time` | `10m` | the longest review, at most 10 minutes |
| `limits.memory`, `limits.cpus`, `limits.processes` | `2GB`, `2`, `2048` | of each container |
| `limits.database-start` | `60s` | how long the database may take to start |

## Build and test

Java 21 and Docker. The integration tests make real sandboxes, and `MavenBuildIT` builds real
projects through a mirror that reads Maven Central, so it needs the internet and takes a few minutes.

```sh
cd services/sandbox-runner
./mvnw clean verify                 # compile with NullAway, unit and integration tests
```

From the repository root:

```sh
python3 scripts/test-deployed.py sandbox-runner   # the image, in the stack of factory
python3 scripts/deliver-local.py sandbox-runner   # build, check, sign and deploy (needs a clean tree)
```

[RUNBOOK.md](RUNBOOK.md) describes how to run it and recover.

## Standards

The repository's [knowledge base](../../knowledge/) applies; in particular the
[coding](../../knowledge/standards/01-coding-standards.md),
[architecture](../../knowledge/standards/02-architecture-standards.md) and
[testing](../../knowledge/standards/08-testing-standards.md) standards and the declarations in
[architecture.json](architecture.json) and [integration-tests.json](integration-tests.json).
Objectives: [slo.yaml](slo.yaml).
