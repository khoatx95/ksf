# etl

The data platform: it collects data from registered sources, cleans it and serves it
([roadmap](../../docs/prd/ROADMAP-ETL.md)). It keeps the registry of sources, their credentials'
places in Vault and the audit trail
([PRD-015](../../docs/prd/PRD-015-etl-foundation-and-source-registry.md)), and runs jobs on schedules,
after other jobs and on request ([PRD-016](../../docs/prd/PRD-016-etl-orchestrator.md)). The
extractor reads REST and GraphQL sources into the lake
([PRD-017](../../docs/prd/PRD-017-etl-batch-extraction.md)), and events that senders push are kept in
Kafka ([PRD-018](../../docs/prd/PRD-018-etl-event-ingestion.md)) and turned into clean events there
([PRD-019](../../docs/prd/PRD-019-etl-stream-processing.md)). Changes in databases and the streams of
partners arrive the same way ([PRD-020](../../docs/prd/PRD-020-etl-cdc-and-partner-streams.md)).
Events and batches meet in the tables of the lakehouse
([PRD-021](../../docs/prd/PRD-021-etl-lakehouse.md)), and builds tested marts from them in a warehouse
([PRD-022](../../docs/prd/PRD-022-etl-warehouse-and-marts.md)). Rules check the data, alerts go to its owners, and what
has expired or belongs to an erased person is deleted everywhere
([PRD-023](../../docs/prd/PRD-023-etl-data-quality-and-retention.md)).
Applications and partners read the published data through an API ([PRD-024](../../docs/prd/PRD-024-etl-data-api.md)).
People see it on dashboards, in notebooks and on live boards, and partners get it for a time
([PRD-026](../../docs/prd/PRD-026-etl-dashboards-and-sharing.md)). Later milestones add modules.

The service is one build and one image; each container turns its own modules on with feature flags
([DEC-032](../../knowledge/decisions/DEC-032-etl-platform.md) Q1). The choices that the PRDs leave
open are in [DEC-033](../../knowledge/decisions/DEC-033-etl-implementation-choices.md).

## Modules

| Flag (`etl.features.`) | Module | PRD |
|---|---|---|
| `source-registry` | The sources, their versions, and the audit trail | [015](../../docs/prd/PRD-015-etl-foundation-and-source-registry.md) |
| `orchestrator` | Jobs, schedules, runs and cursors, and the workers that run them | [016](../../docs/prd/PRD-016-etl-orchestrator.md) |
| `batch-extraction` | Reads REST and GraphQL sources into the lake; needs `orchestrator`. On in the container `etl-extractor` | [017](../../docs/prd/PRD-017-etl-batch-extraction.md) |
| `event-ingestion` | Takes webhooks, clickstream batches and MQTT messages into raw topics. On in the container `etl-ingest` | [018](../../docs/prd/PRD-018-etl-event-ingestion.md) |
| `stream-processing` | Checks, deduplicates, enriches and normalizes raw events, and sets aside those that it cannot process. On in the container `etl-stream` | [019](../../docs/prd/PRD-019-etl-stream-processing.md) |
| `change-capture` | Follows the changes in registered databases and mirrors the streams of partners into raw topics, with the connectors of the container `etl-connect`. On in the container `etl-ingest` | [020](../../docs/prd/PRD-020-etl-cdc-and-partner-streams.md) |
| `lakehouse` | Keeps every raw event in the lake and turns events and batches into typed tables; its jobs need `orchestrator`. On in the container `etl-transform`, with Spark in `etl-spark` | [021](../../docs/prd/PRD-021-etl-lakehouse.md) |
| `warehouse` | Loads clean events and gold tables into the warehouse and has the marts built there; needs `lakehouse`, and its job `orchestrator`. On in the container `etl-transform`, with dbt in `etl-dbt` | [022](../../docs/prd/PRD-022-etl-warehouse-and-marts.md) |
| `data-quality` | Lets blocking rules hold data back and deletes expired and erased data in every store; needs `lakehouse` and `orchestrator`. On in the container `etl-transform` | [023](../../docs/prd/PRD-023-etl-data-quality-and-retention.md) |
| `data-api` | Answers applications that read marts and gold tables, with REST and GraphQL. On in the container `etl-data-api` | [024](../../docs/prd/PRD-024-etl-data-api.md) |
| `dashboards-and-sharing` | Serves the live boards, gives analysts their workspaces in the warehouse, and gives recipients the rights of their shares; needs `warehouse`. On in the container `etl-transform`, with the containers `directory` and `metabase` | [026](../../docs/prd/PRD-026-etl-dashboards-and-sharing.md) |

## Layout

Base package `com.kbi.etl`, one Maven module,
[Hexagonal Architecture](../../knowledge/architecture/01-code-architecture.md#source-structure):

| Package | Content |
|---|---|
| `domain.model`, `domain.exception` | Sources, jobs, runs and their state machine, cursors, allowed hosts, roles, audit events |
| `application.port.in`, `application.service` | The use cases, each naming the role it needs; the workers and the runners, one per kind of job |
| `application.service.extraction` | How a source is read, chunk by chunk |
| `application.service.events` | Who may send events, and how they are stored; the topics of the contract; what makes an event clean, and the replay of dead letters |
| `application.service.capture` | Which connectors run, and which are stopped |
| `application.service.lakehouse` | The archive of events, the loading of batches, the merge into silver, the building of gold, and the restoring of tables |
| `application.service.quality` | The results of the quality rules, and the watch that finds what is wrong for the alerts |
| `application.service.deletion` | One keeper for each store, which deletes expired data and erased persons there; the requests to erase a person |
| `application.service.warehouse` | The loading of clean events, the job that brings the marts up to date, and the watch over size, queries and age |
| `application.service.serving`, `application.service.live` | What a client of the data API gets; the counts of the live boards |
| `application.service.sharing` | Which rights the shares give, and the limits of workspaces |
| `application.port.out`, `application.model` | What the use cases need and exchange |
| `adapter.in.scheduling` | The planner's timer, the lease heartbeat, the worker threads and the supervisor of the connectors |
| `adapter.in.messaging` | One session with the broker of each MQTT source, the reader that puts raw topics into the lake, and the one that puts clean topics into the warehouse |
| `adapter.in.streaming` | The topology of Kafka Streams with its state |
| `adapter.in.web` | REST controllers, request and response types, error answers, the request limit |
| `adapter.out.persistence` | The PostgreSQL stores, in plain SQL; the lake over the S3 API, the log of its Delta tables, DuckDB, which transforms them, and the warehouse |
| `adapter.out.client` | Vault, name lookups, the sources that are pulled, the schema registry, and the containers of Spark and dbt |
| `adapter.out.messaging` | The producer of the raw topics, the creation of all topics, and the reading of dead letters |
| `adapter.out.connect` | The settings of the connectors, and the API of Kafka Connect |
| `adapter.out.contract` | The topics and schemas of [api/asyncapi.yaml](api/asyncapi.yaml), what is captured (`resources/captures`), and the tables of the lake (`resources/lakehouse`) |
| `adapter.out.json`, `.validation` | The documents of an extraction, the cutting of batches into events, and the check of records against JSON Schemas |
| `adapter.out.limit` | The request rate of each sender |
| `adapter.out.calendar`, `.logging`, `.metrics`, `.tracing` | Cron expressions, audit log lines, business counters, the trace ID |
| `bootstrap` | Entry point, configuration, security and wiring |

[connect/](connect/) is a build of its own: the image of Kafka Connect, with the connectors and their
libraries pinned by version and checksum, and the few classes that run inside it (`adapter.in.connect`). [spark/](spark/) is the same for the image of
Spark (`adapter.in.spark`). [dbt/](dbt/) is the dbt project with the image that runs it.

## The tables of the lake

| Layer | Content | Kept |
|---|---|---|
| `raw/` | The batches as the extractor wrote them | 30 days, from PRD-023 on |
| `bronze/<dataset>` | Every event and record as it came, by source and date, and why an event is invalid | 30 days, from PRD-023 on |
| `silver/<dataset>` | One typed row for each key: its latest state; deleted rows are gone | until the dataset is retired |
| `gold/<table>` | What readers use, built from the silver table of one dataset | until the dataset is retired |

All are [Delta tables](https://github.com/delta-io/delta/blob/master/PROTOCOL.md) (reader version 1, writer
version 2). **Only the service may write them**; any reader of Delta Lake can read them.

A file in `src/main/resources/lakehouse` describes each dataset, and a change of it needs a review and a
release:

```yaml
owner: "@khoatx95"
description: The orders of all sources.
key: [orderId]              # one silver row for each
latest-by: occurredAt       # the row with the latest one wins; without it, the last to arrive
types: {amount: "DECIMAL(10,2)"}   # accepts this type, or changes to it
retired: [note]             # accepts that the sources do not send it any more
gold:
  order-totals:
    owner: "@khoatx95"
    description: Orders and their sum, by currency and status.
    columns: {currency: STRING, status: STRING, orders: BIGINT, amount_cents: BIGINT}
    warehouse: true         # the marts read it; without it, it is only in the lake
    sql: SELECT … FROM silver GROUP BY currency, status
```

The columns come from the JSON Schema of each source and of the contract. The SQL has to run in DuckDB and in
Spark; the tests build each table with DuckDB, and compare both engines for `orders`.

`etl.lakehouse.engines` assigns a dataset to an engine: `transform-worker` (DuckDB inside `etl-transform`) or
`spark`. A job of the kind `TRANSFORM` with the option `dataset` does the same work with each.

## The marts of the warehouse

The warehouse is a PostgreSQL server of its own. The service loads it, and [dbt](dbt/) builds the marts in it:

| Schema | Content | Written by | Read by |
|---|---|---|---|
| `raw` | `event`: every clean event, for 30 days from PRD-023 on; `gold_…`: copies of the gold tables with `warehouse: true` | `etl_sink`, the service | `etl_dbt` |
| `staging`, `intermediate` | Views: each event once, and the latest state of each thing | `etl_dbt` | nobody else |
| `marts` | The tables for readers | `etl_dbt` | `etl_reader`: 20 connections, 60 seconds for a query |

A job of the kind `MARTS` loads the gold tables that changed and asks dbt for a build. dbt makes each mart in the
schema `marts_next` and tests it there. **Only a mart whose tests pass, with the tests of what it reads, takes the
place of the published one**; the others keep their last version, and the run fails and names the tests.

To add a mart, write `dbt/models/marts/<name>.sql` and describe it in `marts.yml` beside it: an owner,
`refreshed_within_hours`, each column, and a test that its rows are unique. The build of the service fails without
them. Personal data gets `classification: RESTRICTED` at its column. A mart that needs more than the last 30 days
reads a gold table, not `raw.event`.

```sh
./mvnw exec:exec@dbt-environment exec:exec@dbt-packages    # dbt as in the image, in target/dbt
./mvnw verify -Dit.test=WarehouseIT                        # builds and tests all marts in a container
```

Data: PostgreSQL tables `source`, `source_version` and `source_schema`; `job`, `job_version`, `job_schedule`,
`job_cursor`, `job_run`, `job_run_input` and `job_run_transition`; `mart`; and the append-only `audit_event`.
Only the Flyway migrations in `src/main/resources/db/migration` change them, and those in `db/warehouse` the
schemas and roles of the warehouse.

## How runs work

- A **job** has a schedule, or starts after other jobs, or only on request. Each REST or GraphQL
  source has the job `extract-<source>`; administrators define the others.
- The planner of every container looks for due runs; a unique index allows one live run per job. Times
  missed during an outage or a long run give one run together.
- A worker takes a queued run under a lease that it renews. It runs one **step** after another and stores
  each result with the lease, so a step whose worker was replaced is not stored twice. After 3 failed
  attempts of a step the run fails.
- A step's output must be durable, and the same when the step is repeated, before its runner returns.
  The cursor moves only with the last step, and never for a backfill.
- A run whose worker went silent is queued again within about 65 seconds. A container that stops hands
  its runs back at once.

## How a source is read

The job of a source reads it in **chunks**: each step reads one of every partition, in parallel, until
none has more. A chunk ends at 32 MB of text or 5 minutes, so that is the most a crash repeats.

| Object in the bucket `etl-lake` | Content |
|---|---|
| `raw/source=<name>/dt=<day of the run>/run_id=<id>/part-NNNN.jsonl.gz` | one record per line |
| `…/rejected-NNNN.jsonl.gz` | `{"violations":[…],"record":{…}}` for each record that breaks the schema |
| `…/_manifest.json` | written last: the parts with counts and checksums, the versions of source and schema, the range of changes. **A run without one is not complete: ignore it** |
| `work/run_id=<id>/…` | what each partition did, while the run is not finished |

The cursor holds the latest change that was read and the fingerprints of the records of that moment, so
a source that answers "since" inclusively gives no record twice.

A source needs a **schema** (`PUT /v1/sources/{name}/schema`) before its first run, and these options:

| Option | Default | Meaning |
|---|---|---|
| `pagination` | `none` | `none`, `link` (the `Link` header), `offset` or `cursor` |
| `records.field` | the whole answer | where the list of records is, as a JSON pointer |
| `next.field`, `next.param` | none; `cursor` or `offset` | where the answer has the next cursor, and the parameter that sends it |
| `page.size`, `page.size-param` | `100`; not sent | records per page |
| `changes.field`, `changes.param` | none: read in full each time | where a record says when it changed, and the parameter that asks for changes since then |
| `partitions.values`, `partitions.param` | none; `partition` | parts of the source that are read in parallel and restart alone |
| `rate.per-minute` | `60` | the most requests in a minute |
| `personal.fields` | none | fields that are never stored, as JSON pointers; `*` is every element |
| `masked.fields` | none | text in which `@names` and email addresses are masked |
| `auth` | `none` | `bearer` (credential field `token`), `header` (`key`, sent as `auth.header`) or `oauth2` (`client_id`, `client_secret`, with `oauth.endpoint` and `oauth.scope`) |
| `graphql.query` | required for GraphQL | the query; parameters become its variables |

## How events are taken

An event is acknowledged only after all in-sync replicas of Kafka have it. Until then the sender hears
503 with `Retry-After`, or the MQTT broker keeps the message.

| Source type | How it comes | Fields of the credential in Vault |
|---|---|---|
| `WEBHOOK` | `POST /v1/events/webhooks/{source}`, one event, signed as [Standard Webhooks](https://www.standardwebhooks.com) define it; at most 5 minutes old | `signing_key`, in base64, with or without `whsec_` |
| `CLICKSTREAM` | `POST /v1/events/clickstream/{source}`, a JSON list of 1 to 1000 events, with the header `X-Api-Key` | `key` |
| `MQTT` | the service subscribes at `mqtts://…` with quality of service 1 | `username`, `password` |

- Each event goes to `etl.raw-<dataset>.v1` with not a character changed. Its key is the value of the
  source's `orderingKey` (a field name or a JSON pointer), so equal values keep their order; an event
  without that value has its ID as key. The headers are `source`, `received-at`, `trace-id` and, when the
  sender gave one, `event-id`.
- A request body is at most 1 MB. The body is not checked against the schema here, and an event that is sent
  twice is stored twice: the stream processor does both (PRD-019).
- [api/asyncapi.yaml](api/asyncapi.yaml) describes every topic: its schema, partitions and retention (3
  days). The service registers the schemas in the schema registry and then creates the topics. **A new
  dataset needs a channel there first**; until then its source is refused. CI refuses a change of a schema
  that breaks readers.
- Every instance counts the requests of each source: 600 a minute, or its option `rate.per-minute`.

| Option | Default | Meaning |
|---|---|---|
| `rate.per-minute` | `600` | the most requests in a minute, up to 60000 |
| `id.field` | `/id` | where an event has its ID, as a JSON pointer; a webhook uses the header `webhook-id` |
| `mqtt.topic` | required for MQTT | the topic filter to subscribe to |

The size and rate limits on events hold for each instance. Run one instance of `etl-ingest`: an MQTT broker
keeps one session for each source.

## How events become clean

For each dataset the processor reads `etl.raw-<dataset>.v1` and writes each event to one of two topics:

- `etl.clean-<dataset>.v1`: a CloudEvent whose `data` is the event, with every `date-time` of the schema in
  UTC. Its `id` is that of the sender, its `subject` the key. Events with one key stay in order.
- `etl.raw-<dataset>.v1.dlt`: the raw event, unchanged, with the error and its place in headers: `error-code`,
  `error-message`, `source-topic`, `source-partition`, `source-offset`, `schema-version`.

An event whose ID the source has sent in the last 24 hours is dropped, whatever it holds. Only clean events
count, so a corrected event may use the ID of the one that was refused.

**Read clean topics with `isolation.level=read_committed`.** Then a crash neither loses nor repeats an event:
the event, its ID and its result are one transaction.

A dataset can get a field from another one: `x-enrichment` at its clean channel in
[api/asyncapi.yaml](api/asyncapi.yaml) names the reference dataset, the place of the key and the new field. A
reference dataset is a dataset like others whose clean topic keeps the latest event of each key. An event
whose reference has not arrived yet goes on without the field.

`/v1/dead-letters/{dataset}` lists what was set aside. `POST …/replays` sends letters through the processor
again, corrected or as they were; each letter once.

## How changes are captured

A source of type `POSTGRESQL`, `PARTNER_KAFKA` or `KINESIS` is read by a connector of
Kafka Connect in the container `etl-connect`. Two things decide what is read:

- The registered source: its address, its credential below `etl/captures/`, and whether it is enabled.
- The reviewed file `src/main/resources/captures/<source>.yaml`: the tables with their columns, or the topics or
  the stream, and the dataset of each. What it does not list is not read. A `RESTRICTED` column is left out, or its
  text is replaced by `***` if it is listed as masked, before it leaves the connection to the database.

`etl-ingest` compares both with Kafka Connect every 15 seconds, and starts, changes or stops the connectors. It
refuses a database user that may do more than replicate and read what is listed.

The first run of a database starts with a snapshot of its tables. A change becomes a clean event whose `data` is
`{"operation": "INSERT|UPDATE|DELETE|SNAPSHOT", "changedAt": …, "row": {…}}` and whose `subject` is the key of the
row. The row of a `DELETE` holds only its key. A large value that did not change is missing from an `UPDATE`,
because PostgreSQL does not send it. `x-change-log` at the raw channel of the contract names the key columns.

The events of partners become events of their dataset like any other. The position in databases and Kafka
clusters is stored with the events, so a restart neither loses nor repeats one. **A Kinesis stream is read again
from the beginning after a restart**; events of the last 24 hours are recognized as repetitions.

## What is checked and deleted

`src/main/resources/lakehouse/<dataset>.yaml` holds the rules of a dataset under `quality`: `fresh`, `rows`, `unique`
and `required`, each `blocking` or `warning`. They are checked after each load, before gold tables are built. Runs of
sources also have to be complete and to have each key once, or they are not loaded. While a blocking rule is broken,
gold tables and marts keep their last version. Without the flag `data-quality` the rules only report.

`persons` in the same file, and in a gold table, says which column names a person; `retired-on` ends a dataset.
`src/main/resources/stores.yaml` declares every store. **A new store needs an entry there and a `StoreKeeper` with its
name**, or the service does not start and `DataStoresTest` fails.

Each version of a table names what it was built from: `GET /v1/tables/{layer}/{name}/versions/{version}/inputs`.

## Data API

`src/main/resources/datasets.yaml` says which marts and gold tables applications can read, what each column means, and
which are restricted. The container `etl-data-api` reads them from the warehouse as the role `etl_api`, which sees
nothing else.

```sh
curl -H "Authorization: Bearer $TOKEN" http://127.0.0.1:18124/v1/datasets                # what this client may read
curl -H "Authorization: Bearer $TOKEN" \
  "http://127.0.0.1:18124/v1/datasets/orders-by-day/records?currencyCode=EUR&limit=50"
curl -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"query":"{ordersByDay(limit:50){refreshedAt nextCursor items{changedOn amountCents}}}"}' \
  http://127.0.0.1:18124/v1/graphql
```

- A client needs the scope `dataset:<name>` for a dataset, and `dataset:<name>:restricted` for its restricted
  columns. What it may not read looks as if it did not exist. [Add a client](RUNBOOK.md#add-a-client-of-the-data-api).
- Every page has `refreshedAt`, and `nextCursor` unless it is the last. A page has at most 100 records.
- [api/schema.graphqls](api/schema.graphqls) is the GraphQL schema. The service refuses the usual introspection query
  of tools, because it has more than 8 levels: give them the file.
- A GraphQL query that is refused gets HTTP 200 with `errors`, whose `extensions.code` says why.
- A client may send 600 requests in a minute, and then gets HTTP 429 with `Retry-After`.

**A new dataset or column** needs its place in `datasets.yaml`, in `dbt/models/marts/marts.yml` with an index on the key,
in `api/openapi.yaml` and in `api/schema.graphqls`. `PublishedDatasetsTest` compares them, and writes the schema it
expects to `target/schema.graphqls`. A removed field fails `scripts/check-api.sh`.

## Dashboards, notebooks and shares

**Metrics** are defined in the dbt project and nowhere else: `dbt/models/marts/business_metrics.sql`, in words in
`marts.yml`. Dashboards and notebooks read the mart `business_metrics` and calculate nothing.

**Dashboards** are in Metabase, `http://127.0.0.1:18130`. **Live boards** are at `http://127.0.0.1:18123/boards/`: how
many clean events of a dataset came in each of the last 60 minutes, and how old the newest is. No
table keeps these counts; after a start the service reads the last hour from Kafka again.

**Notebooks** read the marts at `127.0.0.1:15433`, as in [business-metrics.ipynb](notebooks/business-metrics.ipynb).
Each analyst has a workspace, a schema of their own that holds tables, up to 1 GB together, for 30 days.
A query or an open transaction takes at most 60 seconds. Restricted columns stay with the data API.

People have one account for all of it, in the directory. [Add a person](RUNBOOK.md#add-or-remove-a-person).

**A share** gives a partner published datasets for a time. It is a file in `src/main/resources/shares`, reviewed like
code:

```yaml
recipient: pretend-partner     # its client in Keycloak
datasets: [orders-by-day]      # published, and without a restricted column
purpose: Shows how data is shared.
owner: "@khoatx95"
starts-on: 2026-12-26
ends-on: 2027-06-30            # the first day without access, at most 365 days later
```

The service compares the files with the scopes of the recipients in Keycloak every minute. A share ends on its day,
when it is [revoked](RUNBOOK.md#end-a-share), when its file is gone, or when the module is turned off. A token that the
recipient already has works until it expires, after 5 minutes. **The service looks after every scope `dataset:…` of a
recipient**: one that was added by hand is removed. `GET /v1/shares/{name}/accesses` tells what a recipient read.

## API

Contract: [api/openapi.yaml](api/openapi.yaml). In the local deployment `etl-ingest` answers `/v1/events/…`
at `http://127.0.0.1:18121`, `etl-stream` answers `/v1/dead-letters/…` at `http://127.0.0.1:18122`, `etl-transform` answers
`/v1/tables/…`, `/v1/quality-results`, `/v1/erasures`, `/v1/shares/…` and `/v1/live-boards/…` at `http://127.0.0.1:18123`, `etl-data-api` answers
`/v1/datasets/…` and `/v1/graphql` at `http://127.0.0.1:18124`, and `etl` answers the rest.

| Operation | Role |
|---|---|
| `GET /v1/sources`, `GET /v1/sources/{name}`, `…/versions/{version}`, `…/schema` | reader |
| `GET /v1/sources/{name}/credential` | operator |
| `POST /v1/sources`, `PUT /v1/sources/{name}`, `PUT /v1/sources/{name}/schema` | administrator |
| `GET /v1/audit-events` | administrator |
| `GET /v1/jobs`, `GET /v1/jobs/{name}`, `…/cursor`, `…/runs`, `GET /v1/runs/{id}` | reader |
| `POST /v1/jobs/{name}/runs`, `PUT /v1/jobs/{name}/cursor`, `POST /v1/runs/{id}/stop`, `/restart`, `/abandon` | operator |
| `PUT /v1/jobs/{name}` | administrator |
| `POST /v1/events/…` | none: the signature or key of the source |
| `GET /v1/dead-letters/{dataset}`, `…/{offset}`; `POST …/replays` | operator |
| `GET /v1/tables/…`, `GET /v1/quality-results` | reader |
| `POST /v1/tables/{layer}/{name}/restores` | operator |
| `GET /v1/erasures`, `GET /v1/erasures/{id}` | operator |
| `POST /v1/erasures` | administrator |
| `GET /v1/live-boards/{dataset}` | reader |
| `GET /v1/shares`, `GET /v1/shares/{name}/accesses` | operator |
| `POST /v1/shares/{name}/revocations` | administrator |
| `GET /v1/datasets/…`, `POST /v1/graphql` | none: the scopes of the client |

- Callers present an access token of Keycloak for the audience `etl-api`. Its roles are those of the
  client `etl-api`; an administrator may do what an operator may, and an operator what a reader may.
- A change names the `version` it was based on; a stale one answers 409. Every change makes a new
  version, and earlier ones stay readable. A source is disabled with `enabled: false`.
- An endpoint uses TLS, and its host is on the operator's list `etl.sources.allowed-hosts`. An exact
  name may lead to a private address; a host that only `*.example.com` covers may not.
- A credential is a path in Vault below `etl/`. No request, answer, log line or table holds its value.

## Configuration

Each setting is an environment variable too: `etl.vault.url` is `ETL_VAULT_URL`.

| Property (`etl.`) | Default | Meaning |
|---|---|---|
| `security.issuer`, `security.jwk-set-uri`, `security.audience` | required | whose tokens are accepted |
| `sources.allowed-hosts` | none | the hosts that sources may use |
| `vault.url`, `vault.role-id`, `vault.secret-id` | required | Vault and the AppRole that reads it |
| `vault.mount` | `secret` | the key-value engine, version 2 |
| `vault.refresh-after` | `60s` | how long a credential that was read is reused, at most 5 minutes |
| `orchestrator.workers` | `4` | how many runs a container works on at the same time |
| `orchestrator.plan-interval`, `.poll-interval` | `5s`, `1s` | how often due and queued runs are looked for |
| `orchestrator.lease`, `.heartbeat-interval` | `60s`, `15s` | when a silent worker loses its runs, and how often leases are renewed |
| `orchestrator.max-step-duration`, `.retry-delay` | `30m`, `5s` | when a step loses its lease, and the pause before its second attempt |
| `extraction.parallel-partitions` | `4` | how many partitions of a source are read at the same time |
| `extraction.chunk-size` | `32MB` | the text of a part before compression |
| `extraction.retry-delay` | `1s` | the pause after the first failed request; it doubles |
| `extraction.ssl-bundle` | none | a Spring SSL bundle with the certificates to trust in place of the public ones |
| `streaming.state-directory`, `.threads` | a temporary directory, `2` | where the IDs of 24 hours are kept, and how many partitions are worked on at once |
| `streaming.check-interval` | `5s` | how soon a processor that stopped is started anew |
| `ingestion.registry-url` | required with `event-ingestion` or `stream-processing` | the schema registry |
| `ingestion.replicas` | `1` | on how many brokers each topic is kept; one of them may be away |
| `ingestion.topic-interval`, `.subscription-interval` | `30s`, `5s` | how often topics are compared with the contract, and MQTT sources looked for |
| `ingestion.ssl-bundle` | none | as for `extraction`, for MQTT brokers |
| `change-capture.connect-url` | required with `change-capture` | the API of Kafka Connect |
| `change-capture.check-interval` | `15s` | how often the connectors are compared with the sources |
| `change-capture.ca-file` | none | a file with the certificates to trust for databases in place of the public ones |
| `lake.endpoint`, `lake.access-key`, `lake.secret-key` | required with `batch-extraction` | the object storage |
| `lake.region`, `lake.bucket` | `us-east-1`, `etl-lake` | where in it |
| `data-quality.delete` | `false` | whether expired and erased data is deleted, and not only reported |
| `data-quality.retention` | `30d` | how long received records are kept in files, tables and the warehouse |
| `data-quality.check-interval` | `30s` | how often the state of the data is looked at for the alerts |
| `data-api.url`, `.password` | required with `data-api` | the warehouse, and the password of the role `etl_api` |
| `data-api.query-limit` | `2s` | how long a query may take there before the client gets HTTP 503 |
| `data-api.requests-per-minute` | `600` | how many requests a client may send |
| `data-api.max-depth`, `.max-cost` | `8`, `2000` | the levels of a GraphQL query, and how many values it may ask for: records of a page times fields |
| `data-quality.expire-interval`, `.erase-interval`, `.search-interval` | `1h`, `1m`, `1d` | how often expired data and new requests are looked for, and when a person is searched for again |

## Build and test

Java 21 and Docker, for the containers of the integration tests.

```sh
cd services/etl
./mvnw clean verify                 # compile with NullAway, unit and integration tests; also builds connect/
cd connect && ../mvnw verify        # the plugins of Kafka Connect alone
```

From the repository root:

```sh
python3 scripts/test-deployed.py etl    # the image in a throwaway stack
python3 scripts/deliver-local.py etl    # build, check, sign and deploy (needs a clean tree)
```

`performance/events.js` is the load test of the ingestion; [RUNBOOK.md](RUNBOOK.md#measure-the-ingestion)
says how to run it. Kafka's address is `SPRING_KAFKA_BOOTSTRAP_SERVERS`.

A new version of a library of `connect/` needs new checksums: run `../mvnw package` there with
`-Daether.artifactResolver.postProcessor.trustedChecksums.record=true`, once for `pom.xml` and once with
`--file worker/pom.xml`, and review the changed lines of `.mvn/checksums/checksums.sha256`.

[RUNBOOK.md](RUNBOOK.md) describes how to run it and recover.

## Standards

The repository's [knowledge base](../../knowledge/) applies; in particular the
[coding](../../knowledge/standards/01-coding-standards.md),
[architecture](../../knowledge/standards/02-architecture-standards.md) and
[testing](../../knowledge/standards/08-testing-standards.md) standards and the declarations in
[architecture.json](architecture.json) and [integration-tests.json](integration-tests.json).
Objectives: [slo.yaml](slo.yaml).
