# 4. Data persistence patterns

## What

Patterns for maintaining data integrity, consistency, and efficient database access.

Source: [Spring Boot Patterns — shared conversation](https://chatgpt.com/s/t_6b0e15c25760819189272bde9cb43ce3).

## Why

They address lost updates, inefficient access, uncontrolled growth, and unclear ownership of stored data.

## Where

Apply them at repositories, transactions, tables, indexes, database topology, and retention processes.

## When

Choose them according to the operation's correctness, contention, query, and lifecycle requirements.

## How

| Pattern | Purpose | Implementation |
|---|---|---|
| Optimistic Locking | Detect concurrent modifications | `@Version` |
| Pessimistic Locking | Prevent conflicting modifications | `SELECT FOR UPDATE` |
| Atomic Update | Perform indivisible data modifications | Atomic SQL update |
| Upsert | Insert or update atomically | `ON CONFLICT` |
| Soft Delete | Preserve deleted records | `deleted_at` |
| Audit Trail | Track historical modifications | JPA Auditing |
| Cursor Pagination | Efficient sequential data retrieval | Keyset pagination |
| Batch Processing | Reduce database round trips | JDBC Batch |
| Database per Service | Isolate service data ownership | Independent databases |
| Read Replica | Distribute read workload | PostgreSQL replicas |
| Sharding | Distribute data across databases | Tenant-based sharding |

## Trade-offs

Locking, batching, replicas, and distribution improve selected workloads; they introduce waiting, write cost, lag, or coordination overhead.

Related: [software factory pattern catalog](11-software-factory-pattern-catalog.md), [pattern conflicts and compatibility decisions](12-pattern-conflicts.md), and [principle conflicts and decisions](../principles/12-principle-conflicts.md).

## Anti-patterns

Combining concurrency controls without distinct responsibilities, reading stale replicas where immediate visibility is required, and using soft deletion as permanent erasure.

## Verification

Exercise competing updates and rollback, inspect query plans and pagination behavior, and verify replication, retention, or partitioning assumptions where applicable.
