# DEC-032: Platform choices of the ETL service

## What

Choices that [PRD-015](../../docs/prd/PRD-015-etl-foundation-and-source-registry.md) to
[PRD-023](../../docs/prd/PRD-023-etl-data-quality-and-retention.md) depend on.

- Status: decided
- Conflict / relationship IDs: [STC-008](../standards/13-standard-conflicts.md#how) (payload encoding),
  [PC-009](../principles/12-principle-conflicts.md#how) (independent deployment and shared components),
  [PC-014](../principles/12-principle-conflicts.md#how) (standardization and evolution)
- Opened: 2026-12-26
- Decided: 2026-12-26
- Decision maker: repository owner
- Supersedes / superseded by: none; Q5 varies
  [DEC-013](DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K11 Q8 and Q9, and Q6 varies K38 Q2,
  for `etl` only

## Why

On 2026-12-26 the owner asked for PRDs for a new ETL service and gave its
[architecture diagram](../../docs/prd/etl-architecture.png). The diagram settles most technology choices.
It leaves some open, and differs from repository rules in others:

- it names Java 25, while the repository builds and runs Java 21;
- it draws 12 Spring Boot modules, while the repository delivers one image per service;
- it uses Snowflake and Databricks, which are paid accounts, while the only environment is Docker Compose
  on one machine;
- it sends alerts through Alertmanager, while DEC-013 K38 Q2 excludes notifications.

## Where

The new `services/etl`, its connectors, its local deployment and its contracts.

## When

Q1, Q2, Q3 and Q7 before PRD-015 starts; Q5 before PRD-016; Q4 before PRD-018; Q6 before PRD-023.
Revisit Q1 when one module needs its own release cycle or team.

## How

### Recommendation and question

- **Q1. Service shape:** one service `etl` with the diagram's modules in one build and one image, started
  as separate containers that each turn on their own feature flags (recommended); one service per diagram
  module, 12 in total; or one container that runs everything.
- **Q2. Java version:** Java 21 (recommended); Java 25 for `etl` only; or Java 25 for the whole repository.
- **Q3. Accounts and environment:** open-source Spark and Delta Lake on local object storage first, with
  Snowflake added when an account with a credit limit exists (recommended); real Snowflake and Databricks
  accounts from the start; or no Snowflake, with marts in the lakehouse. Which accounts exist today?
- **Q4. Payload format and registry:** JSON Schema in Apicurio Registry (recommended); Avro in Apicurio
  Registry; or Avro in Confluent Schema Registry.
- **Q5. Framework tables:** the tables of Quartz and Spring Batch live in their own database schema, exempt
  from the naming, audit column and comment rules (recommended); or no Quartz, with only Spring Batch exempt.
- **Q6. Alert notifications:** Alertmanager with email first and Slack optional (recommended); or alerts
  visible only in Prometheus, as today.
- **Q7. First sources:** which API, event sender and database come first, with their approximate volume and
  whether they hold personal data? There is no recommendation: this is a fact only the owner has.

Reading the diagram and writing the PRDs did not depend on these answers. The drafts follow the recommendations.

### User decision

On 2026-12-26 the owner answered:

- **Q1:** one service `etl`, one build and one image, started as separate containers with their own feature
  flags.
- **Q2:** Java 21. DEC-013 K24 and K34 stay as they are.
- **Q3:** open-source Spark and Delta Lake on local object storage first. Snowflake follows when an account
  with a credit limit exists. The owner named no existing account.
- **Q4:** JSON Schema in Apicurio Registry.
- **Q5:** the tables of Quartz and Spring Batch live in their own database schema.
- **Q6:** Alertmanager with email first and Slack optional.
- **Q7:** the first sources are one external API, one event sender and one database. They hold personal data.
  The systems and their volumes are not chosen yet, so work starts with synthetic samples of each kind.

Exceptions, for the `etl` service only:

| Answer | Affected rule | Scope | Review trigger |
|---|---|---|---|
| Q5 | DEC-013 K11 Q8 and Q9: names, audit columns and comments | Only the tables that Quartz and Spring Batch define, in their own schema | Either framework is removed or replaced |
| Q6 | DEC-013 K38 Q2: no notifications | Alerts of `etl` | Another service wants notifications |

Later on 2026-12-26 the owner answered the questions that were left in the PRDs:

- **Q3, changed:** the dbt marts are built in PostgreSQL first, because no Snowflake account has a date and
  most later milestones depend on PRD-022. Snowflake becomes a later milestone with its own PRD.
- **Q7, first API:** the issues of one active public GitHub repository, for learning. Author fields are
  removed, and mentions and email addresses masked, before storage. PRD-017 FR-003 changed for this: records
  are otherwise stored unchanged. Personal data in free text can still slip through.
- **Q7, first database and partner stream:** not chosen; PRD-020 is verified with synthetic ones.
- **Deduplication window (PRD-019):** 24 hours.

Still to be supplied by the owner, before real data of that source is loaded: the first event sender, the first
database with the person who grants its replication rights, and any partner stream. The GitHub repository is
picked when PRD-017 starts.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 One service, several containers | One build, one set of checks; modules scale separately | One larger image; all modules are released together | Fits the delivery tools, which build one image per service |
| Q1 12 services | Independent releases | 12 builds, runbooks, SLO files and delivery entries | Closest to the microservices rule |
| Q2 Java 21 | No change to CI, base image or checks; has virtual threads | Two versions behind the diagram's intent | DEC-013 K24 and K34 met |
| Q2 Java 25 | As drawn | New base image, CI setup and check tools; library support to verify | Needs an exception for `etl` or a new rule |
| Q3 Open source first | Costs nothing; testable on this machine | Snowflake milestones wait; memory and disk of one machine limit the volume | Snowflake itself stays unverified until an account exists |
| Q3 Marts in PostgreSQL first | Costs nothing; PRD-022 and the milestones after it can be verified | Marts are tested again when Snowflake is added; one machine limits the volume | PRD-022 rewritten for PostgreSQL |
| Q3 Accounts now | As drawn | Usage costs; data leaves this machine; credentials in CI | All PRDs can be verified |
| Q4 JSON Schema, Apicurio | Matches the existing payload compatibility check; Apache 2.0 license | Larger messages than Avro | DEC-011 met |
| Q4 Avro | Smaller messages; common with Kafka Connect | The existing compatibility check does not read Avro | DEC-011 needs an extension |
| Q5 Own schema | Framework upgrades stay simple | A named exception in the SQL check | Varies DEC-013 K11 Q8 and Q9 |
| Q6 Alertmanager | Someone learns of a failure | One more component and its credentials | PRD-023 FR-004 met; varies DEC-013 K38 Q2 |

## Anti-patterns

- Treating a module boundary as unenforced because the modules share an image: each keeps its own packages
  and tests.
- Starting with paid accounts without a credit limit.
- Exempting the service's own tables under Q5.

## Verification

- PRD-015 to PRD-023 record the answers, and their remaining open questions are closed before approval.
- The SQL check exempts only the schema of the framework tables, and still fails on a table of the service
  itself that breaks a rule.
- Not yet verified: the memory that the full local stack needs.
