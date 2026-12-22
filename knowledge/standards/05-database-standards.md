# 5. Database standards

## What

Database standards define conventions for schema evolution, integrity, queries, and data lifecycle.

Source: [Spring Boot Standards — shared conversation](https://chatgpt.com/s/t_6b0e27686b7c8191b435c733e157ca99).

## Why

They address conflicting schema ownership, unsafe concurrent updates, inefficient access, and unrecoverable data changes.

## Where

Apply them in migrations, schema objects, transactions, repositories, backup procedures, and retention jobs.

## When

Use them for services with the relevant persistent stores and operations.

Applicability, enforcement levels, and tool choices follow the
[standards catalog guidance](README.md); this list does not select every tool or
make every convention mandatory for every service.

## How

| Standard | Purpose |
|---|---|
| SQL standards | Consistent database operations |
| Schema naming conventions | Standardize database structures |
| Migration conventions | Version database changes |
| Transaction conventions | Maintain data consistency |
| Indexing conventions | Optimize database access |
| Data integrity constraints | Protect data correctness |
| Audit field conventions | Track data modifications |
| Data retention policies | Manage data lifecycle |
| Backup and recovery policies | Protect against data loss |
| Concurrency control conventions | Prevent conflicting modifications |

Common tools: Flyway, Liquibase, Hibernate, Spring Data JPA, jOOQ.

## Trade-offs

Consistent migrations and constraints protect data; indexing, auditing, retention, and compatibility introduce write or storage overhead.

Related: [standards conflicts and decision questions](13-standard-conflicts.md).

## Anti-patterns

Giving multiple tools ownership of the same schema, allowing automatic changes to bypass migrations, and testing backup creation without recovery.

## Verification

Validate migrations and constraints, test transaction and concurrency behavior, inspect critical queries, and verify applicable restore and lifecycle procedures.
