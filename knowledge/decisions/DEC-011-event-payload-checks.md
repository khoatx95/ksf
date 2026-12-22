# DEC-011: Event payload validation and payload compatibility checks

## What

Decide how event payloads are checked against their JSON Schema, now that SFPM consumes events
(DEC-010):

- at runtime, whether the consumer validates each event's `data` against the schema in its AsyncAPI
  contract;
- in CI, whether a payload schema change that breaks the other side of a channel fails the
  compatibility gate.

- Status: decided
- Conflict / relationship IDs: [STC-034](../standards/13-standard-conflicts.md#how) (schema
  backward compatibility and unrestricted schema changes),
  [STC-008](../standards/13-standard-conflicts.md#how) (payload encoding, decided for SFPM's events
  by DEC-010 Q4)
- Opened: 2026-12-08
- Decided: 2026-12-08
- Decision maker: repository owner (user)
- Supersedes / superseded by: supersedes [DEC-003](DEC-003-architecture-fitness-functions.md) Q3
  in part (payload schema changes are no longer report-only)

## Why

- **Runtime validation (STD-MSG-03).** `WorkCompletedEvents` checks the event's fields in code:
  the required fields, no unknown fields, lengths, and the reference format. The AsyncAPI
  contract holds the same rules as JSON Schema. The two can drift apart: a change to the schema
  that the code does not follow goes unnoticed, because tests check only the examples and the
  fields the code knows. DEC-010 recorded that no approved dependency provides a JSON Schema
  validator.
- **Payload compatibility (STD-MSG-06).** `@asyncapi/diff` leaves every payload schema change
  unclassified: a removed property, a changed type, a new required field and an added optional
  property are all reported as `UNCLASSIFIED` and pass (DEC-003 Q3). DEC-010 Q4 relies on a new
  major topic version for a breaking payload change, but nothing detects that a change is
  breaking. With a future service publishing `sfpm.work-completed.v1`, a narrowed schema would
  send its events to the dead-letter topic only after deployment.
- Confirmed requirements: STD-MSG-03 (validate schema and serialized payloads), STD-MSG-06
  (reject incompatible changes under a pinned compatibility mode), DEC-010 Q4 (JSON Schema without
  a schema registry; a breaking change needs a new major version).
- Assumption: the next service's events will also use CloudEvents with JSON Schema in AsyncAPI
  3.0, so the same checks apply to it.

## Where

- `services/sfpm/src/main/java/com/kbi/sfpm/adapter/in/messaging` (runtime validation) and its
  tests.
- `scripts/check-api.sh`, `scripts/api-compatibility.py`, `tools/asyncapi-diff` and
  `scripts/test-api.py` (compatibility gate).
- `config/conftest/policy/dependencies.rego` (an approved group, if Q1 adds a validator).
- The standards registry entries STD-MSG-03 and STD-MSG-06, and the
  [verification follow-ups](../follow-ups/01-verification-follow-ups.md).
- Every AsyncAPI document under `services/*/api/`; today only `services/sfpm/api/asyncapi.yaml`.

## When

- Applies to every AsyncAPI 3.0 contract whose messages carry a payload schema in the AsyncAPI
  Schema format (a superset of JSON Schema draft-07), from the change that implements this
  decision on.
- Specifications: AsyncAPI 3.0.0, JSON Schema draft-07 as AsyncAPI's default schema format,
  CloudEvents 1.0 structured JSON mode.
- Requirement levels: STD-MSG-03 and STD-MSG-06 are enforced standards; this record decides how
  they are verified for payloads, not whether they apply.
- Revisit when a contract uses Avro or Protobuf, when a schema registry is introduced, or when a
  payload uses JSON Schema keywords the chosen check does not understand.

## How

### Recommendation and question

**Q1. Should the SFPM consumer validate each event's `data` against the JSON Schema in its AsyncAPI
contract at runtime, with `com.networknt:json-schema-validator` 3.x?**

- The build packages `api/asyncapi.yaml` into the service, and the consumer reads the payload
  schema from it at startup, so the contract is the only copy of the rules. An event that fails
  goes to the dead-letter topic without retries, as invalid events do today, with the validator's
  messages in the error header.
- The code keeps what JSON Schema cannot express, such as parsing the reference into a PRD, spec
  or milestone and checking that it names the event's project.
- `com.networknt:json-schema-validator` 3.x is Apache-2.0 licensed, targets Java 17+ and Jackson 3
  (`tools.jackson`), and supports draft-07. Its group `com.networknt` joins the approved groups
  (DEC-013 K23 Q2). It reads YAML through `jackson-dataformat-yaml`, so the contract needs no
  conversion.
- Alternative B: keep the hand-written checks and add a test that compares their verdicts with a
  validator, used only in tests, on the examples and on generated invalid payloads. There is no
  new runtime dependency, but the rules still exist twice, and the test catches only the cases it
  generates.
- Alternative C: keep today's checks and record the limitation.
- Recommendation: yes (option A).

**Q2. Should the API compatibility gate fail on payload schema changes that break the other side of
a channel, using a repository script with direction-aware rules?**

- Direction comes from the AsyncAPI operation. For a message the service receives, a change that
  accepts less (a new required field, a removed optional property under
  `additionalProperties: false`, a narrower type, a lower `maxLength`, a removed `enum` value) breaks
  publishers. For a message it sends, a change that produces more (a new property, a removed
  required field, a wider type, a new `enum` value) breaks consumers. A message used in both
  directions accepts neither.
- The script compares the keywords the contracts use: `type`, `required`, `properties`,
  `additionalProperties`, `enum`, `const`, `minLength`, `maxLength`, `minimum`, `maximum`, `items`
  and `format`. A changed `pattern`, or a change to any other keyword, is treated as breaking,
  because the script cannot prove it compatible.
- A breaking change fails like other breaking API changes: it needs a new major channel version
  (DEC-010 Q4), or a decided record approving that exact change in
  `config/spectral/breaking-changes.json`. Compatible changes pass and are listed.
- The script extends `scripts/api-compatibility.py`, has cases in `scripts/test-api.py`, and needs
  no new tool.
- Alternative B: `json-schema-diff` (npm, Atlassian), which compares the sets of values two
  draft-07 schemas accept. Its last release, 0.18.1, is from March 2024, and which keywords it
  supports, `pattern` included, is not verified here.
- Alternative C: a schema registry (Apicurio or Confluent) with a pinned compatibility mode. It
  gives checks that teams already know, but adds a component to run in every environment and
  contradicts DEC-010 Q4 (no schema registry), which it would supersede.
- Alternative D: `jsoncompat` (Rust, MIT). It is alpha software, supports only JSON Schema 2020-12,
  and its authors warn of missed incompatibilities and false positives.
- Recommendation: yes (option A).

Independent work: Q1 and Q2 do not depend on each other and can be implemented separately. The
V9 contract step for SFPM 0.8.1 does not depend on either.

### User decision

On 2026-12-08 the user answered "Yes for all" to the questions as asked here:

- Q1: yes. The SFPM consumer validates every event against the JSON Schema of its AsyncAPI
  contract with `com.networknt:json-schema-validator` 3.x (option A).
- Q2: yes. The API compatibility gate fails on payload schema changes that break the other side of
  a channel, with direction-aware rules in the repository (option A).

The user gave no further rationale. The same answer approved pushing the V9 contract step after its
delivery, which is not part of this decision.

### Implementation

- **Runtime validation (Q1):** `WorkCompletedSchema` reads
  `classpath:api/asyncapi.yaml#/components/schemas/WorkCompletedEvent` with
  `com.networknt:json-schema-validator` 3.0.9 as JSON Schema draft-07 and resolves its references at
  startup. The build copies `api/asyncapi.yaml` into the jar (`maven-resources-plugin`,
  `copy-resources`). `WorkCompletedEvents` validates every event first; the violations, at most
  five named, become the `InvalidEventException` message, which reaches the dead-letter header
  `kafka_dlt-exception-message`. The code keeps only what the schema cannot express: an ID or
  source that is blank or holds a control character. Draft-07 asserts `format`, so a malformed
  `time` is now refused. `com.networknt` joined the approved groups in
  `config/conftest/policy/dependencies.rego`.
- **Payload compatibility (Q2):** `tools/asyncapi-diff/payload.cjs` compares the payload of every
  message a channel carries in both documents, in the direction of the channel's operations, and
  `diff.cjs` adds its result to the comparison. `scripts/api-compatibility.py` fails on a
  breaking payload change (`payload BREAKING`), lists compatible ones, and no longer reports
  payload paths as unclassified. A missing bound shows as `none`. The standards registry gives
  STD-MSG-06 the verifier rule `payload-compatibility`, which `scripts/check-principles.py`
  recognizes while `payload.cjs` defines the comparison.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 A: runtime validator | One copy of the rules; every event checked against the contract | A new approved dependency group; validation on every event | STD-MSG-03 at runtime and in tests |
| Q1 B: validator in tests only | No new runtime dependency | Rules kept twice; only generated cases compared | STD-MSG-03 in tests only |
| Q1 C: keep code checks | No change | Drift between code and contract stays possible | STD-MSG-03 partly, as today |
| Q2 A: repository rules | No new tool; direction-aware; runs offline in CI | The rules need maintenance; unknown keywords fail until the script learns them | STD-MSG-06 for payloads |
| Q2 B: json-schema-diff | Compares accepted values, not keywords | Last released in March 2024; keyword coverage unverified; direction handled by the wrapper | STD-MSG-06 for payloads, within its coverage |
| Q2 C: schema registry | Known compatibility modes | Another component to run; supersedes DEC-010 Q4 | STD-MSG-06 at registration |
| Q2 D: jsoncompat | Purpose-built | Alpha; JSON Schema 2020-12 only, while AsyncAPI defaults to draft-07 | Unreliable as a gate |

## Anti-patterns

- Validating only in tests and calling the payload validated at runtime.
- Treating an unknown keyword change as compatible because the script did not recognize it.
- Checking compatibility in one direction for every channel, regardless of whether the service sends
  or receives the message.
- Approving a breaking payload change in `breaking-changes.json` instead of publishing a new major
  channel version when publishers already run against the old schema.

## Verification

Required:

- Q1: unit tests for the schema loaded from the packaged contract; `WorkEventsIT` sends an event
  that the schema rejects and finds it in the dead-letter topic with the validator's message; the
  dependency policy accepts `com.networknt`.
- Q2: `scripts/test-api.py` cases for each rule in both directions, an unknown keyword, a changed
  `pattern`, and an approved exception; `scripts/check-api.sh` against `origin/main`.
- The standards registry no longer lists payloads as unverified for STD-MSG-06, the follow-ups are
  regenerated, and `python3 scripts/check-standards-registry.py` passes.

Sources consulted for the options (2026-12-08): the
[json-schema-validator listing on Maven Central](https://central.sonatype.com/artifact/com.networknt/json-schema-validator),
[json-schema-diff on npm](https://www.npmjs.com/package/json-schema-diff) and
[jsoncompat](https://docs.rs/crate/jsoncompat/0.4.2).
