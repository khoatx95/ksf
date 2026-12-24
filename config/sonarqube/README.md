# Centralized responsibility verification

SonarQube collects production Java quality signals, PMD findings, and ArchUnit
boundary violations in one repository project. The local verifiers remain blocking
checks. None of these tools proves that a class has one business reason to change;
review the requirements, cohesion, and dependency responsibilities as well.

## Responsibilities and scope

| Check | Responsibility | Configuration owner |
|---|---|---|
| PMD | God classes, excessive methods/fields/parameters and code size | [PMD rules and exceptions](../pmd/README.md) |
| ArchUnit | Hexagonal dependencies, ports, core isolation and service boundaries | [ArchUnit rules](../archunit/README.md) |
| Sonar Java | Cognitive complexity and visibility of suppression markers | [Java SRP profile](java-srp-profile.xml) |
| SonarQube | Central issue history, measures and server Quality Gate | Project administrator, using the setup below |

This is repository tooling, not an application. Production sources are discovered
under `services/*/**/src/main/java/`. Tests, build output, knowledge documents, and
the verifier's deliberately invalid regression fixtures are not production inputs.
Existing independent PMD and ArchUnit workflows still run on pushes and PRs.

The selected checks apply the [SOLID/cohesion principles](../../knowledge/principles/01-fundamental-engineering-principles.md),
[hexagonal boundaries](../../knowledge/architecture/01-code-architecture.md),
[coding standards](../../knowledge/standards/01-coding-standards.md),
[testing standards](../../knowledge/standards/08-testing-standards.md), and
[delivery gates](../../knowledge/standards/11-build-and-deployment-standards.md).
The tools have distinct roles; adding centralized reporting does not change PMD
thresholds or permit dependency exceptions. Overlapping findings retain their
engine identity. Apply the existing decision workflow before suppressing a finding,
weakening a gate, or adopting a conflicting threshold.

## Initialize a server and project

This repository uses SonarQube Cloud (`https://sonarcloud.io`,
[DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K18). The self-hosted steps below
remain valid for a Community Build server.

### SonarQube Cloud

1. Sign in at `https://sonarcloud.io` with GitHub, and import the GitHub organization or
   account as a SonarQube Cloud organization. Note its key: it becomes `SONAR_ORGANIZATION`.
2. Create the project for this repository. SonarQube Cloud project keys are global, usually
   `<organization>_kbi-software-factory`. Use that key as `SONAR_PROJECT_KEY`.
3. Turn off **Automatic Analysis** for the project: the workflow and the hook submit the analysis
   with the PMD and ArchUnit reports, and both cannot run at once.
4. Set the project's main branch to `main`.
5. Restore [java-srp-profile.xml](java-srp-profile.xml) as a quality profile, and create the
   **KBI SRP** gate as in step 3 below, if your plan allows custom quality gates. Otherwise the
   default gate applies, and `scripts/check-quality.py --verify` still fails on PMD and ArchUnit
   findings. Record the gate in use.
6. Create a token under **My Account → Security** and store it as described in
   [Connect GitHub Actions](#connect-github-actions) and [Run locally](#run-locally).

SonarQube Cloud receives the analyzed source code. The repository owner accepted this in
DEC-013 K18.

### Self-hosted Community Build

No server or token is included or provisioned by this repository. As requested,
these files prepare the connection and initialization process.

For a local evaluation, install Docker and start the pinned Community Build image:

```sh
docker run -d --name kbi-sonarqube \
  -p 127.0.0.1:9000:9000 \
  -v kbi-sonarqube-data:/opt/sonarqube/data \
  -v kbi-sonarqube-extensions:/opt/sonarqube/extensions \
  -v kbi-sonarqube-logs:/opt/sonarqube/logs \
  sonarqube:26.11.0.134175-community@sha256:f5be5543cbce13bce24f394c7c2b226bc400d99d834d10cd9a714a32721318e2
```

Open `http://localhost:9000`, sign in with the initial `admin` / `admin` credentials,
and change the password. This local evaluation uses the embedded database; for a
shared installation follow the official [Docker installation instructions](https://docs.sonarsource.com/sonarqube-community-build/server-installation/from-docker-image/installation-overview),
including a supported external database, host prerequisites, persistence, backups,
and HTTPS. Do not disable the server's bootstrap checks to work around host setup.
The image is pinned to the [November 2026 release](https://community.sonarsource.com/t/sonarqube-community-build-26-11-0-134175-released/190946);
review support and security updates when maintaining the server.

1. Create a project with key `kbi-software-factory` (or use `SONAR_PROJECT_KEY`).
   Set its main branch to `main`. CI publishes every pushed branch under its own name
   ([DEC-009](../../knowledge/decisions/DEC-009-local-verification-hooks.md)). A Community Build has no
   branch analysis: set the GitHub variable `SONAR_BRANCH` to `main`.
2. In **Quality Profiles**, restore [java-srp-profile.xml](java-srp-profile.xml)
   and assign **KBI Java SRP** to this new project's Java analysis. It enables
   `java:S3776` with `Threshold=15`, `java:S1309` to expose warning suppression,
   and `java:NoSonar` to expose `NOSONAR` markers. This profile focuses on SRP
   signals; it is not a complete security or correctness profile. When integrating
   an existing project, add these rules to a copy/child of its current profile
   instead of replacing its other checks.
3. Create a project-specific **KBI SRP** Quality Gate. Require **Maintainability
   issues on overall code > 0** to fail in MQR mode
   (`software_quality_maintainability_issues`); in Standard Experience use
   **Code smells on overall code > 0** (`code_smells`). Assign this gate to the
   project. An issue-count gate is intentional: a maintainability rating can be A
   while responsibility findings remain. Preserve any existing project's stricter
   gate conditions. The scanner waits up to 300 seconds for the assigned gate.
4. Create a project analysis token with the minimum necessary Execute Analysis
   permission. Store it in your local secret environment or GitHub secret
   `SONAR_TOKEN`; never commit it or pass it as a command-line argument.
5. Verify the assigned profile and gate in the project UI before considering the
   integration active. Profile import and gate assignment are server-side steps;
   committing the XML alone does not activate them. Record the server/analyzer
   versions and export the actual profile/gate when upgrading.

The configuration targets the modern generic issue format (SonarQube 10.8+ /
current Community Build). See the official [external issue format](https://docs.sonarsource.com/sonarqube-server/analyzing-source-code/importing-external-issues/generic-issue-import-format),
[metrics](https://docs.sonarsource.com/sonarqube-community-build/user-guide/code-metrics/metrics-definition),
and [Quality Gate guide](https://docs.sonarsource.com/sonarqube-community-build/quality-standards-administration/managing-quality-gates/introduction-to-quality-gates).
External rules are managed in this repository, not in Sonar quality profiles.

## Register an application

Keep the existing `architecture.json`. Its build command must clean and compile
all production modules and make the dependency JARs available for analysis. Add
`services/<application-name>/sonar.json`:

```json
{
  "javaSource": "21",
  "libraries": ["target/dependency/*.jar"],
  "coverage": {
    "buildCommand": ["./mvnw", "--batch-mode", "verify"],
    "jacocoReports": ["target/site/jacoco/jacoco.xml"]
  }
}
```

Library patterns are relative to that service and must match existing JAR/ZIP
files after the build. For Maven, configure a pinned dependency plugin to copy
compile/runtime dependencies to `target/dependency`; for Gradle, add an equivalent
task and list its output. Include dependencies from every production module.
Use `"libraries": []` only for an application with no external dependencies.
The scanner reuses all production class directories from `architecture.json`;
missing bytecode, missing configuration, and unmatched dependency patterns fail.
The `coverage` build must write JaCoCo XML reports for the unit and integration tests.
See Sonar's [Java bytecode and dependency requirements](https://docs.sonarsource.com/sonarqube-server/analyzing-source-code/languages/java).

This initial repository project requires a common Java source level across its
applications, using the JDK 21 verification toolchain. Services with a different
JDK API/runtime requirement need a matching scanner JDK configuration or separate
project setup before onboarding. Source coverage and dependency completeness still
need review; declaring an empty library list does not prove dependency independence.

## Run locally

Prerequisites: the existing PMD/ArchUnit prerequisites (JDK 21, Maven 3.9+, Python
3.9+, Bash) and application build tools. The runner downloads the pinned
**SonarScanner CLI 8.0.1.6346** jar through `scripts/tools.py` and checks its SHA-256
([config/tools](../tools/README.md)). The GitHub workflow pins the same CLI and scan action
v7.0.0 by commit SHA.

Set `SONAR_HOST_URL` and inject `SONAR_TOKEN` through your secret environment.
`SONAR_PROJECT_KEY` is optional and defaults to `kbi-software-factory`. SonarQube Cloud also
needs `SONAR_ORGANIZATION`. On macOS, keep the token in the Keychain and read it in your shell
profile:

```sh
security add-generic-password -a "$USER" -s kbi-sonar-token -w   # prompts; not echoed
export SONAR_HOST_URL="https://sonarcloud.io"
export SONAR_ORGANIZATION="<organization key>"
export SONAR_PROJECT_KEY="<project key>"
export SONAR_TOKEN="$(security find-generic-password -a "$USER" -s kbi-sonar-token -w 2>/dev/null)"
```

A run by hand through `scripts/verify-local.py` runs the full check when these are set, and only `--prepare` otherwise,
naming what is missing.

A local analysis is published under the checked-out branch (`sonar.branch.name`), so `dev`
appears as `dev` on the server
([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K18 Q2). Analyzing a branch other
than the main branch of a private project needs a SonarQube plan or edition that allows branch
analysis; a Community Build does not. On a detached HEAD, the runner only prepares the analysis,
and the full command fails. In CI, the scanner detects the branch itself.

```sh
python3 scripts/check-quality.py
```

The runner builds/checks applications, generates fresh reports and exact source /
bytecode / library inputs, runs the scanner, and waits for the Quality Gate. Any
failed local check, scanner failure, missing credentials, or failed/timed-out gate
fails the command. Tokens are read from the environment, not written to reports.

The same production source list is written as `sonar.sources` and `sonar.inclusions`.
SonarQube Cloud's analysis scope ignores both and would otherwise analyze the whole repository,
including tests, tooling, and the deliberately insecure rule fixtures under
`config/semgrep/tests`. The runner therefore also writes `sonar.exclusions`, generated to cover
every other file: directories without production sources as `<directory>/**`, and other files
beside production sources by name.

For offline report preparation, use `python3 scripts/check-quality.py --prepare`.
This mode deliberately allows *completed* checks with findings so CI can publish
them. It is **not a pass result**. CI then runs the scanner and
`python3 scripts/check-quality.py --verify` to enforce the saved local statuses.
`--verify` alone does not check the SonarQube gate; prefer the combined command
locally. Never reuse generated reports between revisions.

With no production Java, the runner clears publishable properties and explicitly
reports `SKIP`; it neither submits an empty analysis nor claims application
compliance. Build/configuration/parse failures block publication, preventing a
partial report from replacing a complete analysis on the server.

## Connect GitHub Actions

Configure these repository Actions settings:

| Setting | Type | Value |
|---|---|---|
| `SONAR_HOST_URL` | Variable | HTTPS server URL reachable by the runner |
| `SONAR_PROJECT_KEY` | Variable | Project key; default `kbi-software-factory` |
| `SONAR_ORGANIZATION` | Variable | Organization key; required for SonarQube Cloud |
| `SONAR_BRANCH` | Variable | Designated publishing branch; default `main`. It must be a branch CI runs on, or the job is skipped |
| `SONAR_TOKEN` | Secret | Project analysis token |

The [centralized quality workflow](../../.github/workflows/centralized-quality.yml)
runs converter/runner regression tests on pushes and PRs. It publishes only pushes
or manual runs on the designated branch, compatible with a Community Build main
branch project. No token is used on PR events. Other branches retain the existing
PMD/ArchUnit checks; native Sonar analysis of PRs is not configured here. Require
the PMD and ArchUnit checks before merge and the publishing job before release.

GitHub-hosted runners cannot reach a SonarQube instance bound to your laptop's
localhost. Use a reachable shared server, or a controlled runner on the server's
network. Missing connection settings fail the publishing job once applications
exist. The job does not silently disable itself when secrets are absent.

## Reports, exceptions, and limitations

Reports are under `build/reports/sonarqube/`: PMD text/XML, structured ArchUnit XML,
`external-issues.json`, generated scanner properties, and `status.json`. CI uploads
these together with Surefire reports even on failure.

ArchUnit exports actual violation events and maps their originating classes to
source declarations using the JDK parser. Nested classes and multiple top-level
types map to their real compilation unit. These are file-level issues; the exporter
does not guess source lines from stack traces. Generated-class violations without
a source in the scanned tree block publication and remain in local/Surefire
reports; extend source registration before onboarding such generated sources.

PMD findings retain their configured rule names and line ranges. Rejected inline
suppressions remain visible as file-level issues because PMD's XML does not provide
their rule/line scope. Approved PMD exceptions also remain visible with their
decision reference; no finding is silently removed or given a lower severity.
An approval for PMD does not automatically change the server gate: any corresponding
Sonar issue disposition must reference the same applicable decision and conditions.
Sonar triage never overrides the independent local checks.

Native Sonar findings and local findings can overlap. Keep their engine identities
and review the underlying responsibility once. Do not disable PMD or ArchUnit,
exclude application code, or use Sonar issue acceptance to bypass a required check.
Coverage is imported from JaCoCo ([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K18
Q4). Each service's `sonar.json` declares a `coverage` object with a `buildCommand`, run in the
service directory, and the `jacocoReports` it writes, relative to the service. The runner builds
coverage after ArchUnit and PMD, because the architecture build cleans the service. It passes the
reports as `sonar.coverage.jacoco.xmlReportPaths`. A failed coverage build or a missing or stale
report blocks publication. The server gate sets the coverage threshold (80% on new code for
**Sonar way**). Test execution results are not imported. Code-size/complexity thresholds are review
signals, not a definition of business responsibility.

## Verify changes and first connection

```sh
python3 scripts/test-sonarqube.py
python3 scripts/test-architecture.py
./scripts/check-architecture.sh
```

These regression tests cover source scope, missing configuration/dependencies,
fresh reports, suppression visibility, source mapping, and failing local/server
statuses. Scanner exit behavior is simulated in offline tests; those tests do not
prove live server compatibility. Run PMD's regression suite if changing its rules
or runner, following [AGENTS.md](../../AGENTS.md).

When a server and application exist, perform a first-connection smoke test in a
disposable Sonar project: scan valid code; introduce a PMD size violation, a core
dependency violation, and a method above cognitive complexity 15; confirm the
three engine findings and a failed gate; fix them and confirm all checks pass.
Also confirm an unreachable server or invalid token fails, and inspect the scanner
log for missing-class warnings. Record the analysis URL and commit. No live scan
has been performed merely by installing these repository files.
