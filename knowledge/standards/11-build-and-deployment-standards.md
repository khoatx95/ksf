# 11. Build and deployment standards

## What

Build and deployment standards define artifact identity, delivery conventions, and release controls.

Source: [Spring Boot Standards — shared conversation](https://chatgpt.com/s/t_6b0e27686b7c8191b435c733e157ca99).

## Why

They address irreproducible builds, ambiguous versions, supply-chain gaps, and unsafe deployment or rollback behavior.

## Where

Apply them in version control, build pipelines, image and artifact registries, infrastructure definitions, and deployment controllers.

## When

Use them for build and release workflows covered by the selected deployment profile.

Applicability, enforcement levels, and tool choices follow the
[standards catalog guidance](README.md); this list does not select every tool or
make every convention mandatory for every service.

## How

| Standard | Purpose |
|---|---|
| Semantic Versioning (SemVer) | Predictable software versioning |
| Conventional Commits | Consistent commit messages |
| OCI specifications | Standardized container images |
| Infrastructure as Code | Reproducible infrastructure |
| GitOps conventions | Declarative deployment management |
| SPDX / CycloneDX | Software bill of materials |
| SLSA | Software supply chain security |
| CI/CD quality gates | Prevent defective releases |
| Artifact naming conventions | Consistent artifact identification |
| Rollback conventions | Recover from failed deployments |

Common tools: Maven, Gradle, Docker, Kubernetes, Helm, Argo CD, GitHub Actions.

## Trade-offs

Repeatable artifacts and gates improve traceability; approvals, scanning, and compatibility windows add release and maintenance work.

Related: [standards conflicts and decision questions](13-standard-conflicts.md).

## Anti-patterns

Rebuilding each environment's artifact, allowing automated deployment to bypass required authorization, and assuming application rollback reverses a data migration.

## Verification

Verify artifact identity and provenance evidence, applicable quality gates, rollout compatibility, and a recovery path valid for the deployed schema.
