# DEC-025: Choices made while implementing PRD-003 to PRD-014, for review

## What

The choices that the PRDs and their decisions leave open and that Claude made while implementing
them. The owner asked for the recommended option to be taken and recorded for review afterwards, so
each entry is in force until the owner changes it.

- Status: decided
- Conflict / relationship IDs: none unless an entry names one
- Opened: 2026-12-22
- Decided: 2026-12-22; entries from PRD-006 on: 2026-12-24 and later
- Decision maker: Claude, under the repository owner's instruction of 2026-12-22 below; accepted by
  the owner on 2026-12-26
- Supersedes / superseded by: none

## Why

The repository asks for the owner's decision before an unresolved choice is implemented. The owner
instructed on 2026-12-22: "Implement for all prds. Once each prd implementation is done, commit and
push. Go ahead with your suggestions then record for my review afterward".

For PRD-006 to PRD-014 the owner instructed on 2026-12-24: "Implement turn by turn for prd 006-014.
Commit and push once each prd is done. Go ahead with your suggestion and record decisions along the
way".

For PRD-010 to PRD-014 the owner instructed again on 2026-12-25: "Implement turn by turn for prd
010-014. Commit and push whenever each is done. Go ahead with your suggestion and record your
decisions".

On 2026-12-26 the owner accepted all entries as they are, without going through each one. An entry can
still be changed later.

These instructions cover choices of design and scope. They do not cover spending, publishing outside
this repository, using an account or credential, or deleting anything that is not the session's own.

## Where

`services/factory` and whatever each entry names.

## When

One section per PRD, added with its implementation. Review any entry at any time; a changed choice
gets a new record that names the entry it replaces.

## How

Each entry gives the choice and what else was possible.

### PRD-003: run orchestrator and job queue

| ID | Choice | Alternatives |
|---|---|---|
| 003-1 | The steps are stubs that pass: checking a submission leads to approval, delivery completes the run. An agent's claim and submission exist as use cases without endpoints until PRD-004 and PRD-005 | A debugging endpoint that fires any event |
| 003-2 | `POST .../runs/{run}/approval` asks only for the `APPROVER` role until PRD-006 adds the passkey confirmation; the feature is off by default. Replaced by 006-2 | No approval endpoint until PRD-006, leaving PRD-003 AC-001 untested over HTTP |
| 003-3 | Developers start runs; developers and administrators stop them; approvers approve; members read | Administrators only for stopping |
| 003-4 | A failed attempt of a step is an error, a worker that stopped responding, or work sent back to the agent; a person's rejection is none | Count only errors and dead workers |
| 003-5 | Lease 60 s renewed every 15 s for at most 20 minutes of one step, idle poll 1 s, retry after 2 s; `factory.runs.worker` turns the worker off on an instance | A database-side lock held for the whole step |
| 003-6 | A job is taken by one conditional update and ended only with the lease token of that claim | `SELECT ... FOR UPDATE SKIP LOCKED` |
| 003-7 | The job retries are declared as the Retry pattern, whose registry entry becomes a manual review | Leave the pattern undeclared |

### PRD-004: MCP server, agent tokens and claims

**Read 004-1 first**: it gives `factory` a standing permission in Keycloak.

| ID | Choice | Alternatives |
|---|---|---|
| 004-1 | A token is bound to a project by one Keycloak client scope per project, `project:<id>`, which `factory` creates when a developer or administrator asks for agent access. It signs in as the service account `factory-provisioner`, which holds the realm role `manage-clients`: enough to change any client of the realm | An administrator creates each scope by hand; Keycloak's parameterized scopes, a preview feature that DEC-020 does not allow |
| 004-2 | Each project has its own MCP server URL, `/mcp/projects/<id>`, and the token's project must be the one in the URL | One URL, with the project taken from the token only |
| 004-3 | Agent tokens have the audience `factory-mcp`, so the REST API refuses them and the MCP server refuses REST tokens | One audience, with each surface checking the scopes |
| 004-4 | A claim belongs to a person, held by its claim ID; a call of the holder renews it when it comes from the same sign-in session or presents the claim ID. `get_task` renews only when it presents the claim ID, so that an agent that lost the ID cannot keep its claim alive by asking | Renew on every call of the person, whichever agent makes it |
| 004-5 | Releasing a claim is the run's `CLAIM_EXPIRED` event, asked for by a developer or administrator, with its own audit action | A separate release event |
| 004-6 | What `report_problem` records is a note on the run's history entry, which members read | A separate table of problem reports |
| 004-7 | The request limit is counted per peer address before the token is checked, in memory on each instance, as PRD-004 sets; so the integration rule ABUSE-05, a limit enforced across instances, is declared not applicable | Count only accepted requests |
| 004-8 | The protected resource metadata names the configured public URL, never the request's `Host` header | Derive the resource from the request |
| 004-9 | The coding rules an agent reads are a placeholder file in the service until a milestone defines them | No coding rules resource until then |
| 004-10 | `factory.features.mcp` needs `factory.features.runs`; the service does not start otherwise | Turn the run features on implicitly |
| 004-11 | Access tokens keep the realm's 5 minutes, within the 60 of NFR-001; an agent is cut off by revoking its refresh token or ending its session | Longer access tokens |
| 004-12 | The integration tests of the MCP server run in a second Failsafe execution: the MCP SDK and the contract validator need different major versions of one library | Drop one of the two validators |

### PRD-005: requirements analysis and design submissions

**Read 005-1 first**: it decides how much "checked" means for a database schema.

| ID | Choice | Alternatives |
|---|---|---|
| 005-1 | Submitted SQL is parsed, never executed, with the ANTLR PostgreSQL grammar of `antlr/grammars-v4`, vendored (MIT). It checks syntax only, one error per wrong statement; a missing table shows when PRD-009 applies the migrations. A grammar is not PostgreSQL itself, so it may refuse rare valid syntax. The generated parser meets the architecture rules as any code does: the grammar's hooks are its own members, its labels are removed, and the build makes two name tables of the lexer final. After 50,000 characters of failing statements in one submission, the rest are read with the fast prediction only, which keeps a 1 MiB submission of broken SQL within seconds. The group `org.antlr` joins the approved dependencies | Apply the migrations to a throwaway database, which runs text from an agent on a server; JSqlParser, which accepted `primary kye` and refused `not valid` when tried; `org.sqlcj:pg-parser`, a days-old project that Maven Central did not have |
| 005-2 | A contract is OpenAPI 3.0 or 3.1, checked against the official meta-schemas kept in the service. References stay inside the document, and YAML aliases are refused. The group `tools.jackson.dataformat` joins the approved dependencies | swagger-parser, which can fetch references |
| 005-3 | A spec needs at least one entity, rule and use case; rules are numbered `BR-001`; an answer is a required field that stays empty while open. The shape is `rules/spec-schema.json` | Free-form lists, or more fields per use case |
| 005-4 | A spec leaves the run with the agent; a design hands it to the factory. A design is for the latest spec version of its own run | A submit step of its own; a design for any spec version of the project |
| 005-5 | A request ID is a UUID, unique in its project and kept as long as the versions. It answers a resend also after the claim ended; with other content it is refused | Expire request IDs after a period |
| 005-6 | A spec, or a contract with its migrations, is at most 1 MiB (`factory.submissions.max-bytes`), the size NFR-001 measures | A larger or no separate limit |
| 005-7 | Specs and designs are immutable rows in PostgreSQL, numbered per project like inputs | Object storage, as for artifacts |
| 005-8 | Agents read submissions through `read_files`; REST endpoints for people come with the console of PRD-006 | Add the endpoints now |
| 005-9 | A refused submission uses none of the 3 attempts of a step: nothing was handed to the factory | Count it, and pause a run whose agent keeps failing |

### PRD-006: web console and design approval

| ID | Choice | Alternatives |
|---|---|---|
| 006-1 | Passkey registrations and assertions are verified with WebAuthn4J (`webauthn4j-core`, Apache-2.0); `com.webauthn4j` is added to the approved dependency groups | Spring Security's passkey support, which needs its own login session (DEC-021 keeps none); own verification code |
| 006-2 | The approval endpoint of PRD-003 (003-2) is replaced: a run is approved only with a passkey, so only while `factory.features.console` is on. With the flag off a waiting run stays waiting | Keep the role-only approval beside it, which would bypass FR-004 |
| 006-3 | A decision's challenge is a random nonce followed by SHA-256 of nonce, run, decision and design digest, so the signature itself names what was decided; the signed data is kept with the decision | A random challenge bound to the content only in the database |
| 006-4 | Deciding and every passkey operation accept only tokens whose `azp` is the console's client | Accept any REST token of the audience, which lets a script use a stolen command-line token |
| 006-5 | "An authentication at most 5 minutes old" is the token's `auth_time` | Ask the provider with each request |
| 006-6 | A confirmation requires user verification; attestation is not asked for; at most 10 passkeys per person; a removed passkey stays as a row | Require attestation and a list of allowed authenticators |
| 006-7 | Approvals count only from people who are approvers at the time of the deciding one | Count every recorded approval |
| 006-8 | "Previously approved" is the project's latest design that completed an approval; "since your last review" is the latest design the reviewer approved or rejected | Record every opening of the review page |
| 006-9 | Breaking changes are found by the factory's own comparison of operations, parameters, bodies and schemas, and of changed migrations; the review also shows the whole difference | Run openapi-diff, a Node or Java tool with its own parser, inside the service |
| 006-10 | The console is React with `oidc-client-ts` (tokens in memory only) and `diff`, built by Vite, kept in `services/factory/console` and served by `factory` itself under `/console/` with a strict Content-Security-Policy. It has no member management: the API does that | A separate service or web server for the console |
| 006-11 | The console's browser test runs with the deployed tests in the installed Chrome with a virtual authenticator; an agent in the same test submits the design over MCP | Test the console against a mocked API only |
| 006-12 | The console's address is `http://localhost:<port>` locally, since passkeys need a host name; the Keycloak client `factory-console` is in the realm file, which an existing realm does not import again (see the runbook) | Change the realm of an existing deployment from the delivery script |

### PRD-007: template library and project scaffolding

| ID | Choice | Alternatives |
|---|---|---|
| 007-1 | Starters live in `starters/<id>/<version>/` at the repository root, each a real project that the repository's style, structure and Semgrep checks scan; the factory's jar carries them. `.github/CODEOWNERS` names the owner for them; requiring that review on `main` is a repository setting the owner makes | Under `services/factory`, where the service checks would treat them as part of that service |
| 007-2 | A run's starter version is fixed when the run is scaffolded, its first use, by storing every file with the run; later steps never read the library for that run | Fix the version at the start of the run and keep every released version in the jar |
| 007-3 | The API tests are a locked harness in the starter plus `operations.json`, one request per operation, which the factory derives from the contract: nothing of the agent-submitted contract becomes Java source | Generate a Java test class per operation |
| 007-4 | A test requires that a route serves the operation, that the status and body are declared by the contract, and that a call without a token is refused; only a read that names no resource must also succeed (403 and 404 are accepted). A generated sample can break a business rule, and a locked test the agent cannot satisfy would block the run | Require success of every operation |
| 007-5 | The API tests run the packaged jar as its own process against a throwaway PostgreSQL, with a token issuer of their own | `@SpringBootTest` in the product, which lets test-source components replace behavior |
| 007-6 | The approved migrations lock their whole directory: a schema change is a design change. The starter locks `.github/`, `.mvn/`, `quality/`, `api/` and `api-tests/` as directories | Lock files one by one, which lets an agent add a workflow |
| 007-7 | Once a run has its project, a new spec or design of that run is refused | Accept it and ask for a second approval (returning to design is PRD-011) |
| 007-8 | Of the full set of this repository (DEC-022 Q1) the product's CI leaves out: SonarQube (a product has no server or token; the owner connects one with the published repository), and SQLFluff, the schema conventions and Spectral, which would judge design files the product cannot change. Runtime checks (ZAP, performance, SLO) are not checks of code or build. Follow-up: run the Spectral ruleset and the migration conventions on design submissions | Keep them in the product's CI, where they could fail with no allowed fix |

DEC-022's condition is met: `scripts/check-starter.py` shows PIT 1.30.2 with its JUnit 5 plugin
1.2.3 killing mutants with JUnit 6 on the starter, filtered by a rule's `@Tag`.

### PRD-008: code submission

| ID | Choice | Alternatives |
|---|---|---|
| 008-1 | Code versions are numbered per project, as specs and designs are. A version stores what it changed; the project at a version is the scaffold with the run's changes up to it, and its digest covers every file and the wanted libraries | Store the whole project with each version, up to the size of the project times its versions |
| 008-2 | One tool, `submit_code`, takes a change whole or in parts. The parts are one JSON document cut into strings, with the digest of the whole; at most 100 parts. A call that is whole counts as one part and carries at most 1 MiB | A second tool for parts; one part per file, which cannot send a file above 1 MiB |
| 008-3 | A run has one incomplete upload: a new request ID replaces it, which bounds what a claim holder can park at 32 MiB per run. It is discarded 60 minutes after its first part | Any number of uploads, each expiring on its own |
| 008-4 | `libraries` is the complete list wanted beyond the starter's; leaving it out keeps the base version's. They are recorded as coordinates only: nothing resolves them until the build of PRD-009 and the review of PRD-010 | Added and removed libraries per version |
| 008-5 | For late work, the run's latest claim may still deliver while nothing but time has ended it: a release, a reported problem, a rejection or a stop ends that. The holder gets the claim back and the version is stored | Store it and leave the run waiting, so another agent could claim it just after |
| 008-6 | A path uses ASCII letters, digits and `._@+$-`; names beginning `.git` are refused except `.gitkeep`; a path differing from a locked one only in case is locked too | Any path the file system takes |
| 008-7 | Starter 1.0.0, not yet released, also locks the settings files of ArchUnit and JUnit in both resource directories, which could switch checks off. Suppression comments in submitted code are not refused here; the review of PRD-010 covers them | Leave them to the review |
| 008-8 | A code version leaves the run with the agent; handing it to the build is PRD-009 | Move the run to the factory with no step to run |
| 008-9 | A version records every `@Tag("BR-nnn")` under `src/test/`. The task requires the tag on each test; the factory does not refuse a test without one, as it cannot tell which classes are rule tests | Refuse untagged test classes |

### PRD-009: build sandbox, tests and reports

**Read 009-1 and 009-7 first**: they decide how far the isolation reaches.

| ID | Choice | Alternatives |
|---|---|---|
| 009-1 | `sandbox-runner` has no API. It asks the factory for builds over `/v1/internal/sandbox`, signing in as its own confidential client whose tokens carry the audience `factory-sandbox`, and reports each verdict until the factory has it | The factory calls the runner, which then serves requests while it holds the Docker socket |
| 009-2 | The `BUILD` step queues a build and looks for its result at intervals, so a long build holds no job worker; a runner that stops naming a build for 60 s, or holds one for 20 minutes, has lost it | A worker that waits for the whole build |
| 009-3 | The third outage of one code version pauses the run, which AC-005 states; NFR-003 can be read as three retries after the first outage, a fourth attempt | Pause after the fourth |
| 009-4 | The build runs in one container and the API tests in a second, fresh one that gets the project's files again and the built jar, so the first build cannot change the tests. The application still runs as a process beside the API tests that call it | Run everything in one container; run the application and the tests in separate containers, which the starter's test harness does not do |
| 009-5 | Each build gets an internal Docker network in isolated gateway mode, without even the host's address, with the mirror and a throwaway PostgreSQL that trusts connections from that network | A shared network with firewall rules |
| 009-6 | The mirror is Reposilite with an allow list of Maven groups in `deploy/sandbox/mirror/shared.json`, narrowed to named owners in namespaces that anyone may publish under. A failed fetch from Maven Central is an outage, not a missing library | A list of single artifacts, which every version change of a dependency would break |
| 009-7 | The runner mounts the Docker socket, joins its group, and is the one exception that the Compose policy allows. Whoever controls the runner controls the machine | A socket proxy that limits the calls; a rootless engine for builds only. Both are worth doing before the factory serves people who are not trusted |
| 009-8 | A passed build completes the run until PRD-010 and PRD-011 add their steps | Leave the run waiting at a step that does not exist yet |
| 009-9 | The groups `com.github.docker-java`, `org.apache.commons` (`commons-compress`) and `org.immutables` join the approved dependencies | The `docker` command line in the image; an own tar writer |
| 009-10 | The requested libraries are inserted into the starter's `pom.xml` at a marker line. A missing library is named in the report and the log; the console does not show builds yet | Let the agent edit the build file, which is locked |
| 009-11 | A library that is missing or an outage pauses the run, and no endpoint resumes a paused run yet: the person stops it and starts another. Follow-up: a resume endpoint | Add the endpoint now |

### PRD-010: automated review

**Read 010-5 and 010-9 first**: they decide what a mutation score means and how far it can be trusted.

| ID | Choice | Alternatives |
|---|---|---|
| 010-1 | The review is three more phases of the same build work item: the runner runs them after the tests pass and reports them with the verdict | A factory step and a queue of its own, which would send the project to the runner twice |
| 010-2 | Secrets: gitleaks. Security: Semgrep. Both run with the starter's locked rules, outside the built code's reach. The static analysis of FR-001 is the checks the build already fails on. The scan of dependencies for known vulnerabilities stays in the product's own CI: the sandbox has no network to fetch advisories | A vulnerability database mirrored into the sandbox |
| 010-3 | A Semgrep `ERROR` counts as High and blocks, `WARNING` as Medium, anything else Low; every secret is blocking. A file that Semgrep could not parse is a Medium finding | Ask each rule for its own severity |
| 010-4 | `nosemgrep`, `gitleaks:allow` and `.semgrepignore` in submitted code are ignored (a `.gitleaksignore` is already refused). Semgrep looks at `src/main`, gitleaks at everything | Honour suppressions and show them to the approver |
| 010-5 | A rule's score is the mutants killed over the mutants covered, by the tests tagged with the rule alone, in the packages the starter mutates (`domain`, `application`). A tagged rule whose tests cover no mutant there is weak, so a rule tested only through an adapter needs a test of the domain or application too. PIT's annotation filter is off, so `@Generated` cannot hide code | Count such a rule as tested; mutate every package |
| 010-6 | A test counts as deleted when the scaffolded project or any earlier version of the run had it and the reviewed version does not: removed, renamed, moved or disabled. It is listed and does not block | Compare with the previous version only, which forgets a test after one more version |
| 010-7 | The review is read through REST and `get_report`; its console page is built with the code approval of PRD-011 | A page now that PRD-011 replaces |
| 010-8 | The review has 10 minutes of its own after the 15 of the build (NFR-001), and the factory now waits 30 minutes for a claimed build before it counts the runner as lost (replacing the 20 of 009-2) | One limit for both |
| 010-9 | Mutation reports come out of a container that runs the agent's tests, so code written to cheat could forge its scores. Secrets and security findings come from containers that run nothing of the project | Run PIT under a separate user from the tests, which PIT's own test processes do not allow |
| 010-10 | The gitleaks image comes from Docker Hub (`zricethezav/gitleaks`, the publisher's), pinned by digest | GitHub's registry |
| 010-11 | The library mirror also serves the old reporting libraries and the Spock BOM that PIT's Maven plugin needs: one artifact each, and the group `javax.annotation`, whose artifact name the mirror cannot list alone. Agents may then use them too | Run PIT without its Maven plugin, with a class path the runner would have to assemble |

### PRD-011: code approval, pauses and reminders

**Read 011-2, 011-6 and 011-9 first**: they decide what a person can wave through, what is thrown away and who gets no mail.

| ID | Choice | Alternatives |
|---|---|---|
| 011-1 | The design's approval, rejection and challenge endpoints decide the code too: once the run has its project, what waits is the latest code version, and the digest is that of its reviewed project | Separate endpoints for code |
| 011-2 | A false alarm is a blocking finding or a weakly tested rule. A rule that no test is tagged with cannot be cleared. A cleared finding stays cleared while its line is unchanged; a cleared rule only for the code version looked at | Clear anything; clear a finding by rule and file, which would hide a new defect of the same kind |
| 011-3 | An approver clears an alarm in the console, with a reason and without a passkey, while the run is paused or waits for an agent. When nothing blocks any more, the run waits for approval, which needs the passkey | Ask for a passkey to clear too |
| 011-4 | "The design is wrong" is a rejection with a flag, confirmed with the passkey like any rejection | A button of its own |
| 011-5 | Resume repeats the factory step that gave up, unless the build judged the code, in which case the run goes to the agent. Attempts and outages count again from the resume. A developer or administrator may resume or redo | Always give the run to the agent, which cannot fix an outage |
| 011-6 | Redoing the design removes the run's scaffolded project, which the design can rebuild, and ignores the earlier code versions; history, versions and decisions stay, and version numbers go on. The new project may use a newer starter | Keep the old project and code under the new design |
| 011-7 | Responsible people are the approvers of a run that waits for approval, and every member of a paused one | Only the person who started the run |
| 011-8 | The first reminder comes after 23 hours and then every 24, so the check interval keeps it within the 24 of NFR-001 | Remind at once |
| 011-9 | Mail addresses are the verified `email` claim of tokens that people used on the REST API, kept by the factory; no new permission in Keycloak. A member who never used the console gets no mail | Read addresses from Keycloak's admin API |
| 011-10 | Mail is sent at least once: it is retried with growing pauses, at most an hour apart, for as long as it takes, and can arrive twice. Reminders also cover design approvals | Give up after some attempts |

### PRD-012: publishing a pull request

| ID | Choice | Alternatives |
|---|---|---|
| 012-1 | The operator maps each project to its repository (`FACTORY_PUBLISH_REPOSITORIES`, by project name); a repository belongs to one project | A project administrator naming it in the console, which would let one team claim another's repository |
| 012-2 | Conflicts compare what `main`, the scaffold and the run hold at each path; `README.md`, `LICENSE` and `.gitignore` are replaced without a conflict | Refusing any existing file, which refuses every new repository GitHub initialised |
| 012-3 | The Git host computes content IDs, from trees that no commit holds | Computing Git's SHA-1 IDs in the factory, which its security rules forbid (DATA-05) |
| 012-4 | A branch with a commit the factory did not make, and a closed pull request, pause the run; a deleted branch is made again | Overwriting, or returning the run to the agent, who can fix neither |
| 012-5 | The spec goes to `docs/spec/spec-<version>.json`; the design is already part of the project | A rendered Markdown spec, which would not be what was approved |
| 012-6 | A commit is recorded before the branch gets it, so a crash is not taken for a person's edit | A transaction around the call to GitHub, which cannot exist |
| 012-7 | The job that the approval queues in its own transaction is the outbox of the publish | A second outbox table for one side effect |
| 012-8 | Until PRD-013 adds merge results, a run completes when its pull request is open | Leaving every run waiting for a result nothing sends |
| 012-9 | Tested against a stand-in of GitHub's API; no App was created and no real repository was written | Using an account, which these instructions do not cover |

### PRD-013: webhooks, CI results and the command line

| ID | Choice | Alternatives |
|---|---|---|
| 013-1 | A webhook only marks its repository; the factory then reads pull requests and checks from GitHub, so duplicates, order and forged bodies change nothing and a lost event is found by the periodic look | Acting on the payload with an inbox of delivery IDs, which still needs the reads to recover lost events |
| 013-2 | A published run waits in a new state `WAITING_FOR_MERGE`, only with the flag; a merge or close ends the run in any unfinished state (supersedes 012-8 with the flag on) | Completing at publish and reopening runs, which a finished run cannot |
| 013-3 | A second failure is counted per check name and commit; the factory reruns GitHub Actions' failed jobs, and for another CI asks GitHub to and else comments, asking the team | Returning at once when a check cannot be rerun, which FR-004 does not allow |
| 013-4 | Only check runs are read, not commit statuses | Reading both, which counts one CI twice |
| 013-5 | A commit after approval is flagged on the run and commented once on the pull request; it pauses nothing | Stopping the run, which the team's review does not need |
| 013-6 | The command line is a client of the REST API with the person's token from the environment, in a JDK-only jar built from the factory's module | A service of its own, with its gates and no work of its own; a token argument, which shell history keeps |
| 013-7 | Recording a passed check is not offered: it would change nothing | An operation without effect |
| 013-8 | The release copies the command line's jar out of the released image to `deploy/local/.state/releases/` | Publishing it to a package registry, which these instructions do not cover |
| 013-9 | Tested against a stand-in of GitHub's API; no webhook was delivered by GitHub | Using an account, which these instructions do not cover |

### PRD-014: existing projects and returns to the latest main

| ID | Choice | Alternatives |
|---|---|---|
| 014-1 | `main` holds a product when it has `docs/spec/spec-<version>.json`; the current spec is the highest number, which is the latest submitted one | A pointer file naming the current spec, which changes what is published |
| 014-2 | A run keeps a snapshot of the text files of `main` in the database, taken when the agent takes it and at scaffolding | Reading `main` again at every step, which cannot say what changed since |
| 014-3 | Code is reapplied when the agent takes the run again, on any return to it, as a code version of the factory; it is not built or approved until the agent submits | Reapplying at each place that sends a run back; building it unasked |
| 014-4 | A file both changed is a conflict, marked around the lines that differ; lines are not merged automatically | A three-way line merge, which can join two changes into code neither side wrote |
| 014-5 | A change of the contract or migrations on `main` since the agent last designed pauses the run, also one made just before the approval | Reading `main` at the approval, which adds a call to GitHub to a person's decision |
| 014-6 | "Only add" allows `CREATE` of a table, index, sequence, type, view or schema, `ALTER TABLE ... ADD`, `ALTER TYPE ... ADD`, `COMMENT`, `GRANT` and `INSERT`; anything else is refused | A list of forbidden statements, which lets a new kind through |
| 014-7 | Binary files and files over 1 MiB stay in `main` untouched and are not part of the project | Storing them, which the factory's code versions cannot hold |
| 014-8 | Only products the factory published are changed; any other repository is a new product | Importing repositories, which DEC-024 excludes |
| 014-9 | Tested against a stand-in of GitHub's API; no real repository was read | Using an account, which these instructions do not cover |

## Trade-offs

Going on without asking finishes the milestones sooner; a choice the owner rejects later has to be
reworked, possibly after later milestones built on it.

## Anti-patterns

- Reading an entry as the owner's own decision before they have reviewed it.
- Using this record to cover an action outside its instruction, such as publishing or spending.

## Verification

Each PRD's implementation tests the behavior its entries describe. The owner accepted the
entries on 2026-12-26.
