# DEC-025: Choices made while implementing PRD-003 to PRD-014, for review

## What

The choices that the PRDs and their decisions leave open and that Claude made while implementing
them. The owner asked for the recommended option to be taken and recorded for review afterwards, so
each entry is in force until the owner changes it.

- Status: decided
- Conflict / relationship IDs: none unless an entry names one
- Opened: 2026-12-22
- Decided: 2026-12-22; entries from PRD-006 on: 2026-12-24 and later
- Decision maker: Claude, under the repository owner's instruction of 2026-12-22 below; **awaiting the
  owner's review**
- Supersedes / superseded by: none

## Why

The repository asks for the owner's decision before an unresolved choice is implemented. The owner
instructed on 2026-12-22: "Implement for all prds. Once each prd implementation is done, commit and
push. Go ahead with your suggestions then record for my review afterward".

For PRD-006 to PRD-014 the owner instructed on 2026-12-24: "Implement turn by turn for prd 006-014.
Commit and push once each prd is done. Go ahead with your suggestion and record decisions along the
way".

Both instructions cover choices of design and scope. They do not cover spending, publishing outside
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

## Trade-offs

Going on without asking finishes the milestones sooner; a choice the owner rejects later has to be
reworked, possibly after later milestones built on it.

## Anti-patterns

- Reading an entry as the owner's own decision before they have reviewed it.
- Using this record to cover an action outside its instruction, such as publishing or spending.

## Verification

Each PRD's implementation tests the behavior its entries describe. The owner reviews the entries.
