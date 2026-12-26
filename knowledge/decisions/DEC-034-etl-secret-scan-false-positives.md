# DEC-034: Secret scan findings on the event tests of the ETL service

## What

Decide what to do about three Gitleaks findings that are false positives and fail CI.

- Status: pending
- Conflict / relationship IDs: none
- Opened: 2026-12-26
- Decided: not yet
- Decision maker: repository owner
- Supersedes / superseded by: none; the same question as
  [DEC-028](DEC-028-factory-secret-scan-false-positive.md), for other lines

## Why

Gitleaks reports three lines of the tests of PRD-018. None holds a secret:

- Two lines hold the example key that the Standard Webhooks specification publishes. The tests sign with
  it, and compare one signature with the one that the specification prints.
- One line writes a PEM header, the Base64 of a key that the build generates for the tests, and a PEM
  footer. The file holds no key.

The scan reads the whole history, so the `secrets` job of Principle verification fails until the findings
are accepted or the commit leaves the history. The findings appeared only after the push, because the scan
reads commits and not the working tree. Nothing has to be rotated.

[DEC-033](DEC-033-etl-implementation-choices.md) does not cover this: it lets Claude choose design and
scope, not accept findings of a security gate.

## Where

- Commit `dc6e731f3c547717bb556a90179ac68793e8654d` (PRD-018) on branch `claude/intelligent-cerf-oks480`.
- `HmacSignaturesTest.java` line 12, `EventTest.java` line 31 and `StubSource.java` line 150, all below
  `services/etl/src/test/java/com/kbi/etl/`.

## When

The decision would cover these three fingerprints only. It would not allow a real key in a test.

## How

### Recommendation and question

- **A (recommended): accept the three fingerprints** by adding them to
  `config/gitleaks/.gitleaksignore`:
  - `dc6e731f3c547717bb556a90179ac68793e8654d:services/etl/src/test/java/com/kbi/etl/adapter/out/crypto/HmacSignaturesTest.java:generic-api-key:12`
  - `dc6e731f3c547717bb556a90179ac68793e8654d:services/etl/src/test/java/com/kbi/etl/support/EventTest.java:generic-api-key:31`
  - `dc6e731f3c547717bb556a90179ac68793e8654d:services/etl/src/test/java/com/kbi/etl/support/StubSource.java:private-key:150`
- **B: rewrite the branch's history** so that the lines are written another way, and force-push
  `claude/intelligent-cerf-oks480`. No exception, but published commits are replaced.
- **C: leave it failing** until the branch is merged another way.

Question for the owner: A, B or C?

The other PRDs do not depend on the answer. Until then the check stays red and no exception is in force.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| A: accept the fingerprints | The documented way; history stays | Three exceptions to keep | No secret in history; the gate passes |
| B: rewrite history | No exception | Force-push; anyone who fetched the branch has other commits | The gate passes |
| C: leave failing | Nothing changes | A red check hides a later real finding | Unmet: the secret gate |

## Anti-patterns

Allowlisting a file, a rule or the test directory, or adding the fingerprints before this record is decided.

## Verification

After A or B, `./scripts/check-secrets.sh` reports no finding, and `python3 scripts/test-secrets.py` still
passes. Until then it reports these three and no other.
