# DEC-030: Data serving, AI and retention choices of the ETL service

## What

Choices that [PRD-021](../../docs/prd/PRD-021-etl-lakehouse.md) to
[PRD-030](../../docs/prd/PRD-030-etl-rag-serving.md) depend on.

- Status: decided
- Conflict / relationship IDs: [STC-019](../standards/13-standard-conflicts.md#how) (retention and
  erasure), [PC-024](../principles/12-principle-conflicts.md#how) (retention and minimization),
  [PAT-015](../patterns/12-pattern-conflicts.md#conflicting-objectives) (soft delete and permanent erasure),
  [PC-035](../principles/12-principle-conflicts.md#how) (copies and data consistency)
- Opened: 2026-12-26
- Decided: 2026-12-26
- Decision maker: repository owner
- Supersedes / superseded by: none

## Why

The [architecture diagram](../../docs/prd/etl-architecture.png) lists alternatives for the vector database,
the embedding model and model serving without choosing. It says nothing about how long data is kept or how
a person's data is erased, although the same data is copied into Kafka, the lake, the warehouse, the feature
store and the vector store.

## Where

The modules `transform-worker`, `data-api`, `feature-service`, `inference-api`, `embedding-pipeline` and
`rag-service` of the `etl` service, and every store that holds its data.

## When

Q6 before PRD-021 stores real data; Q1 before PRD-024; Q7 before PRD-026; Q5 before PRD-028; Q2 and Q3
before PRD-029; Q4 before PRD-030. Revisit Q2 above 10 million chunks.

## How

### Recommendation and question

- **Q1. Store behind the data API:** a PostgreSQL copy of the published tables, refreshed after each publish
  (recommended); or direct warehouse queries.
- **Q2. Vector store:** pgvector in PostgreSQL (recommended); or Pinecone, Milvus or Weaviate.
- **Q3. Embedding model:** a local ONNX model (recommended), with an external provider only for datasets on
  an allowed list; or an external provider for all datasets.
- **Q4. Answers:** the retrieval service returns passages and the calling application writes the answer
  (recommended); or the service also generates answers.
- **Q5. Model serving:** ONNX Runtime inside `inference-api` (recommended); or a call to an MLflow endpoint.
- **Q6. Retention and erasure:** raw and clean topics 7 days, dead letters 14 days, bronze 90 days, silver,
  gold and marts until their dataset is retired, with erasure within 30 days in every store (proposed). Which
  legal or contractual obligations apply?
- **Q7. Dashboards and sharing:** which dashboard tool do you use, and is there a partner to share data with?
  There is no recommendation: this is a fact only the owner has.

The drafts follow the recommendations. PRD-015 to PRD-020 do not depend on this record.

### User decision

On 2026-12-26 the owner answered:

- **Q1:** a PostgreSQL copy of the published tables, refreshed after each publish.
- **Q2:** pgvector in PostgreSQL.
- **Q3:** a local ONNX model, with an external provider only for datasets on an allowed list.
- **Q4:** the retrieval service returns passages only.
- **Q5:** a call to an MLflow endpoint, not the recommended ONNX Runtime inside `inference-api`.
- **Q6:** shorter periods than proposed: raw and clean topics 3 days, dead letters 7 days, bronze 30 days, and
  erasure within 14 days in every store. Silver, gold and marts stay until their dataset is retired, as
  proposed. GDPR, Vietnam's personal data law and customer contracts apply.
- **Q7:** Power BI. The owner named no partner to share data with.

Later on 2026-12-26 the owner asked to be asked these questions again. Q1 to Q6 stayed the same. The rest:

- **Q7, changed:** Metabase instead of Power BI. Its free edition has no OpenID Connect, so people sign in
  through an LDAP directory that Keycloak also uses. PRD-026 FR-002 changed for this.
- **Q7, partner:** partners receive data through the data API for now, not through Snowflake shares. The first
  one is a pretend partner that receives only synthetic or masked data.
- **Real data:** learning comes first, with synthetic and masked public data. Real customer data may follow.
- **First clients of the data API (PRD-024):** internal applications and partners.
- **First consumer of the event API (PRD-025):** none, so PRD-025 moves after PRD-026.
- **First model (PRD-027, PRD-028):** it predicts how long a GitHub issue stays open.
- **First documents (PRD-029):** the masked text of the GitHub issues, mostly in English.
- **Evaluation questions (PRD-030):** Claude drafts all 100 and the owner reviews them before they count.

Conditions before any real customer data is loaded:

- The owner supplies the retention, location and deletion terms of the customer contracts. The strictest term
  wins over the periods above.
- A legal adviser confirms that 14 days meets Vietnam's law. A search on 2026-12-26 suggested 20 days for
  deletion under Decree 356/2025/ND-CP, but the official text was not read.

To check when PRD-024 starts: the marts are now in PostgreSQL as well (DEC-032 Q3), so the separate copy of Q1
may no longer be needed.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 PostgreSQL copy | Predictable response time; no warehouse cost per request | A copy to refresh, retain and erase | PRD-024 NFR-001 is realistic |
| Q1 Direct queries | No copy | A suspended warehouse has to resume first; each request costs credits | PRD-024 NFR-001 at risk |
| Q2 pgvector | No new product; same backups and access rules | Less headroom at very large scale | PRD-029 and PRD-030 expected to be met; to be measured |
| Q3 Local model | Text stays inside; no cost per call | Quality to be measured on the evaluation set | PRD-029 FR-007 met by design |
| Q4 Passages only | No language model to run or guard; any application can use it | Each application writes its own answers | PRD-030 as drafted |
| Q5 Inside the module | No extra network call | The module needs the memory for the models | PRD-028 NFR-001 easier to meet |
| Q5 MLflow endpoint | `inference-api` stays small; models are deployed apart from the service | A network call per prediction; one more component that can fail | PRD-028 NFR-001 at risk; to be measured |
| Q6 90 days of bronze | Less personal data kept | Tables can be rebuilt from raw files for 90 days only | Limits PRD-021 rebuilds |
| Q6 30 days of bronze | Least personal data kept of the two | Rebuilds reach back 30 days only; a stopped stream processor loses events after 3 days | Limits PRD-019 rollback and PRD-021 rebuilds further |
| Q7 Metabase with LDAP | Free; runs in Docker; one set of accounts | A directory server to run; people type their password into Metabase | PRD-026 FR-002 met without single sign-on |
| Q7 Power BI | Widely used | Its report editor runs only on Windows | Not chosen in the end |

## Anti-patterns

- Storing real personal data before Q6 is answered.
- Erasing a person from current tables but not from older table versions, dead letters or vectors.
- Sending text to an external provider because its dataset has no classification.

## Verification

- PRD-018 to PRD-030 record the answers, and their remaining open questions are closed before approval.
- Q5 is confirmed by measuring PRD-028 NFR-001 with the call to the MLflow endpoint included.
- Q2 and Q3 are confirmed by measuring PRD-030 NFR-001 and NFR-002 on the evaluation set.
- The erasure test of PRD-023 AC-005 covers each store named in Where.
