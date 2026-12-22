# DEC-010: OPEN and DONE for PRDs, specs and milestones, completed by Kafka events in SFPM

## What

Decide how SFPM implements the user's request of 2026-12-07:

- PRDs, specs and milestones share the same two statuses, `OPEN` and `DONE`;
- creating a requirement also creates its PRD and its spec;
- PRDs, specs and milestones move to `DONE` only through a Kafka event, never directly.

The request brings SFPM's first event consumer, Kafka, into the factory.

- Status: decided
- Conflict / relationship IDs: [STC-008](../standards/13-standard-conflicts.md#how) (payload
  encoding), [PAT-013](../patterns/12-pattern-conflicts.md#conflicting-objectives),
  [PAT-020](../patterns/12-pattern-conflicts.md#conflicting-objectives) and
  [PAT-041](../patterns/12-pattern-conflicts.md#complementary-relationships) (ordering, retries
  and dead letters), [PC-038](../principles/12-principle-conflicts.md#how) (asynchronous
  processing and immediate consistency)
- Opened: 2026-12-07
- Decided: 2026-12-07
- Decision maker: repository owner (user)
- Supersedes / superseded by: supersedes DEC-040 Q1 in part (PRDs are no
  longer created through the API), Q2 and Q5 (the PRD's review and approval);
  DEC-041 Q2 in part (specs are no longer created through the API), Q3
  to Q5 (the spec's review, approval against the PRD and approval permission); and
  DEC-042 Q4 in part (milestones are no longer
  completed or reopened through the API)

## Why

What exists in SFPM 0.7.0:

- A PRD and a spec follow a review lifecycle (`DRAFT`, `IN_REVIEW`, `APPROVED`, `OBSOLETE`), with
  `PRD_APPROVE` and `SPEC_APPROVE` permissions.
- A spec is approved only while its PRD is approved, and shows `prdRevision` and `prdChanged`.
- Users create the PRD and the spec themselves, at most one of each.
- Users with `REQUIREMENT_STATUS` complete and reopen milestones through the API.
- No service publishes or consumes events.

Consuming events triggers the deferred rules of
[the verification follow-ups](../follow-ups/01-verification-follow-ups.md#a-service-publishes-or-consumes-events):

- the principles Assume Duplicate Delivery, Eventual Consistency and Ordering Awareness;
- `ARCH-016`, `ARCH-EVT-007` and `ARCH-EVT-008`;
- the messaging standards `STD-MSG-02` to `STD-MSG-05` and `STD-MSG-07` to `STD-MSG-11`;
- the patterns Idempotent Consumer, Transactional Inbox, Retry Topic and Dead Letter Queue.

Several of these need a choice first: the event envelope, the payload schema format, and the
channel and event naming conventions.

## Where

- `services/sfpm`: domain, application, a new `adapter.in.messaging`, persistence, migration
  `V8`, the OpenAPI contract, a new AsyncAPI contract, tests, README, runbook and
  `architecture.json`.
- `deploy/local`: a Kafka broker in the local stack and in the throwaway test stack.
- `config/dependencies`: the approved dependency groups.
- The registries of the rules that become applicable.
- DEC-040 to DEC-042, marked superseded in part.

## When

As SFPM's next minor release (0.8.0), after the V7 contract step.

## How

### What follows existing decisions without a question

- Hexagonal layers: a Kafka listener in `adapter.in.messaging` calls an application use case
  (DEC-006, `ARCH-ADAPTER-SEPARATION`).
- Flyway, expand-only (DEC-013 K32). Integration tests run against a real broker with Testcontainers
  (DEC-007 `messaging`).
- Every status change is an audit event (DEC-013 K26).
- PRDs and specs keep their kept revisions and `If-Match` for text changes.

### Questions and recommendation

**Q1. Should PRDs and specs have only `OPEN` and `DONE`, like milestones, with their text editable
only while `OPEN`?**

- Review and approval go away: `IN_REVIEW`, `APPROVED`, `OBSOLETE`, `PRD_APPROVE`, `SPEC_APPROVE`,
  `PRD_NOT_APPROVED`, `prdRevision` and `prdChanged`.
- `V8` maps `DRAFT` and `IN_REVIEW` to `OPEN`, and `APPROVED` and `OBSOLETE` to `DONE`.
- The permission columns stay (expand-only) but the API no longer accepts them.
- Revisions, `If-Match` and the 412 on a stale edit stay.
- Alternative: keep the review statuses and add `DONE` after `APPROVED`. That keeps approval but
  doesn't give the three kinds the same two statuses.
- Recommendation: yes.

**Q2. Should creating a requirement create its PRD and its spec in the same transaction, both
`OPEN`, titled like the requirement, with an empty body and the reporter as author?**

- `POST .../prds` and `POST /projects/{key}/specs` are removed: every requirement has exactly one
  of each, so they could only answer 409.
- Users fill the PRD and the spec in with `PATCH`, which needs `PRD_WRITE` or `SPEC_WRITE`.
- Requirements that already exist get the missing PRD and spec in `V8`.
- Alternative: keep the create endpoints and create both lazily on first use. Nothing changes for
  clients, but "every requirement has both" would not hold.
- Recommendation: yes.

**Q3. Should the API keep reopening (`DONE` → `OPEN`) a PRD, spec or milestone, with today's
permissions, while only an event moves one to `DONE`?**

- A request to move one to `DONE` through the API answers 409 `DONE_BY_EVENT_ONLY`.
- A mistaken completion can then be undone without publishing an event.
- Alternative: remove the status endpoints, so status changes only through events and an
  "item reopened" event is needed too.
- Recommendation: yes.

**Q4. Should SFPM consume one topic, `sfpm.work-completed.v1`, carrying CloudEvents 1.0 in
structured JSON mode, with a JSON Schema payload described in an AsyncAPI 3.0 contract?**

- The CloudEvents `type` is `com.kbi.sfpm.work-completed.v1`. The `data` is `{ "projectKey",
  "reference" }`, where the reference is `KBI-1/PRD-1`, `KBI/SPEC-3` or `KBI-1/M-2`.
- The record key is the project key, so events of one project stay in order (PAT-013).
- The naming conventions become channel `<service>.<event-name>.v<major>` and event type
  `com.kbi.<service>.<event-name>.v<major>` (STD-MSG-04, STD-MSG-05).
- Payload format: JSON Schema, without a schema registry (STC-008: neither Avro nor Protobuf).
  Payload changes stay `UNCLASSIFIED` under DEC-003, so a breaking payload change needs a new major
  version of the topic.
- Alternative: Avro with a schema registry. It gives stronger compatibility checks but adds one
  more component to run.
- Recommendation: yes.

**Q5. Should any client able to write to the topic be trusted to complete work, with the event's
CloudEvents `source` recorded as the actor in the audit log, and the broker reachable only inside
the local stack, without authentication, until a hosted environment exists?**

- Today no service publishes these events; you or a tool would, for example
  `kafka-console-producer` or a CI job. Who will publish them is a fact I need from you.
- Broker authentication (SASL, ACLs) joins the hosted-environment follow-ups.
- Alternative: SASL/SCRAM with an ACL that lets only one publisher write to the topic, from now
  on. Safer, but it means more to set up locally.
- Recommendation: yes.

**Q6. Should delivery be at least once, with an idempotent consumer and bounded retries ending in a
dead-letter topic?**

- An inbox table with the CloudEvents `id` as its unique key is written in the same transaction as
  the status change, so a replayed event changes nothing (STD-MSG-10, Transactional Inbox).
- Retries are blocking, 3 attempts with backoff from 1 to 4 seconds, which keeps the order per
  project (PAT-020). After that the event goes to `sfpm.work-completed.v1.dlt` with the error in
  its headers (STD-MSG-08, STD-MSG-09, PAT-041). Replaying from the dead-letter topic is a runbook
  step.
- Events that can never succeed go to the dead-letter topic at once: an invalid envelope or
  payload, an unknown reference, or a business refusal.
- An event for an item that is already `DONE` changes nothing.
- Alternative: non-blocking retry topics. They give higher throughput but can reorder events.
- Recommendation: yes.

**Q7. Should the broker be Apache Kafka (KRaft, single node, the `apache/kafka` image pinned by
digest) in the local stack and in Testcontainers, used through Spring for Apache Kafka?**

- `org.apache.kafka` and `org.springframework.kafka` join the approved dependency groups
  (DEC-013 K23 Q2).
- Kafka joins the local stack, the throwaway test stack and the end-to-end tests: the workflow
  publishes an event and waits for the item to become `DONE`.
- Delivery takes a few minutes longer, and the stack needs about 1 GB more memory.
- Alternative: Redpanda, which is lighter but a different product from the one you named.
- Recommendation: yes.

**Q8. Should a requirement move to `DONE` only when its PRD, its spec and all its milestones are
`DONE`?**

- This extends DEC-042 Q5. The 409 becomes `WORK_NOT_DONE` and names what is still open.
- Alternative: only the milestones count, as today.
- Recommendation: yes.

**Q9. Should a spec become `DONE` only once its PRD is `DONE`, as the approval rule of DEC-041 Q4
did?**

- An event for a spec whose PRD is open is a business refusal and goes to the dead-letter topic.
- Reopening the PRD leaves the spec `DONE`.
- Alternative: no link between the two statuses.
- Recommendation: yes.

### User decision

On 2026-12-07 the user answered Q3 **no** and the other questions **yes**. They added that a future
service will publish the events, and, asked whether a `DONE` item can be reopened by an event,
chose **"DONE is final"**:

- **Q1, Q2, Q4 to Q9: yes** as written above. The topic stays `sfpm.work-completed.v1`, with the
  single event type `com.kbi.sfpm.work-completed.v1`.
- **Q3: no.** The API has no status endpoint for PRDs, specs or milestones any more; only the event
  changes their status. A `DONE` PRD, spec or milestone stays `DONE`, and its text and details stay
  as they are, since they change only while `OPEN` (Q1). Deleting a milestone remains possible
  while it is open (DEC-042 Q4).
- **Publisher (Q5):** a future service. Until it exists, the tests and the deployed-service suite
  publish the events, and the broker stays inside the local stack without authentication. The
  publishing service's arrival is the trigger to revisit broker authentication.
- A requirement can still be reopened (DEC-039 Q2); its `DONE` PRD, spec and milestones stay `DONE`.

### Implementation

- **Two statuses (Q1, Q3):** `WorkStatus` (`OPEN`, `DONE`) replaces the review statuses and the
  milestone status. `Document.completed()`, `Prd.completed()`, `Spec.completed(prd)` (refused with
  `PrdNotDoneException` while the PRD is open, Q9) and `Milestone.completed()` are the only way to
  `DONE`; nothing reopens. Text and details change only while `OPEN` (`DocumentNotEditableException`,
  `MilestoneDoneException`, 409 `MILESTONE_DONE`). `PRD_APPROVE`, `SPEC_APPROVE`, `prdRevision` and
  `prdChanged` are gone; the status endpoints of PRDs, specs and milestones too.
- **With the requirement (Q2):** `RequirementService` creates the PRD and the spec in the
  requirement's transaction (`RequirementWork`), under the request's Idempotency-Key, and audits
  `PRD_CREATED` and `SPEC_CREATED`. The create endpoints of PRDs and specs are gone.
- **Consuming (Q4 to Q7):** `WorkCompletedConsumer` in `adapter.in.messaging` reads
  `sfpm.work-completed.v1` (group `sfpm`, offsets committed per record) and calls
  `CompleteWorkUseCase`. `WorkCompletedEvents` checks the CloudEvents envelope and the strict data.
  `WorkCompletionService` locks the project's row, skips an event already in `processed_events`,
  completes the work and records the event in the same transaction; a refused event is not recorded.
  `MessagingConfig` creates both topics (3 partitions) and retries in place three times, waiting 1,
  2 and 4 seconds, before `DeadLetterPublishingRecoverer` sends the event to
  `sfpm.work-completed.v1.dlt`; invalid events and domain refusals go there at once, a held lock
  or a busy database is retried. Listener and template observations carry the event's trace into
  the audit log (OBS-005). Spring Boot's Kafka starter belongs to an approved group
  (`org.springframework.boot`), so the dependency list did not change. Kafka's client brings
  `lz4-java` and `snappy-java` at versions with fixed HIGH vulnerabilities; the SFPM build pins the
  fixed releases (1.11.4, 1.1.10.12) until Spring Boot manages them (DEC-013 K33 Q3).
- **Requirement done (Q8):** `Requirement.movedTo(target, OpenWork)` refuses `DONE` with
  `WorkNotDoneException` (409 `WORK_NOT_DONE`), naming what is open.
- **Migration `V8`, expand-only:** `work_status` columns on `prds` and `specs` with a default and an
  inline check, filled from the review status (`APPROVED` and `OBSOLETE` become `DONE`); the review
  status stays for 0.7.0, which reads `DRAFT` for open and `APPROVED` for done documents that 0.8.0
  writes. Missing PRDs and specs of existing requirements, with their first revisions; the
  `processed_events` table, which the runtime role may only add to. The approve permission columns
  stay unused.
- **Migration `V9`, contract (DEC-013 K32), with SFPM 0.8.1:** drops `approved_revision`,
  `prd_revision` and the approve permission columns, which 0.8.0 no longer uses, and makes the
  review status optional: 0.8.0 still writes it, 0.8.1 no longer does. A later contract step drops
  the review status once 0.8.1 is the previous release.
- **Migration `V10`, contract, with SFPM 0.9.1:** drops the review status of PRDs and specs and its
  checks, which no release since 0.8.1 writes.
- **Contracts:** OpenAPI 1.5.0 without the create and status operations and the approval fields;
  AsyncAPI 3.0 `api/asyncapi.yaml` with the event, its JSON Schema and examples, the dead-letter
  channel, and the Spectral rules `kbi-channel-naming` and `kbi-event-naming` (STD-MSG-04,
  STD-MSG-05).
- **Deployment (Q7):** `deploy/local/compose.yaml` runs `apache/kafka:4.4.0` pinned by digest, read
  only (its configuration in a volume, its log files in a tmpfs), on the `events` network with SFPM,
  published on `127.0.0.1:19094` (`29094` in the throwaway stack), topics not created automatically.
- **Verification:** `WorkEventsIT` runs against a Kafka Testcontainer: the contract's examples and
  required fields (CONTRACT-005), duplicates (IDEM-002), an event refused for naming another project
  (TENANT-006, the project is SFPM's isolation scope; there are no tenants), the trace in the audit
  log (OBS-005), a stopped consumer losing nothing (RESOURCE-005), order per project, a held lock
  retried, invalid and refused events in the dead-letter topic and a replay. The end-to-end
  workflow publishes the events to the deployed broker. The payload is checked against the
  contract's required fields and examples, not by a JSON Schema validator, which no approved
  dependency provides. [DEC-011](DEC-011-event-payload-checks.md) Q1 later added that validator:
  every event is now checked against the contract's JSON Schema.

## Trade-offs

| Choice | Benefits | Costs and risks |
|---|---|---|
| Two statuses everywhere | One lifecycle to learn; simpler code | Review and approval disappear |
| PRD and spec created with the requirement | Every requirement has both | Empty documents for small bugs |
| Done only by events | Completion follows the system that finishes the work | A broker to run; completion is no longer immediate |
| CloudEvents with JSON Schema | Standard envelope, readable payloads, no registry | Payload compatibility is not checked automatically |
| Trusted topic without broker authentication | Simple local setup | Anyone on the internal network can complete work |
| Inbox, blocking retries, dead letters | One effect per event, order kept per project | A slow failure holds its partition up to the retry budget |

## Anti-patterns

- Changing a status in the listener without recording the event ID in the same transaction.
- Retrying events that can never succeed instead of sending them to the dead-letter topic.
- Letting the API and events both complete items, so neither is the source of truth.
- Dropping the review columns or permission columns in `V8` instead of a later contract step.

## Verification

Once the decision is implemented:

- Kafka Testcontainers tests cover:
  - one effect per event ID, including concurrent duplicates;
  - the retry count and the dead-letter routing with error headers;
  - invalid events going straight to the dead-letter topic;
  - the order of events per project.
- Unit and integration tests cover the two-status lifecycle, the automatic PRD and spec, the 409
  `DONE_BY_EVENT_ONLY`, and the requirement's `WORK_NOT_DONE`.
- The AsyncAPI contract passes Spectral, and the consumer validates payloads against its schema.
- The deployed-service suite publishes an event and waits for the item to become `DONE`.
