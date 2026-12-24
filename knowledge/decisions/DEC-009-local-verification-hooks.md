# DEC-009: Local verification in Git hooks instead of GitHub CI

## What

Decide how repository verification moves from GitHub Actions to local Git hooks, and whether
GitHub Actions stays as a backstop.

- Status: decided
- Conflict / relationship IDs:
  [STC-042](../standards/13-standard-conflicts.md#testing-and-deployment-constraints) (run every
  test on every commit, constrained by fast feedback);
  [PC-048](../principles/12-principle-conflicts.md) (production-like testing and fast feedback,
  decided for pull-request CI by [DEC-007](DEC-007-integration-tests.md) Q4)
- Opened: 2026-12-04
- Decided: 2026-12-04
- Decision maker: repository owner (user), in the session that asked for local verification hooks
- Supersedes / superseded by: blocking suspended by
  [DEC-012](DEC-012-verification-warning-mode.md) while `config/verification/mode.json` says
  `"warn"`; narrows the CI trigger of [DEC-007](DEC-007-integration-tests.md)
  Q4 and [DEC-004](DEC-004-standards-enforcement.md) to `main`. Amended 2026-12-24: the
  pre-commit hook is removed and CI runs on every pushed branch (see
  [the amendment](#amendment-2026-12-24-no-pre-commit-hook))

## Why

The user asked to run verification locally as a pre-commit hook instead of on GitHub.

Today, seven workflows in `.github/workflows/` run on every push and pull request. No Git hook
exists. The job durations for commit `fb85a60` on GitHub runners add up to about 17 minutes when
run one after another. The slowest are:

| Job | Duration |
|---|---|
| Test quality (JaCoCo and PIT) | 222 s |
| Integration evidence gate (Testcontainers, Failsafe) | 165 s |
| ArchUnit | 126 s |
| SonarQube preparation | 70 s |
| Policies, Semgrep, PMD, Maven Enforcer, style, API, Trivy | 36–54 s each |

The rest take 6–32 s each, mostly registry, docs, commit and secret checks.

Every check can run locally. The scripts download pinned scanners through `scripts/tools.py`.
Semgrep and Testcontainers need Docker.

Two repository rules depend on CI:

- The registries define `enforced` as "at least one check fails CI on a violation".
  `scripts/check-principles.py` fails when a gating check is not run by a workflow; the pattern,
  standards and architecture registry checks reuse that rule.
- DEC-007 Q4 decided that integration tests block in pull-request CI.

A hook is weaker than CI in three ways:

- `git commit --no-verify` skips it.
- Cloning does not install it.
- It depends on each machine's tools and Docker.

## Where

`.github/workflows/`, a new hook directory and installer under `scripts/`, the registry
validators (`scripts/check-principles.py` and the registry checks that reuse it), the
verification documents
([principles](../principles/13-principle-verification.md),
[standards](../standards/14-standards-verification.md),
[architecture](../architecture/05-architecture-verification.md)) and `AGENTS.md`.

## When

From the decision on, for the whole repository. Revisit when a second contributor or a release
pipeline needs verification that no local setting can skip.

## How

### Recommendation and questions

**Q1. Split the hooks by speed.**

- `pre-commit` runs the fast checks, chosen by the staged paths. A Markdown-only commit runs the
  docs and registry checks. A Java change adds style, PMD, Semgrep, policies, SQL, API and secrets.
- `commit-msg` checks Conventional Commits.
- `pre-push` runs the slow checks: integration evidence and SBOM, ArchUnit and Maven Enforcer,
  null safety, Trivy, test quality, and SonarQube preparation.

`scripts/install-hooks.sh` sets `core.hooksPath` once per clone.

The alternative runs everything in `pre-commit`, about 15 minutes or more per commit.
Recommendation: yes.

**Q2. Keep GitHub Actions only for `main`.** The workflows run on pull requests to `main` and on
pushes to `main`, not on pushes to `dev`. Daily work is verified by the hooks, and nothing
reaches `main` without a gate that cannot be skipped. `enforced` keeps its meaning, and DEC-007
stands with "pull requests to `main`".

The alternative deletes the workflows. That alternative needs four changes:

- `enforced` becomes "fails a local hook".
- The validators check hook wiring instead of workflow wiring.
- DEC-007 Q4 is superseded.
- A `--no-verify` commit can reach `main` unchecked.

Recommendation: yes.

The SonarQube job keeps failing on `main` until `SONAR_HOST_URL` and `SONAR_TOKEN` are set; the
hook runs `check-quality.py --prepare` when no connection is configured, as today.

### User decision

Answers given on 2026-12-04:

| Q | Answer | Decision |
|---|---|---|
| Q1 | Yes | `pre-commit` runs the fast checks chosen by the staged paths, `commit-msg` checks Conventional Commits, `pre-push` runs the slow checks |
| Q2 | Yes | The GitHub workflows run on pull requests to `main` and pushes to `main` only, not on pushes to `dev`. `enforced` keeps its meaning |

Revision, same day: the user then said "I want to run long verification in pre-commit turn and
nothing in push one". This revises the Q1 answer:

| Q | Answer | Decision |
|---|---|---|
| Q1 (revised) | All in `pre-commit` | `pre-commit` runs every check the staged paths select. The slow tier runs only after the fast tier passes. `commit-msg` checks Conventional Commits. No `pre-push` hook exists |

Consequences of the revision:

- A commit that changes a service waits for the build, the integration tests, ArchUnit, PIT and
  SonarQube preparation.
- The full-history secret scan and the pushed-range commit check no longer run locally. The
  staged scan and `commit-msg` cover each new commit, and CI on `main` runs both full checks.

Conditions:

- A missing tool or Docker fails the hook, as in CI.
- The SonarQube publishing job defaults to `main` (`SONAR_BRANCH`). Its old default, `dev`, would
  have skipped the job silently, because CI no longer runs on `dev`.
- The workflows also keep a manual trigger (`workflow_dispatch`) to run CI on any branch.

#### Shared service build (2026-12-05)

A commit that changed a service took about 25 minutes: the integration evidence, test quality and
SonarQube checks each built the service and ran its tests, because the ArchUnit build cleans it
in between. On 2026-12-05 the user answered **yes** to "Should the hook build and test each
service once?":

- When two or more of those checks are selected, the hook first builds each service once. That
  is the service's architecture build (`clean process-classes`), then its test-quality build
  (`verify` and PIT), which covers the other checks' build commands.
- The checks receive the build's stamp in `KBI_PREBUILT_SERVICES`
  (`scripts/prebuilt_services.py`). They skip their own build, and every report or class file
  they read must be newer than the build's start. A missing or older one fails the check.
- A failed service build skips the slow checks, as a failed fast tier does.
- The hook's PMD and ArchUnit checks write their reports under `build/reports/hooks`, and the hook
  records their exit codes for the run (`KBI_HOOK_RESULTS`). The SonarQube check copies those
  reports and uses the recorded exit codes instead of running PMD and ArchUnit again, when the
  reports were written during this run (asked as Q2 on 2026-12-05, answered yes).
- CI does not set these variables, so every check there still builds and runs itself.

#### Reuse of a passing run (2026-12-05)

Verifying a finished change and then committing it ran the same checks twice on the same
content, about 20 minutes each time. On 2026-12-05 the user answered **yes** to "Should the hook
skip checks that already passed for exactly the same content?":

- A `pre-commit` run in which every check passed records a fingerprint in `build/reports/hooks/last-pass.json`: the
  staged tree (`git write-tree`), the names of the checks it ran, and whether SonarQube ran in
  full or only prepared.
- A run is recorded, and a record reused, only when the working tree equals the staged tree and
  has no untracked files, because the checks read the working tree. A run whose content changed
  while it ran is not recorded.
- A later run with the same fingerprint within six hours prints "Already verified" and skips the
  checks. A different tree, an unstaged or untracked file, other checks, another SonarQube mode,
  an older record, or a failed run means a full run. So does a run with a warning (DEC-012):
  until 2026-12-23 such a run was recorded too, although its checks had failed or not run.
- The six-hour limit bounds what the fingerprint cannot see: tool, image and server changes.
- CI is unchanged and always runs every check.

#### Disk and time limits (2026-12-23)

On 2026-12-23 the disk filled during the deployed tests. Docker stopped answering, and
`docker compose down` waited for more than five hours without output. The user asked to stop the
run and to "prevent it from happening in the future". `scripts/resource_guard.py` now applies:

- A check that needs Docker starts only with 5 GB free (`KBI_MIN_FREE_GB`) and a Docker that
  answers within 20 seconds. `scripts/test-deployed.py` requires the same when run directly.
- A running Docker check is stopped when less than 1 GB is free.
- The hook stops any check after one hour (`KBI_CHECK_TIMEOUT`, seconds), with every process the
  check started. A Docker command of `scripts/deliver-local.py` and of the deployed tests' stack
  has 30 minutes.
- The deployed tests remove a throwaway stack that an interrupted run left behind.

A check that is not run or is stopped has failed, so it is a warning in warning mode (DEC-012) and
never a pass. The numbers are defaults chosen with this change, not measured limits.

### Amendment (2026-12-24): no pre-commit hook

On 2026-12-24 the user said "Do not run pre commit on local any more, instead run it on github
as well". This replaces the revised Q1 answer and the Q2 answer:

- `scripts/hooks/pre-commit` is removed. No check runs before a commit or on push, and agents do
  not run the pre-commit verification locally.
- The eight workflows run on every pushed branch, besides pull requests to `main` and
  `workflow_dispatch`. Tag pushes run nothing.
- To keep what the hook checked: the SonarQube job runs on every pushed branch unless the
  `SONAR_BRANCH` variable names one; the PRD immutability check compares a push with the commit
  before it; the SQL job fetches the release tags.

Kept, as choices of this change and not of the user's words: the `commit-msg` hook, which is not
a pre-commit check; `scripts/verify-local.py` for runs by hand; and the targeted checks
`AGENTS.md` asks an agent to run for the files it changes. The shared build, reuse of a passing
run and the disk and time limits above now apply only to runs by hand.

Consequences:

- A finding is reported after the push. A committed secret is already on GitHub when the scan
  sees it; rotate it.
- GitHub runs all eight workflows on each push, which uses more runner minutes.
- A check needs its secrets on GitHub: SonarQube needs `SONAR_HOST_URL` and `SONAR_TOKEN`; a
  local Keychain token is not used there.

## Trade-offs

As decided on 2026-12-04 (the amendment of 2026-12-24 gives up the local feedback): hooks give feedback before a push and save GitHub runner time. They can be skipped, are not
installed by cloning, and slow down each commit; with every check in `pre-commit`, a service
change takes many minutes to commit. CI on `main` keeps one gate that cannot
be skipped, but feedback for `dev` comes only from the hooks.

## Anti-patterns

- A pre-commit hook so slow that people commit with `--no-verify` by habit.
- Calling a check `enforced` when only a skippable hook runs it.
- Hooks that pass when Docker or a scanner is missing; a missing tool fails the hook, as in CI.

## Verification

Since the amendment of 2026-12-24, `scripts/test-hooks.py` checks that only the `commit-msg` hook
exists, that every workflow runs on every pushed branch, and that CI and the runner run the same
checks. The points and evidence below record the decision of 2026-12-04.

After implementation:

- The hook self-test shows that a staged violation fails `pre-commit` and that a bad commit
  message fails `commit-msg`.
- `pre-commit` runs the slow checks after the fast ones pass, and no `pre-push` hook exists.
- The registry checks pass with the chosen meaning of `enforced`, and `scripts/check-docs.py`
  passes.

Evidence recorded on 2026-12-04, run locally:

- `scripts/hooks/` holds `pre-commit` and `commit-msg`, which call `scripts/verify-local.py`.
  The `pre-push` hook of the first answer was removed by the revision. `scripts/install-hooks.sh` sets `core.hooksPath`.
- The seven workflows run on pull requests and pushes to `main`, and on `workflow_dispatch`.
- `python3 scripts/test-hooks.py` passes, and the `commits` CI job runs it. It covers:
  - parity: every check and self-test that a workflow runs is in `pre-commit`;
  - path selection, failure reporting, and removal of Git's hook environment;
  - the fast and slow tiers: a failing fast check skips the slow ones;
  - `commit-msg`, the absence of a push hook, and the installer.
- `python3 scripts/test-commits.py` covers the new `--message` mode, and
  `python3 scripts/test-secrets.py` covers `check-secrets.sh --staged`.
- Before the revision, the fast tier (`pre-commit --all`) passed all 27 checks in 42 minutes on
  a heavily loaded machine (load average about 28). The checks alone took about 4.5 minutes,
  Semgrep in Docker 153 s of them. The self-tests took the rest, for example 1116 s for
  `test-policies.py`. A self-test runs only when its own script or configuration changes.
- The slow tier has not yet run through the hook. The same scripts passed for DEC-014.
- The registry, docs and follow-up checks pass. `STD-DEP-08` lists `pre-commit` and `commit-msg`
  as non-gating `git-hooks` verifiers.
