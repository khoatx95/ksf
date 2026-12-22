# 4. Data engineering principles

## What

These principles govern how backend services interact with databases.

## Why

They address invalid records, concurrent-update errors, expensive queries, and unsafe schema or retention changes.

## Where

Apply them at repositories, database schemas, transactions, migrations, and data lifecycle jobs.

## When

Use them whenever a service stores, queries, updates, migrates, or removes data.

## How

| Principle | Implementation |
|---|---|
| Data Integrity | Primary keys, foreign keys and constraints |
| Atomicity | Transactions and atomic SQL operations |
| Consistency | Enforce business invariants |
| Concurrency Safety | Optimistic locking, pessimistic locking or atomic updates |
| Idempotency | Unique constraints and idempotency keys |
| Schema Evolution | Flyway or Liquibase migrations |
| Backward Compatibility | Expand-and-contract migration strategy |
| Query Efficiency | Indexes, execution plans and projections |
| Bounded Queries | Pagination and query limits |
| Short Transactions | Avoid unnecessary I/O inside transactions |
| Auditability | Track important business state changes |
| Data Lifecycle Management | Retention, archival and deletion policies |

## Trade-offs

Constraints and transaction boundaries preserve integrity; locks, indexes, audits, and compatibility windows consume throughput or storage.

Related: [principle conflicts and decision questions](12-principle-conflicts.md#data-engineering).

## Anti-patterns

Read-then-write races, unbounded queries, remote calls that unnecessarily prolong transactions, and destructive migrations without a compatibility plan.

## Verification

Verify constraints and migrations against the database, exercise conflicting updates, inspect query plans, and check retention and recovery behavior.

Deterministic verifiers for these principles, their enforcement state, and what each leaves unverified are recorded in the [principle registry](../../config/principles/registry.json); see [principle verification](13-principle-verification.md).
