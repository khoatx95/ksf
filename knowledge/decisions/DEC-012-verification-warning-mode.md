# DEC-012: Verification in warning mode

## What

Decide how the repository's verification layers report findings when the user asks for warnings
instead of failures: which checks stop blocking, where their findings are recorded, how the
registries describe it, and when the exception ends.

- Status: decided
- Conflict / relationship IDs: none in the catalogs; it is an exception to the root workflow
  ("do not silently bypass standards, relax checks, suppress findings") and to
  [DEC-009](DEC-009-local-verification-hooks.md) (hooks that block a commit) and the gates of
  [DEC-001](DEC-001-principle-verification-tooling.md),
  [DEC-002](DEC-002-vulnerability-and-api-compatibility-gates.md),
  [DEC-004](DEC-004-standards-enforcement.md) and [DEC-008](DEC-008-security-quality-gates.md)
- Opened: 2026-12-10
- Decided: 2026-12-10
- Decision maker: repository owner (user)
- Supersedes / superseded by: suspends, without deleting, the blocking behavior of the records
  above while `config/verification/mode.json` says `"warn"`. Amended 2026-12-16: the Q2 answer is
  reversed; no history of results is kept (see [Amendment](#amendment-2026-12-16-no-history)). Amended
  2026-12-23: a run with a warning is not reused (see
  [the second amendment](#amendment-2026-12-23-no-reuse-of-a-warning-run)). Amended 2026-12-24: the
  switch is back at `"block"`, which ends the exception (see
  [the third amendment](#amendment-2026-12-24-back-to-block-mode))

## Why

On 2026-12-10 the user asked to "switch all verification layers to warning mode instead of
forbidden and record warnings to files for history". Today every layer blocks:

- the Git hooks run `scripts/verify-local.py`, which fails a commit when any selected check fails
  (DEC-009);
- the eight CI workflows fail a pull request or a push to `main` on any failed step;
- delivery (`scripts/deliver-local.py`) refuses an image whose checks or deployed tests fail.

Findings exist today only in `build/reports/` and the hook logs of the last run; there is no
history across runs.

## Where

`scripts/verify-local.py` and `scripts/hooks/`, `.github/workflows/`, `scripts/deliver-local.py`,
the registries' description of gates, and a new history location.

## When

From the decision until its review trigger (Q4).

## How

### Recommendation and questions

- **Q1. Every layer warns, except the secret scan.** The hooks, CI and delivery run every check as
  today, but a failed check is a warning: the commit, workflow or delivery goes on. The staged
  secret scan (gitleaks) stays blocking, because a committed secret is published with the next
  push and cannot be taken back. A check that cannot run at all (a tool error) is a warning too.
  Recommended: yes. No: the secret scan warns as well.
- **Q2. A history file per run, kept in Git.** Each verification run appends one JSON line per
  check (time, commit or staged tree, layer, check, result, exit code, report paths and the first
  lines of its findings) to `verification/history/<YYYY-MM>.jsonl`, committed with the change it
  verified; CI uploads its lines as a workflow artifact. Recommended: yes. No: keep the history
  only locally in `build/verification-history/` (ignored by Git) and in CI artifacts.
- **Q3. One switch, registries unchanged.** A single setting, `config/verification/mode.json`
  (`"mode": "warn"`), makes the runners treat failures as warnings; the check scripts themselves
  still exit non-zero when run directly. Registry entries keep their states (`enforced` means the
  check runs and is evaluated), and this record states that their gates only warn while the switch
  is on. Recommended: yes. No: move every `enforced` entry to `report-only` in all registries.
- **Q4. Review trigger.** The switch goes back to `"block"` before the first merge to `main`, or
  after 30 days (2027-01-09), whichever comes first, unless a later decision extends it.
  Recommended: yes. No: warning mode stays until revoked.

### User decision

On 2026-12-10 the user answered:

- Q1: no — every layer warns, the staged secret scan included; nothing blocks.
- Q2: yes — a committed history file per month.
- Q3: yes — one switch; registries unchanged.
- Q4: no — warning mode stays until a later decision revokes it.

The user gave no further rationale. Consequences the user accepted with these answers: a secret
found by gitleaks no longer stops a commit or a push, and nothing ends the exception by itself.
Agents still must not commit secrets, and must report every recorded warning in their handoff;
a warning is not a passed check.

### Implementation

- `config/verification/mode.json` holds the mode (`"warn"`); `scripts/verification_history.py`
  reads it, writes the history and wraps CI steps. Without the file, the runners block.
- `scripts/verify-local.py` (pre-commit and commit-msg hooks): in warning mode every selected
  check runs, slow tier included, and the hook exits 0; every result is appended to
  `verification/history/<YYYY-MM>.jsonl`, which pre-commit stages. The history is excluded from the
  fingerprint of the verified content, so a run in warning mode is reused like a passing one.
- The eight CI workflows run each check through `verification_history.py run`, which records it
  and exits 0 in warning mode with a warning annotation; the SonarQube action continues on error
  in warning mode and its outcome is recorded; every job uploads its history as an artifact.
- `scripts/deliver-local.py`: a failed image check, deployed tests, signature or attestation check
  is recorded and delivery goes on in warning mode; an unhealthy deployment is still rolled back.
  Its clean-tree check ignores the history.
- Registries are unchanged (Q3); [config/verification](../../config/verification/README.md)
  documents the mode and the history format.

### Amendment (2026-12-16): no history

On 2026-12-16 the user said "No need verification history anymore". That reverses the Q2 answer;
Q1, Q3 and Q4 stand. Warning mode stays as decided; only the record of results is removed:

- `verification/history/` and its monthly files are deleted.
- `scripts/verification_history.py` became `scripts/verification_mode.py`: it reads the mode,
  judges a result and wraps CI steps (`run --name`, `record --name`, `mode`), and writes nothing.
  Its self-test is `scripts/test-verification-mode.py`.
- `scripts/verify-local.py` no longer writes or stages a history; the fingerprint of a run is the
  staged tree again, plus the mode.
- The CI workflows no longer upload a `verification-history-<job>` artifact.
- `scripts/deliver-local.py` reports a warning in its output only, and its clean-tree check
  covers the whole working tree again.

A warning now appears only in the hook's output, as a GitHub Actions annotation, and in the
delivery output. Agents still report every warning in their handoff.

### Amendment (2026-12-23): no reuse of a warning run

A full run on 2026-12-23 did not start four Docker checks because the disk was full. Warning mode
exited 0, so the run was recorded, and a commit of the same content would have printed "Already
verified" and skipped them. That contradicts
[DEC-009](DEC-009-local-verification-hooks.md): a check that is not run is never a pass.

Asked "do you want me to fix that recording problem", with the proposal that only a clean run is
recorded, the user answered **yes** on 2026-12-23. This replaces the statement under
[Implementation](#implementation) that a run in warning mode is reused like a passing one:
`scripts/verify-local.py` records a run only when every check ran and passed. A run with a warning
still exits 0, so warning mode blocks nothing (Q1 stands); the commit hook repeats the checks.

### Amendment (2026-12-24): back to block mode

On 2026-12-24 the user asked to "fix the shallow checkout and switch the repo to block mode". This
revokes the Q1 and Q4 answers: the exception ends and every layer blocks again, the secret scan
included. [config/verification/mode.json](../../config/verification/mode.json) says `"block"`; no
script changed, because the runners already read the switch.

The "shallow checkout" was the CI job `commits` of the last push, which warned
`ERROR: baseline commit 1e9f9cd… is not in the repository; fetch the full history` although it
checks out with `fetch-depth: 0`. The commit is not in the repository or on the remote: the history was
rewritten, so no fetch can bring it back. `baseline` in
[conventional-commits.json](../../config/commits/conventional-commits.json) now names the root commit
`120fd89` ("Initial commit"), the only commit that does not follow Conventional Commits. This changes
the baseline under [DEC-004](DEC-004-standards-enforcement.md) Q4 and only moves it onto the rewritten
history: the 11 later commits conform, and `scripts/check-commits.py` passes on `origin/main..HEAD`.

Consequences the user accepted by asking: a failed check now fails the commit-msg hook, the workflow
and the delivery. Known failures that warned until now, and fail from this change on: the SonarQube
job has no connection (`SONAR_TOKEN`, `SONAR_HOST_URL`; SonarCloud also refuses the private project),
and a check that cannot run, such as a Docker check on a full disk, is a failure again. Fixing these is
separate work.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 Yes | Work is never blocked; findings stay visible | Broken builds, failing tests, vulnerabilities and breaking API changes can be committed, pushed and delivered | Root workflow and DEC-009 suspended except for secrets |
| Q1 No | Nothing blocks at all | A secret can be committed and pushed | Also the secret gate (SEC-14) suspended |
| Q2 Yes | Durable, reviewable history next to the code | Every commit also changes a history file; merges may conflict on it | History of findings |
| Q2 No | No noise in commits | The history is lost with the working tree; CI artifacts expire | Local history only |
| Q3 Yes | One place to switch back; registries stay truthful about what runs | Registries say `enforced` while the gate warns; this record explains it | Registry semantics kept |
| Q3 No | Registries show the warning state | Hundreds of entries change and must change back | Same |
| Q4 Yes | The exception ends by itself | Findings collected meanwhile must be fixed before blocking resumes | A review trigger, as the root workflow requires |
| Q4 No | No deadline | The exception can become permanent unnoticed | No review trigger |

## Anti-patterns

- Treating a warning as a passed check in a handoff.
- Turning warnings off instead of fixing them before blocking resumes.
- Committing a secret because the gate would only warn.

## Verification

- After implementation: `scripts/test-hooks.py` shows a failed check reported as a warning and the
  commit allowed (and a secret still refused under Q1 yes); after the amendment, it and
  `scripts/test-verification-mode.py` show that no history is written; `python3 scripts/check-docs.py`
  passes.
