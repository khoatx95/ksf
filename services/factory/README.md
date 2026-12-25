# factory

The control plane of the AI Software Factory: who may use it, which projects they belong to and who
changed what ([PRD-001](../../docs/prd/PRD-001-access-and-projects.md)). It keeps each version of a
project's input, and the artifacts later milestones produce, with their retention
([PRD-002](../../docs/prd/PRD-002-versioned-specs-and-storage.md)). It runs the pipeline: a run
moves through its states, and factory steps run from a job queue in PostgreSQL
([PRD-003](../../docs/prd/PRD-003-run-orchestrator-and-job-queue.md)); the steps are stubs until the
milestones that define them. An agent of a member does the thinking: it takes a run's task through an
MCP server ([PRD-004](../../docs/prd/PRD-004-mcp-server-and-agent-claims.md)) and submits a
requirements spec and a design, which are checked on arrival
([PRD-005](../../docs/prd/PRD-005-requirements-and-design-stages.md)). A person then reads the design in
the web console and approves or rejects it with a passkey
([PRD-006](../../docs/prd/PRD-006-console-and-design-approval.md)). Later milestones add to this service
([roadmap](../../docs/prd/ROADMAP.md)).

People sign in at a single sign-on provider over OpenID Connect; factory validates the access token
and stores no password. The local deployment runs Keycloak
([DEC-016](../../knowledge/decisions/DEC-016-factory-identity.md)).

## Layout

Base package `com.kbi.factory`, one Maven module,
[Hexagonal Architecture](../../knowledge/architecture/01-code-architecture.md#source-structure):

| Package | Content |
|---|---|
| `domain.model`, `domain.exception` | Projects, members, roles, input versions, artifacts and their retention, runs and their state machine, audit events |
| `application.port.in`, `application.service` | The use cases; `ProjectAccess` is the one place that decides who may do what |
| `application.port.out`, `application.model` | What the use cases need and exchange |
| `adapter.in.web` | REST controllers, request and response types, error answers, the request limit |
| `adapter.in.mcp` | The tools and resources agents use |
| `adapter.in.scheduling` | The hourly purge of expired artifact content, the worker of the job queue, the expiry of claims and the looks at open pull requests |
| `adapter.in.cli` | The command line, a client of the REST API |
| `adapter.out.pipeline` | The work of the factory steps |
| `adapter.out.client` | The client scopes of agent access, through Keycloak's admin API, and publishing through GitHub's REST API |
| `adapter.out.rules` | The coding rules agents read |
| `adapter.out.validation` | The checks of submissions and the comparison of contracts; its `grammar` package is generated from `src/main/antlr4` |
| `adapter.out.webauthn` | The verification of passkeys, with WebAuthn4J |
| `adapter.out.persistence` | JPA entities, repositories, the transactional stores and object storage over the S3 API |
| `adapter.out.crypto`, `.logging`, `.metrics`, `.tracing` | SHA-256 digests and webhook signatures, audit log lines, business counters, the trace ID |
| `bootstrap` | Entry point, configuration, security and wiring |

Data: PostgreSQL tables `project`, `project_member`, `input_sequence`, `input_version`, `artifact`,
`run_sequence`, `pipeline_run`, `run_transition`, `run_job`, `run_step`, `run_claim`,
`submission_sequence`, `submission_request`, `spec_version`, `design_version`, `design_file`,
`passkey`, `passkey_challenge`, `run_decision`, `run_publication`, `run_check_failure`, `run_main`, `run_main_file` and the append-only `audit_event`, changed only by the Flyway migrations in
`src/main/resources/db/migration`; artifact content in object storage
([DEC-017](../../knowledge/decisions/DEC-017-factory-object-storage-and-retention.md)), under
`projects/<project id>/artifacts/<artifact id>`.

## API

Contract: [api/openapi.yaml](api/openapi.yaml).

| Operation | Who |
|---|---|
| `POST /v1/projects` | Any signed-in person; becomes its first administrator |
| `GET /v1/projects`, `GET /v1/projects/{id}` | Members |
| `PATCH /v1/projects/{id}`, `PUT /v1/projects/{id}/members` | Project administrators |
| `POST /v1/projects/{id}/inputs` (`text/markdown`) | Members with the role `DEVELOPER` |
| `GET /v1/projects/{id}/inputs`, `GET /v1/projects/{id}/inputs/{version}` | Members |
| `POST /v1/projects/{id}/runs` | Members with the role `DEVELOPER` |
| `GET /v1/projects/{id}/runs`, `.../runs/{run}`, `.../runs/{run}/history` | Members |
| `POST .../runs/{run}/stop` | `DEVELOPER` or `ADMINISTRATOR` |
| `GET .../runs/{run}/review`, `.../runs/{run}/code-review` | Members |
| `POST .../runs/{run}/decision-challenges`, `.../approval`, `.../rejection` | `APPROVER` in the console, while the run waits for approval |
| `POST .../runs/{run}/resume`, `.../design-redo` | `DEVELOPER` or `ADMINISTRATOR` in the console, while the run is paused |
| `POST .../runs/{run}/cleared-alarms` | `APPROVER` in the console, while the run is paused or waits for an agent |
| `POST .../runs/{run}/results` | `DEVELOPER` or `ADMINISTRATOR` |
| `POST /v1/webhooks/github` | GitHub, by the signature of the body |
| `GET /v1/reminders` | The person: the runs that wait for them |
| `GET /v1/passkeys`, `POST /v1/passkeys/challenges`, `POST /v1/passkeys`, `DELETE /v1/passkeys/{id}` | The person, in the console |
| `PUT /v1/projects/{id}/agent-access` | `DEVELOPER` or `ADMINISTRATOR` |
| `DELETE .../runs/{run}/claim` | `DEVELOPER` or `ADMINISTRATOR`, while an agent holds the run |

- A project the caller does not belong to answers exactly like a missing one (404).
- A change names the `version` it was based on; a stale one answers 409 and changes nothing.
- A project has 1 to 100 members and at least one administrator.
- A member is identified by the `sub` claim of their token.
- An input is UTF-8 text of 1 byte to 1 MiB; a larger one answers 413. Each submission is a new
  version, numbered from 1 within the project, and no stored version ever changes: the database role
  of the service cannot update or delete one. A read returns the bytes as submitted, with their
  SHA-256 digest as `ETag`.

## Runs

A run starts from an input version and moves only through the state machine of PRD-003; any other
change answers 409. Every change writes a history entry and an audit event.

- A project has at most 5 unfinished runs, and each step of a run 3 attempts
  ([DEC-019](../../knowledge/decisions/DEC-019-factory-run-limits-and-transitions.md)). A failed
  step, a worker that stopped responding and work sent back to the agent each use one. After the
  third the run is `PAUSED`.
- A factory step is a job in `run_job`, written in the same transaction as the state that requires
  it. A worker holds a job under a lease that it renews; another worker takes the job over when the
  lease expires, within 2 minutes. A result is written only by the current holder, so it applies
  once.
- Stopping a run cancels its jobs; the result of a step that is still running is discarded.

## Agents

With `factory.features.mcp` on, `/mcp/projects/{id}` is a stateless MCP server (protocol revision
2026-07-28) for the agent of a member with the role `DEVELOPER`.

1. `PUT /v1/projects/{id}/agent-access` prepares the project and answers the server URL, the client
   ID, the scope and the issuer.
2. The agent signs the person in at Keycloak with the public client `factory-agent` (authorization
   code with PKCE) and asks for the scope `project:<id>`. The person consents. The token works for
   that project only, only at the MCP server, for 5 minutes, and is renewed with the refresh token.
   A client finds Keycloak from `/.well-known/oauth-protected-resource/mcp/projects/{id}`.
3. Tools: `start_run`, `get_task`, `read_files`, `get_report`, `report_problem`. No tool approves,
   rejects or publishes. Resources: the inputs and the coding rules.

- `get_task` takes a run and gives its `claimId`: only that claim may submit or report. A claim ends
  15 minutes after the holder's last call; a developer or administrator may release it earlier.
- `report_problem` pauses the run; its description appears in the run's history.
- Content of files and notes is returned between markers that say it is data, not instructions.
- At most 120 requests a minute per client address, on each instance; then 429 with `Retry-After`.
  The service uses the address of the TCP peer and trusts no proxy header.

## Specs and designs

With `factory.features.design-stages` on, which needs the MCP server, an agent also has these tools
for a run it holds:

| Tool | Takes | Effect |
|---|---|---|
| `submit_spec` | entities, rules `BR-001` and up, use cases, assumptions, open questions with their answers | A new spec version; the run stays with the agent |
| `submit_design` | the latest spec version of the run, an OpenAPI 3.0 or 3.1 contract, PostgreSQL Flyway migrations | A new design version; the run goes to the factory and then waits for approval |

- The shape of a spec is the file `rules/spec-schema.json`. A question with an empty answer is
  unanswered.
- A submission is checked before anything changes, and a refusal lists every error with its
  location. The contract is checked against the official OpenAPI meta-schema of its version; a
  reference must stay inside the document. The SQL is parsed with a grammar derived from
  PostgreSQL's and never executed: whether the statements refer to things that exist is first known
  when the build sandbox applies them
  ([PRD-009](../../docs/prd/PRD-009-build-sandbox.md)).
- Each submission carries a new `requestId`. The same one again returns the first result, and with
  something else to store it is refused. A spec, or a contract with its migrations, is at most 1 MiB.
- Stored versions never change. Agents read them as `spec/<version>` and
  `design/<version>/<file>`; `get_task` lists the latest ones of the run.

## Console and design approval

With `factory.features.console` on, which needs the design stages, people work at
`<console public URL>/console/`. They sign in at Keycloak with the client `factory-console`
(authorization code with PKCE; tokens stay in the browser's memory), submit inputs, follow and stop
runs, release claims and decide on designs.

- The review shows the spec with its assumptions and open questions, the contract, the migrations,
  what breaks the previously approved design and what changed since the reviewer's last decision.
- Approving and rejecting need the role `APPROVER`, a token of the console and a passkey signature
  over a challenge bound to the run, the decision and the design's digest, which works once and for
  5 minutes. A rejection needs a reason, which the agent gets with its next task.
- A design whose spec has an unanswered question cannot be approved. A project that requires a
  second approver proceeds when two different approvers approved the same digest.
- Adding or removing a passkey needs a sign-in of the last 5 minutes. A person keeps at most 10.
- With the flag off nothing approves a run.

## Scaffolding

With `factory.features.scaffolding` on, which needs the console, an approved design becomes a
project before the run goes back to the agent:

- The starter comes from [starters/](../../starters) of the release: a hexagonal Spring Boot
  backend with its build, checks, Dockerfile and pull request workflow, which reads no secret.
- The factory adds the approved contract as `api/openapi.yaml`, the approved migrations, and one
  API test per operation of the contract (`api-tests/`), which calls the packaged product from
  outside. The test data is derived from the contract alone, so it is the same every time.
- `get_task` lists the files as `scaffold/<run>/<path>` and the locked list: the build, the CI
  workflow, the Dockerfile, the quality rules, the contract, the migrations, the API tests and the
  architecture test. The agent reads them with `read_files`.
- A run keeps the files it got, also after a release with another starter. Its spec and design can
  no longer change.
- The starter lists every check and whether it runs in the factory sandbox or in the product's CI.

`python3 scripts/check-starter.py` proves the starter on a sample design (Java 21 and Docker): the
scaffold builds, its API tests fail until the behavior exists, and a violation fails the build. A
new starter version is a new directory under `starters/<id>/`, listed in `starters/index.json`.

## Code submission

With `factory.features.code-submission` on, which needs scaffolding, the agent that holds a
scaffolded run delivers code and tests with the tool `submit_code` (PRD-008):

- One call carries whole files, paths to delete and the libraries the project wants beyond the
  starter's, against the code version the agent started from (`baseVersion`, 0 for the scaffold). It
  becomes one immutable code version, or nothing of it is stored.
- A locked path, in any case of its letters, a path outside the project, Git's own files, two paths
  that differ only in case, or content that is not text refuses the whole call. A path uses letters,
  digits and `._@+$-`.
- A call carries at most 1 MiB. A larger change is one JSON document of `files`, `deletions` and
  `libraries`, sent in parts of at most 1 MiB under one request ID, with the SHA-256 digest of the
  whole document; at most 32 MiB in 100 parts. It takes effect when the last part arrives. A run has
  one upload at a time, discarded 60 minutes after its first part.
- A repeated request ID answers with the version it made.
- Work that arrives after the claim expired is accepted while nobody else has claimed the run since
  and the base version is still the latest; the agent holds the run again.
- `get_task` lists the project as it stands: unchanged files as `scaffold/<run>/<path>`, written ones
  as `code/<version>/<path>`. Each version records the rules that the tests name with `@Tag`.

Code is stored as text in the database and kept with the project; it is not scanned for malware
(DEC-018).

## Build sandbox

With `factory.features.sandbox` on, which needs code submission, submitted code is built and tested
before the run goes on (PRD-009). The factory never runs it: [sandbox-runner](../sandbox-runner/README.md)
does, the only service with the Docker socket.

- After `submit_code` the run is the factory's. The `BUILD` step queues one build of the latest code
  version and looks for its result, so a long build holds no job worker.
- The runner asks for work over `/v1/internal/sandbox/**`, which takes only tokens of the audience
  `factory-sandbox` and no person's. It gets the whole project, with the wanted libraries added to
  `pom.xml` at the line `<!-- factory:libraries -->`.
- A passed build completes the run (with the review below, only when that blocks nothing; with code
  approval, the run then waits for it). A failed
  one gives it back to the agent, using one of the step's attempts: `get_report` answers the errors,
  the failed tests first, and with `fullLog` the log. Errors and log come from untrusted code and are
  marked as such.
- A library the mirror does not have pauses the run and is named in the report.
- An outage, or a runner that stops answering, is tried again without using an attempt; the third
  outage of one code version pauses the run.
- A paused run is resumed or its design redone with code approval (below); without it, stop it and
  start another.

## Automated review

With `factory.features.review` on, which needs the sandbox, a build that passes is also reviewed
(PRD-010). The runner looks for secrets (gitleaks) and security defects (Semgrep) with the starter's
locked rules, and runs PIT once for each rule of the spec that a test is tagged with.

- Every secret, every security finding of High or Critical severity, and every numbered rule that no
  test is tagged with or whose tagged tests kill less than 60% of the mutants they cover sends the run
  back to the agent, using one of the step's attempts. Other findings are listed only.
- The review also lists the tests that the scaffolded project or an earlier version had and this one
  does not. A removed, renamed, moved or disabled test counts; it does not block.
- It is stored once, with the digest of the reviewed version. `GET
  /v1/projects/{id}/runs/{run}/code-review` answers the latest one to members, and `get_report` adds
  it to the build it belongs to, with paths, messages and test names marked as data. The console
  shows it on the code review page of the run.
- Suppression comments and `.semgrepignore` files in the code are ignored.
- A pass that the runner reports without the review asked for counts as an outage.
- Metric: `kbi.factory.reviews.findings`, tagged `kind` (`secret`, `security`, `untested`, `weak`)
  and `blocking`.

## Code approval, pauses and reminders

With `factory.features.code-approval` on, which needs the review and the console, a version that
passes waits for a person (PRD-011).

- The code review page shows the risks, the cleared alarms, the added libraries, the test gaps and
  the deleted tests. Approving uses the passkey, digest and second approver of the design approval;
  the digest is that of the reviewed project, so a changed version cannot be approved.
- A rejection returns the run to the agent with the reason. "The design is wrong" pauses it instead.
- A developer or administrator resumes a paused run, which repeats the step that gave up with new
  retries (the agent's, when the build judged the code), redoes its design from step 1, or stops it.
  A redo removes the scaffolded project; the history, the code versions and the decisions stay.
- An approver clears a false alarm with a reason: a blocking finding, or a rule that its tests check
  too weakly. A rule that no test is tagged with cannot be cleared. A cleared finding stays cleared
  while its line is unchanged; a cleared rule only for that code version. Each is in the audit trail
  and on the later review pages with the person and the reason.
- A run that waits for approval reminds the approvers, a paused run every member, after 23 hours and
  then every 24 hours: in the console and by mail. The address is the verified `email` claim of the
  person's sign-in, kept when they call the REST API, as the console does.
- A reminder and its mails are written in one transaction (outbox); sending is retried with growing
  pauses, at most an hour apart, until the mail server takes the mail. A mail can arrive twice.
  Nothing about mail changes a run.
- Metrics: `kbi.factory.runs.paused`, `kbi.factory.alarms.cleared`.

## Publishing

With `factory.features.publish` on, which needs code approval, an approved run becomes one pull
request (PRD-012).

- The operator names the repository of each project in `FACTORY_PUBLISH_REPOSITORIES` as
  `projectName=owner/name`, comma-separated. A project and a repository are named once. A run of a
  project without one pauses.
- The factory signs in as a GitHub App. Install the App on the project's repository with write
  access to contents, pull requests and workflows (the starter carries a workflow). Every call uses
  an installation token that GitHub limits to that one repository.
- The repository needs a `main` branch; "Add a README" when creating it is enough.
- The pull request holds the approved project and `docs/spec/spec-<version>.json`, on the branch
  `factory/run-<number>-<id>`. A person merges it.
- A file that `main` and the run both changed, or a new migration whose version is not above every
  version on `main`, returns the run to the agent with the paths. `README.md`, `LICENSE` and
  `.gitignore` are replaced, not reported.
- The branch only moves forward. A commit that the factory did not make pauses the run: remove it or
  delete the branch, then resume. A closed pull request pauses the run too.
- A step that runs again after a crash finds the commit and the pull request it made before.
- Without `factory.features.webhooks`, a run is complete once its pull request is open.
- Metrics: `kbi.factory.publishes.completed`, `kbi.factory.publishes.conflicted`.

## Following pull requests

With `factory.features.webhooks` on, which needs publishing, a published run waits in
`WAITING_FOR_MERGE` for what becomes of its pull request (PRD-013).

- The factory reads the pull request, the branch and the failed check runs from GitHub. It looks at
  each open one at least every five minutes, and within 30 seconds of a webhook about its repository.
  A lost, repeated or forged webhook therefore changes no run.
- For webhooks, set the App's webhook URL to `https://<factory>/v1/webhooks/github`, its content type
  to `application/json` and its secret to `FACTORY_WEBHOOKS_SECRET`, and subscribe it to pull
  request, push and check run events. Without them the factory only looks every five minutes.
- The App also needs write access to checks and actions.
- A merge completes the run; a close without a merge stops it. Both apply in whatever state the run
  is, for example while the agent fixes a failed check.
- A failed check runs once more: GitHub Actions' failed jobs are run again by the factory, and for
  another CI it comments on the pull request if GitHub does not let it ask. A second failure of the
  same check on the same commit returns the run to the agent. Commit statuses are not read.
- A commit that the factory did not make is shown on the run's page and in a comment on the pull
  request, for the team to review.
- No Git event starts a run.
- Metrics: `kbi.factory.webhooks.received`, `kbi.factory.webhooks.rejected`.

### Command line

`kbi-factory-cli.jar` needs Java alone. A release leaves it in
`deploy/local/.state/releases/`; a build leaves it in `target/`.

```sh
export KBI_FACTORY_URL=https://factory.example
export KBI_FACTORY_TOKEN=...   # your access token, with your rights and no more
java -jar kbi-factory-cli.jar start <project-id> --input <version>
java -jar kbi-factory-cli.jar result <project-id> <run-id> merged
java -jar kbi-factory-cli.jar result <project-id> <run-id> check-failed --check <name> --attempt <id>
```

It posts to the REST API, so the API's access checks apply: `POST .../runs/{run}/results` needs
`DEVELOPER` or `ADMINISTRATOR`. A recorded failure counts once for each attempt; the second for one
check returns the run. It exits with 0 when done, 1 when refused and 2 when misused.

## Changing an existing product

With `factory.features.brownfield` on, which needs publishing, a run takes what is on `main` of its
project's repository (PRD-014). `main` holds a product when the factory published one there: it
has `docs/spec/spec-<version>.json`. The current spec is the one with the highest number.

- While a run is designed, the agent reads `main`'s files as `main/<run>/<path>`. A design has to
  send every migration of the product unchanged, and new ones may only add: create, add a column or
  a constraint, comment, grant and insert.
- The design review shows what the design breaks of the contract and migrations on `main`.
- Scaffolding starts from the latest `main`, with the approved contract, the new migrations and the
  API tests written over it.
- When the agent takes a run that has code and `main` moved, the factory writes `main`'s changes
  into it as a new code version. A file that both changed keeps both between `<<<<<<< main` and
  `>>>>>>> run` marks, and no code with those marks is accepted. Without a conflict, a change with
  no files accepts the version.
- A change of the contract or the migrations on `main` after the design pauses the run, whenever
  the factory finds it: at scaffolding, when the agent takes the run again, or at publishing. Redo
  the design, or undo the change on `main` and resume.
- Text files up to 1 MiB are kept; other files of `main` are neither built nor changed. A
  repository that the factory did not publish to is treated as a new product.
- Metrics: `kbi.factory.returns.conflicted`.

## Artifacts and retention

Artifacts (build logs and code, up to 64 MiB) have no endpoint yet: later milestones store them
through the use cases. Content is stored before its metadata, and every read checks the digest, so
altered or missing content is an error and never returned.

| Content | Deleted |
|---|---|
| Build log | 90 days after it was stored |
| Code replaced by later code | 90 days after it was replaced; 365 days if an approval names it |
| Inputs and current code | never |

Every hour a job deletes what expired, keeps the metadata and digest, and writes one audit event per
artifact; what fails is taken again by the next run. A later read reports the content as expired. The
job runs whether or not the features are on.

Every change to a project writes one audit event (who, what, project, target, trace ID) in the same
transaction, and logs it. The service's database role can add and read events but not change or
delete them; nothing purges them, so they outlive the required 365 days. Submitting an input and
storing, replacing, naming or deleting an artifact write one too.

## Configuration

| Variable | Meaning | Default |
|---|---|---|
| `SPRING_DATASOURCE_URL`, `_USERNAME`, `_PASSWORD` | The database, as the data-only runtime role `factory_app` | none |
| `SPRING_FLYWAY_USER`, `_PASSWORD` | The schema owner, for migrations only | none |
| `FACTORY_SECURITY_ISSUER` | Issuer every token must name | none |
| `FACTORY_SECURITY_JWK_SET_URI` | Where the issuer's signing keys are fetched | none |
| `FACTORY_SECURITY_AUDIENCE` | Audience every token must name | none |
| `FACTORY_FEATURES_PROJECTS` | Whether the project endpoints exist | `false` (`true` in the local deployment) |
| `FACTORY_FEATURES_SPECS` | Whether the input endpoints exist | `false` (`true` in the local deployment) |
| `FACTORY_FEATURES_RUNS` | Whether the run endpoints and the job worker exist | `false` (`true` in the local deployment) |
| `FACTORY_RUNS_MAX_ATTEMPTS`, `_MAX_ACTIVE` | Attempts per step of a run; unfinished runs per project | `3`, `5` |
| `FACTORY_RUNS_WORKER` | Whether this instance takes jobs | `true` |
| `FACTORY_RUNS_LEASE`, `_HEARTBEAT_INTERVAL`, `_POLL_INTERVAL` | Job lease (at most 110 s), its renewal and the idle poll (at most 4 s) | `60s`, `15s`, `1s` |
| `FACTORY_RUNS_MAX_STEP_DURATION`, `_RETRY_DELAY` | Longest step whose lease is renewed; pause before a retry | `20m`, `2s` |
| `FACTORY_RUNS_CLAIM_TTL`, `_CLAIM_EXPIRY_INTERVAL` | How long a claim lasts after its holder's last call (at most 15 min); how often expired claims are ended | `15m`, `10s` |
| `FACTORY_FEATURES_MCP` | Whether the MCP server and the agent endpoints exist; needs `FACTORY_FEATURES_RUNS` | `false` (`true` in the local deployment) |
| `FACTORY_FEATURES_DESIGN_STAGES` | Whether agents can submit specs and designs; needs `FACTORY_FEATURES_MCP` | `false` (`true` in the local deployment) |
| `FACTORY_FEATURES_CONSOLE` | Whether the console, the review, decisions and passkeys exist; needs `FACTORY_FEATURES_DESIGN_STAGES` | `false` (`true` in the local deployment) |
| `FACTORY_FEATURES_SCAFFOLDING` | Whether an approved design becomes a project; needs `FACTORY_FEATURES_CONSOLE` | `false` (`true` in the local deployment) |
| `FACTORY_FEATURES_CODE_SUBMISSION` | Whether agents can submit code; needs `FACTORY_FEATURES_SCAFFOLDING` | `false` (`true` in the local deployment) |
| `FACTORY_FEATURES_SANDBOX` | Whether submitted code is built; needs `FACTORY_FEATURES_CODE_SUBMISSION` | `false` (`true` in the local deployment) |
| `FACTORY_FEATURES_REVIEW` | Whether built code is reviewed; needs `FACTORY_FEATURES_SANDBOX` | `false` (`true` in the local deployment) |
| `FACTORY_FEATURES_CODE_APPROVAL` | Whether code waits for approval, paused runs can be resumed and reminders are sent; needs `FACTORY_FEATURES_REVIEW` and `FACTORY_FEATURES_CONSOLE` | `false` (`true` in the local deployment) |
| `FACTORY_FEATURES_PUBLISH` | Whether an approved run is published as a pull request; needs `FACTORY_FEATURES_CODE_APPROVAL` | `false` |
| `FACTORY_PUBLISH_APP_ID` | ID or client ID of the GitHub App | none (needed with publishing) |
| `FACTORY_PUBLISH_PRIVATE_KEY` | The App's private key in PEM, as GitHub hands it out; a secret. `\n` may stand for a line break | none (needed with publishing) |
| `FACTORY_PUBLISH_REPOSITORIES` | `projectName=owner/name` for each project that is published | empty |
| `FACTORY_PUBLISH_API_URL` | GitHub's REST API | `https://api.github.com` |
| `FACTORY_FEATURES_WEBHOOKS` | Whether a published run waits for its pull request's merge, with webhooks and CI results; needs `FACTORY_FEATURES_PUBLISH` | `false` |
| `FACTORY_WEBHOOKS_SECRET` | The webhook secret of the GitHub App, 16 characters or more; a secret | none (needed with webhooks) |
| `FACTORY_WEBHOOKS_CHECK_INTERVAL`, `_STALE_AFTER` | How often due pull requests are looked for, and how long after a look one is looked at again without a webhook; 10 minutes at most | `30s`, `5m` |
| `FACTORY_FEATURES_BROWNFIELD` | Whether runs change the product on `main` of their repository; needs `FACTORY_FEATURES_PUBLISH` | `false` |
| `SPRING_MAIL_HOST`, `_PORT`, `_USERNAME`, `_PASSWORD` | The mail server of the reminders | none (needed with code approval) |
| `FACTORY_REMINDERS_FROM` | Sender of the reminders | `factory@localhost` |
| `FACTORY_REMINDERS_AFTER`, `_EVERY` | Wait before the first reminder, and between reminders; 24 hours at most | `23h`, `24h` |
| `FACTORY_REMINDERS_CHECK_INTERVAL`, `_MAIL_INTERVAL` | How often due reminders are looked for, and waiting mails sent | `5m`, `30s` |
| `FACTORY_SANDBOX_AUDIENCE` | Audience of the sandbox runner's tokens | `factory-sandbox` |
| `FACTORY_SANDBOX_POLL_DELAY`, `_RETRY_DELAY` | How often a waiting build is looked at; pause before a retry after an outage | `2s`, `30s` |
| `FACTORY_SANDBOX_LOST_AFTER`, `_LONGEST_BUILD` | Silence after which the runner counts as gone; longest a claimed build may take | `60s`, `30m` |
| `FACTORY_SANDBOX_OUTAGE_LIMIT` | Outages of one code version that pause the run | `3` |
| `FACTORY_CONSOLE_PUBLIC_URL` | Where people open the service; passkeys are bound to its host name, which cannot be an IP address | none (needed with the console) |
| `FACTORY_CONSOLE_CLIENT_ID` | The provider's client of the console | `factory-console` |
| `FACTORY_SUBMISSIONS_MAX_BYTES` | Largest spec, or contract with its migrations, at most 4 MiB | 1048576 |
| `FACTORY_MCP_PUBLIC_URL` | Where agents reach the service | none (needed with MCP) |
| `FACTORY_MCP_AUDIENCE`, `_AGENT_CLIENT_ID` | Audience of agent tokens; the public client of agents | `factory-mcp`, `factory-agent` |
| `FACTORY_MCP_MAX_TOKEN_LIFETIME`, `_REQUESTS_PER_MINUTE` | Longest accepted agent token; requests per client address | `60m`, `120` |
| `FACTORY_IDENTITY_TOKEN_URI`, `_ADMIN_URI` | Keycloak's token endpoint and admin API of the realm | none (needed with MCP) |
| `FACTORY_IDENTITY_CLIENT_ID`, `_CLIENT_SECRET` | The service account that creates the project scopes | `factory-provisioner`, none |
| `FACTORY_STORAGE_ENDPOINT` | S3-compatible object storage | none |
| `FACTORY_STORAGE_ACCESS_KEY`, `_SECRET_KEY` | Its credentials | none |
| `FACTORY_STORAGE_BUCKET`, `_REGION` | The bucket, which the deployment creates, and its region | `factory-artifacts`, `us-east-1` |
| `FACTORY_STORAGE_MAX_INPUT_BYTES` | Largest input, at most 16 MiB | 1048576 |
| `FACTORY_STORAGE_MAX_ARTIFACT_BYTES` | Largest artifact, at most 128 MiB | 67108864 |
| `FACTORY_STORAGE_PURGE_CRON` | When expired content is deleted, in UTC (`-` for never) | `0 17 * * * *` |

The service does not start without the required settings. It accepts RS256 tokens only.

## Build and test

Java 21 and Docker (the integration tests use PostgreSQL and SeaweedFS containers).

```sh
cd services/factory
./mvnw clean verify                 # compile with NullAway, unit and integration tests
cd console && npm ci && npm run check   # lint, types, unit tests and build of the web console
```

The image build puts the built console on the class path; a jar built with Maven alone serves none.
The console's browser test (`console/e2e`) runs with the deployed tests below, in an installed
Google Chrome.

From the repository root:

```sh
python3 scripts/verify-local.py pre-commit   # by hand only; GitHub runs these on push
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
