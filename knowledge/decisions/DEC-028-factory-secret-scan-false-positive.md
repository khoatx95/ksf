# DEC-028: Secret scan finding on the GitHub stand-in of the factory's tests

## What

Decide what to do about one Gitleaks finding that is a false positive and fails CI.

- Status: pending
- Conflict / relationship IDs: none
- Opened: 2026-12-25
- Decided: pending
- Decision maker: pending
- Supersedes / superseded by: none

## Why

Gitleaks rule `private-key` reports the test support class `GitHubStandIn`, which writes a PEM
header, the Base64 of a key pair **generated when the test starts**, and a PEM footer. The file holds
no key: the finding is the text of the header and footer with code between them.

The scan reads the whole history, so the commit that added the lines keeps failing the
`secrets` job of Principle verification until the finding is accepted or the commit leaves the
history. Rotating is not needed: nothing secret was committed.

## Where

- Commit `ab4d0f6e687fdddf1871a2e166f261a7d8abf494` (PRD-012) on branch
  `claude/intelligent-cerf-oks480`.
- `services/factory/src/test/java/com/kbi/factory/support/GitHubStandIn.java`, line 95.
- [config/gitleaks](../../config/gitleaks/README.md): an approved exception is one fingerprint in
  `.gitleaksignore` with a decided record.

## When

The decision covers this one fingerprint only. It does not allow a real key in a test, and it is
void if the lines it names are found to hold one.

## How

### Recommendation and question

- **A (recommended): accept the single fingerprint** by adding it to
  `config/gitleaks/.gitleaksignore`:
  `ab4d0f6e687fdddf1871a2e166f261a7d8abf494:services/factory/src/test/java/com/kbi/factory/support/GitHubStandIn.java:private-key:95`
- **B: rewrite the branch's history** so that the header is assembled from parts, and force-push
  `claude/intelligent-cerf-oks480`. No exception, but published commits are replaced.
- **C: leave it failing** until the branch is merged another way.

Question for the owner: A, B or C?

The rest of the work does not depend on the answer.

### User decision

Pending. The owner's instruction to take the recommended option covers choices of design and scope;
this is an exception to a security check, so it is asked for, as for
[DEC-027](DEC-027-factory-csrf-finding.md).

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| A: accept the fingerprint | The documented way; history stays | An exception to keep | No secret in history; the gate passes |
| B: rewrite history | No exception | Force-push; anyone who fetched the branch has other commits | The gate passes |
| C: leave failing | Nothing changes | A red check hides a later real finding | Unmet: the secret gate |

## Anti-patterns

Allowlisting the file, the rule or the test directory, or adding the fingerprint without this record
being decided.

## Verification

After A or B, `./scripts/check-secrets.sh` reports no finding, and `python3 scripts/test-secrets.py`
still passes.
