# 12. Documentation standards

## What

Documentation standards define how contracts, architecture, decisions, and operations are recorded.

Source: [Spring Boot Standards — shared conversation](https://chatgpt.com/s/t_6b0e27686b7c8191b435c733e157ca99).

## Why

They address knowledge loss, outdated setup instructions, undocumented interfaces, and recovery procedures that cannot be followed.

## Where

Apply them to repository guides, decision records, diagrams, API and event contracts, data dictionaries, runbooks, changelogs, and product requirements documents.

## When

Update the relevant documents when a change affects behavior, ownership, setup, contracts, or operations.

Applicability, enforcement levels, and tool choices follow the
[standards catalog guidance](README.md); this list does not select every tool or
make every convention mandatory for every service.

## How

| Standard | Purpose |
|---|---|
| README conventions | Project introduction and setup |
| ADR conventions | Record architectural decisions |
| C4 model | Visualize software architecture |
| OpenAPI | Document synchronous interfaces |
| AsyncAPI | Document asynchronous interfaces |
| Data dictionary | Document data structures |
| Runbook conventions | Document operational procedures |
| Changelog conventions | Document software changes |
| PRD conventions | Document product requirements, acceptance criteria, and contracts |

## Trade-offs

Consistent documentation makes knowledge findable; duplicated descriptions and manually maintained artifacts can drift.

Related: [standards conflicts and decision questions](13-standard-conflicts.md).

## Anti-patterns

Copying a contract into multiple independent sources, publishing private interface details unintentionally, and recording decisions without scope or rationale.

## Verification

Check links and document structure, compare contracts and diagrams with implementation, and exercise setup or runbook steps where they changed.
