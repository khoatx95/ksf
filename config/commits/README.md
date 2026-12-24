# Commit messages: Conventional Commits

`python3 scripts/check-commits.py <range>` checks the subject line of every non-merge
commit in a Git revision range against
[Conventional Commits 1.0.0](https://www.conventionalcommits.org/en/v1.0.0/), as
decided in [DEC-004](../../knowledge/decisions/DEC-004-standards-enforcement.md) Q4:

```text
type(optional scope)!: description
```

The allowed types are in [conventional-commits.json](conventional-commits.json):
`feat`, `fix`, `docs`, `refactor`, `test`, `build`, `ci`, `chore`, `perf`, `style` and
`revert`. The `!` marks a breaking change. A `BREAKING CHANGE:` footer is allowed but
not required.

Commits reachable from the recorded `baseline` predate the decision and are skipped;
history is not rewritten. Changing the baseline or the types needs a decision. The baseline must be
a commit that exists in every checkout: after the history was rewritten on 2026-12-24 it names the
root commit (see [DEC-012](../../knowledge/decisions/DEC-012-verification-warning-mode.md), third amendment).

```sh
python3 scripts/check-commits.py origin/main..HEAD          # a pull request's commits
python3 scripts/check-commits.py --push BEFORE AFTER --base origin/main
python3 scripts/check-commits.py --message .git/COMMIT_EDITMSG   # one message file
python3 scripts/test-commits.py
```

Locally, the `commit-msg` hook ([DEC-009](../../knowledge/decisions/DEC-009-local-verification-hooks.md))
checks each new message. It ignores comment lines, skips a merge in progress, and lets
`fixup!`, `squash!` and `amend!` subjects through. The range check in CI rejects them, so fold
them into a conforming commit before they reach `main`.

In CI (job `commits`, on every pushed branch), a pull request checks its own commits. A push checks
`BEFORE..AFTER`. A push that creates a branch, or whose `BEFORE` commit is no longer
present after a force push, checks the commits not on the base branch.

Limits:

- Only the subject line is checked. Whether the type matches the change is a review
  question.
- Release versions and release notes follow from commit types as described below.
- A failing commit is fixed by amending or rebasing before merge.

## Release versions

Each service has its own [Semantic Version](https://semver.org/spec/v2.0.0.html), raised from the
commits that change its directory
([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K23 Q3, STC-057):

| Commit | Release |
|---|---|
| `!` after the type, or a `BREAKING CHANGE:` footer | Major |
| `feat` | Minor |
| `fix`, `perf` | Patch |
| Any other type | None |

- The highest change since the last release decides the bump.
- A release is tagged `<service>-v<version>`, for example `orders-v1.4.0`.
- [Local delivery](../../deploy/local/README.md) computes the version with
  `scripts/release_version.py` and tags the release.

## Release notes

Release notes are generated from the same commits
([DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K27 Q1); nobody writes a
changelog by hand.

- The notes of a release list the commits that change the service since the previous release,
  grouped as Breaking changes, Features and Fixes. Other types do not appear, so the subject of a
  `feat`, `fix` or `perf` commit is written for the people who run the service.
- Delivery stores them in the annotated release tag: `git tag -n99 --list 'orders-v*'` or
  `git show orders-v0.2.0` shows them.
- `python3 scripts/changelog.py <service>` prints every release, newest first;
  `--notes <service>` previews the next release's notes; `--check <service>` checks that each
  release's version is the one its commits give (STD-DOC-08).
