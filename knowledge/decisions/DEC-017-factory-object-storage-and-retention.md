# DEC-017: Object storage and artifact retention of the factory

## What

Two choices that [PRD-002](../../docs/prd/PRD-002-versioned-specs-and-storage.md) needs before it
can be built: the object storage product with its client library, and how long build logs and
superseded code artifacts are kept.

- Status: decided
- Conflict / relationship IDs: none (a product choice and retention limits)
- Opened: 2026-12-22
- Decided: 2026-12-22
- Decision maker: repository owner (user), who asked the agent to answer the open questions
- Supersedes / superseded by: none

## Why

- FR-003 stores artifacts in object storage, and every direct dependency needs an approved Maven
  group ([DEC-013](DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K23 Q2).
- MinIO, the common choice for local S3 storage, no longer publishes a maintained community
  edition: its repository was archived in 2026.
- Without a retention period, build logs and replaced code grow without limit. K11 Q13f keeps audit
  events for 1 year and says nothing about artifacts.

## Where

`services/factory`, its local deployment (`deploy/local/compose.yaml`), its backups and its tests.
Later milestones store build logs (PRD-009) and code (PRD-008) through the same service.

## When

From PRD-002. Revisit the hosted store when a hosted environment exists (DEC-013 K28 Q3), and the
retention periods when a legal or customer obligation is known.

## How

### Recommendation and question

**Q1. Which object storage product, locally and in a hosted environment?**

- A (recommended): SeaweedFS (Apache 2.0) locally; the service uses only the S3 API through the AWS
  SDK for Java v2; a hosted environment uses a managed S3-compatible service.
- B: Garage (AGPL-3.0) locally, with the same client.
- C: RustFS (Apache 2.0) locally, with the same client.

**Q2. How long are build logs and superseded code artifacts kept?**

- A (recommended): 90 days; 365 days for a superseded code artifact that an approval names.
- B: 365 days for everything, the period of audit events.
- C: keep everything.

### User decision

On 2026-12-22 the user instructed: "Answer open questions in prd 002 then approve it". The agent
chose the recommended options under that instruction:

- **Q1: A.** SeaweedFS locally, pinned by digest at version 4.34 or later (earlier versions have a
  path traversal in the S3 gateway, CVE-2026-55874). The client is `software.amazon.awssdk:s3`;
  its group `software.amazon.awssdk` is approved and is added to
  `config/conftest/policy/dependencies.rego` with the first use. The hosted vendor is chosen with
  the hosting provider and set by configuration.
- **Q2: A.** The content of a build log expires 90 days after it is stored. The content of a
  superseded code artifact expires 90 days after it is superseded, or 365 days when an approval
  names it. Input versions and current artifacts do not expire. Metadata and SHA-256 digests are
  kept after the content is deleted.

Conditions:

- The object store is on an internal network that only `factory` joins, with credentials held in
  the macOS Keychain, as for its database (DEC-013 K9).
- Each expiring kind has a fixed-clock purge test (DEC-013 K28 Q2).

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 A SeaweedFS | Permissive license; long production record; the S3 API keeps the hosted vendor open | One more container and volume to run and back up | FR-003, FR-005 |
| Q1 B Garage | Small and simple to operate | AGPL-3.0, a strong copyleft license | FR-003, FR-005 |
| Q1 C RustFS | Permissive license; close to MinIO | Version 1.0 is only months old | FR-003, FR-005 |
| Q2 A 90 and 365 days | Bounds growth; approved content lasts as long as its audit events | A purge job to build and test; expired content cannot be read again | PRD-002 FR-006, NFR-003 |
| Q2 B 365 days | One period | Much more storage for logs nobody reads | PRD-002 FR-006 |
| Q2 C Keep everything | No purge job | Storage and backups grow without limit | No retention limit |

## Anti-patterns

- Using a SeaweedFS-only API in the service, which would tie the hosted environment to it.
- Deleting an input version, a current artifact or the metadata of an expired artifact.
- Treating the hosted vendor as chosen: only the S3 API is.

## Verification

PRD-002 records the choices and adds FR-006, NFR-003 and AC-005 for retention. Its implementation
in `services/factory` follows them:

- SeaweedFS 4.59, pinned by digest, as `factory-store` in `deploy/local/compose.yaml`, on the
  internal network `factory-objects`, which only `factory` also joins; the client is the AWS SDK for
  Java, and `software.amazon.awssdk` is in `config/conftest/policy/dependencies.rego`.
- The credentials are Keychain items that `scripts/deliver-local.py` creates.
- `ArtifactPurgeIT` moves a fixed clock past each expiry: build logs, superseded code and approved
  code are deleted, inputs and current code are kept.
