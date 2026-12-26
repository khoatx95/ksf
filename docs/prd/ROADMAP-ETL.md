# ETL service milestones

The `etl` service collects data from APIs, events, databases and partners, cleans it, and delivers it to
analysts, applications, models and agents. This roadmap splits the
[architecture diagram](etl-architecture.png) into 16 milestones, each with its own PRD. Every milestone
ends in something that can be demonstrated using only it and the milestones it depends on.

The owner approved all 16 PRDs on 2026-12-26. An approved PRD is not edited after it is committed: a change needs a
new PRD that supersedes it. Limits on volume and speed are tested at the volume that the development machine sustains,
and the full volume is reported as unverified (DEC-031 Q1).

## Milestones

| Phase | PRD | Milestone | Depends on | Demonstrates |
|---|---|---|---|---|
| A. Batch | [PRD-015](PRD-015-etl-foundation-and-source-registry.md) | Foundation and source registry | none | A source is registered without exposing its secret |
| A. Batch | [PRD-016](PRD-016-etl-orchestrator.md) | Orchestrator and state store | 015 | A killed job continues from its cursor |
| A. Batch | [PRD-017](PRD-017-etl-batch-extraction.md) | Batch extraction from APIs | 016 | Only changed records land in the lake |
| B. Streaming | [PRD-018](PRD-018-etl-event-ingestion.md) | Event ingestion and schema registry | 015 | A signed webhook reaches Kafka, a forged one does not |
| B. Streaming | [PRD-019](PRD-019-etl-stream-processing.md) | Stream processing and dead letters | 018 | Duplicates disappear, bad events are replayed |
| B. Streaming | [PRD-020](PRD-020-etl-cdc-and-partner-streams.md) | Database changes and partner streams | 019 | A database delete reaches the clean topic |
| C. Store | [PRD-021](PRD-021-etl-lakehouse.md) | Lakehouse archive and transforms | 016, 017, 019 | Batch and events meet in one gold table |
| C. Store | [PRD-022](PRD-022-etl-warehouse-and-marts.md) | Warehouse and dbt marts | 019, 021 | A clean event changes a tested mart |
| C. Store | [PRD-023](PRD-023-etl-data-quality-and-retention.md) | Quality, alerts, retention and erasure | 020, 021, 022 | A stale source alerts; a person's data is erased |
| D. Consumers | [PRD-024](PRD-024-etl-data-api.md) | Data API over REST and GraphQL | 022, 023 | An application reads one dataset and no other |
| D. Consumers | [PRD-025](PRD-025-etl-event-api.md) | Streaming and webhook API | 015, 019 | A client reconnects without a gap |
| D. Consumers | [PRD-026](PRD-026-etl-dashboards-and-sharing.md) | Dashboards, analytics and sharing | 019, 022, 023, 024 | Two tools show the same figure |
| E. AI | [PRD-027](PRD-027-etl-feature-store.md) | Feature store | 019, 021, 023 | Training and online values match |
| E. AI | [PRD-028](PRD-028-etl-online-inference.md) | Online inference API | 027 | A prediction names its model version |
| E. AI | [PRD-029](PRD-029-etl-embedding-pipeline.md) | Embedding pipeline and vector store | 021, 023 | A changed document is searchable in minutes |
| E. AI | [PRD-030](PRD-030-etl-rag-serving.md) | Retrieval service and MCP server | 029 | An agent answers with cited passages |

## Order of work

```mermaid
flowchart LR
  F["015 Foundation"] --> B["016-017 Batch"]
  F --> S["018-020 Streaming"]
  B --> W["021-023 Store"]
  S --> W
  W --> C["024 and 026 Consumers"]
  S --> E["025 Event API, after 026"]
  W --> M["027-028 Features and inference"]
  W --> R["029-030 Embeddings and retrieval"]
```

Batch and streaming can be built side by side after PRD-015. The first point with user value is PRD-022:
tested marts that analysts can query. Phases D and E are independent of each other, so either can come first. PRD-025 has no
consumer yet, so it comes after PRD-026 and is tested with stand-in clients.

## Diagram coverage

| Diagram element | PRD |
|---|---|
| `source-registry`, Secrets Vault | 015 |
| `orchestrator`, State Store | 016 |
| Pull APIs, `batch-extractor`, raw files with a manifest | 017 |
| Push events, `event-ingest`, raw topics, Schema Registry | 018 |
| `stream-processor`, clean topics, dead letters | 019 |
| Change capture and partner streams, Kafka Connect sources | 020 |
| S3 and Delta sink, lakehouse, `transform-worker`, Spark jobs | 021 |
| Snowflake sink, data warehouse, dbt and SQL | 022, in PostgreSQL; Snowflake needs a later PRD |
| Structured logs, metrics, health and tracing | 015, and each later PRD for its own module |
| Consumer lag, data quality, alerts | 023 |
| `data-api` | 024 |
| `event-api` | 025 |
| Dashboards, live boards, self-serve analytics, secure data sharing | 026 |
| `feature-service`, offline and online stores | 027 |
| Model training and batch scoring | 027 provides the training sets and 028 trains the first model; batch scoring needs a later PRD |
| `inference-api` | 028 |
| `embedding-pipeline`, vector database | 029 |
| `rag-service`, MCP server for agents | 030 |

## Differences from the diagram

| Diagram | PRDs | Reason |
|---|---|---|
| Topics `raw.*`, `clean.*` and `dlq.*` | `etl.raw-<dataset>.v1`, `etl.clean-<dataset>.v1` and the suffix `.dlt` | The repository's contract check accepts only `<service>.<event-name>.v<major>` with an optional `.dlt` |
| Java classes generated with Maven or Gradle | Maven | Java services build with Maven ([DEC-003](../../knowledge/decisions/DEC-003-architecture-fitness-functions.md)) |
| Java 25 | Java 21 | The repository uses Java 21 (DEC-032 Q2) |
| Databricks | Open-source Spark and Delta Lake on local object storage | No paid account is needed to start (DEC-032 Q3) |
| Snowflake | PostgreSQL warehouse first | No account exists yet (DEC-032 Q3) |
| No retention or erasure | Added in PRD-023 | Personal data is copied into every store |
| Feature store fed from two sides | The later event time wins (PRD-027) | Otherwise a batch load overwrites a newer streamed value |

## Decisions

The owner answered the three records on 2026-12-26, and no PRD lists an open question:

| Record | Status | Decides |
|---|---|---|
| [DEC-030](../../knowledge/decisions/DEC-030-etl-data-and-ai.md) | decided | API data store, vector store, embedding model, answer generation, model serving, retention and erasure, dashboards and sharing |
| [DEC-031](../../knowledge/decisions/DEC-031-etl-approval-gaps.md) | decided | Volume limits on one machine, first model, warehouse retention, document readers, training set snapshots, approval |
| [DEC-032](../../knowledge/decisions/DEC-032-etl-platform.md) | decided | Service shape, Java version, accounts and environment, payload format, framework tables, alert notifications, first sources |

PRD-015 can start with synthetic samples, and PRD-017 adds masked issues of a public GitHub repository. Real
customer data waits for the terms of the customer contracts and for legal confirmation of the erasure period.
