# DEC-015: Keeping digest-pinned base images up to date

## What

Decide how the repository learns of, and proposes, new digests for the base images that service
Dockerfiles pin.

- Status: decided
- Conflict / relationship IDs: [PC-062](../principles/12-principle-conflicts.md) (reproducible
  builds against timely security patching)
- Opened: 2026-12-17
- Decided: 2026-12-17
- Decision maker: repository owner (user)
- Supersedes / superseded by: none; complements
  [DEC-013](DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K24 Q1 and K34 Q1

## Why

K24 Q1 pins every base image by digest, so a build always uses the same image. A service
Dockerfile pins, for example, `eclipse-temurin:21-jdk-noble` (build stage) and
`gcr.io/distroless/cc-debian13:nonroot` (runtime). When those tags get security fixes, nothing in
the repository notices: the pinned digests stay old until someone updates them by hand, and the
image vulnerability gate (DEC-008) fails only once a fixable CRITICAL or HIGH finding appears.

## Where

The repository's GitHub configuration (`.github/`), the Dockerfiles under `services/`, and the
pull requests to `dev`.

## When

Now, for every service Dockerfile. Revisit if the repository leaves GitHub.

## How

### Recommendation and question

**Q1. Which tool proposes base-image updates?**

- **A: Dependabot, Docker only (recommended).** `.github/dependabot.yml` checks each service's
  Dockerfile weekly and opens a pull request to `dev` that replaces the digest (and the tag, for a
  newer patch release). The pull request runs the usual checks, including the image gate. It is
  part of GitHub, so there is nothing to install or host.
- **B: Dependabot for Docker, Maven and GitHub Actions.** As A, plus pull requests for Maven
  dependencies and workflow actions. More pull requests to review; it covers library fixes too.
- **C: Renovate.** More control (grouping, schedules, automerge rules), but it needs the Renovate
  GitHub App installed on the account, or a self-hosted runner.
- **D: a repository script and scheduled workflow** that resolves the current digest of each
  pinned tag and opens a pull request. No third-party tool, but code to write and maintain.

Recommendation: **A**. It closes exactly this gap with no installation and keeps the digest pins
that K24 requires. Maven and Actions updates can be added later by the same file if wanted.

### User decision

On 2026-12-17 the user **deferred** the choice: no tool is adopted now. Base-image digests are
updated by hand, and the image vulnerability gate (DEC-008) remains the signal that an update is
needed.

Scope: every service Dockerfile. Revisit before a service is deployed beyond the local machine,
or when the image gate first fails on a fixable finding in a base image.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| A (recommended) | Built into GitHub; keeps digest pins; small scope | GitHub only; base images only | K24 Q1, K34 Q1 |
| B | Also proposes library and action fixes | More pull requests | K24 Q1, K34 Q1 |
| C | Richest configuration | App installation or hosting | K24 Q1, K34 Q1 |
| D | No third-party tool | Code to maintain; reinvents A | K24 Q1, K34 Q1 |

## Anti-patterns

- Replacing digest pins with floating tags so images update by themselves.
- Merging an update pull request without its checks, especially the image gate.
- Pointing update pull requests at `main` instead of `dev`.

## Verification

- While deferred, nothing changes; the follow-up stays listed in the
  [verification follow-ups](../follow-ups/01-verification-follow-ups.md#open-follow-up-decisions).
- When adopted with A or B: `.github/dependabot.yml` lists each service directory with a Dockerfile; GitHub's
  Dependabot page for the repository shows the configuration as valid after it is pushed.
- `python3 scripts/check-docs.py` passes.
