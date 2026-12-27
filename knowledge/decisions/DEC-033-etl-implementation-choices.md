# DEC-033: Choices made while implementing PRD-015 to PRD-030, for review

## What

The choices that the ETL PRDs and their decisions leave open and that Claude made while implementing
them. The owner asked for the suggested option to be taken and recorded, so each entry is in force
until the owner changes it.

- Status: decided
- Conflict / relationship IDs: none unless an entry names one
- Opened: 2026-12-26
- Decided: 2026-12-26
- Decision maker: Claude, under the repository owner's instruction of 2026-12-26 below; not yet
  reviewed by the owner
- Supersedes / superseded by: none; adds to [DEC-030](DEC-030-etl-data-and-ai.md),
  [DEC-031](DEC-031-etl-approval-gaps.md) and [DEC-032](DEC-032-etl-platform.md)

## Why

The repository asks for the owner's decision before an unresolved choice is implemented. The owner
instructed on 2026-12-26: "Implement for prd 015-030. Go ahead with your suggestion then record your
decisions. Commit and push whenever a prd implementation is done".

This instruction covers choices of design and scope. It does not cover spending, publishing outside
this repository, using an account or credential, or deleting anything that is not the session's own.

## Where

`services/etl`, its deployment under `deploy/`, and whatever each entry names.

## When

One section per PRD, added with its implementation. Review any entry at any time; a changed choice
gets a new record that names the entry it replaces.

## How

Each entry gives the choice and what else was possible.

### PRD-015: foundation and source registry

| ID | Choice | Alternatives |
|---|---|---|
| 015-1 | Plain SQL through Spring's `JdbcClient`, with no object-relational mapper: later modules mostly move sets of rows | JPA, as in `factory` |
| 015-2 | The roles administrator, operator and reader are roles of the Keycloak client `etl-api` in the realm `factory`, each including the one below it; a token without any of them gets 403 | A table of role assignments in the service; a realm of its own |
| 015-3 | Vault runs beside the service with its file storage. On this machine the unseal key and root token lie in the same volume, so that the stack restarts without a person: this protects nothing against someone who can read the volume | Unsealing by hand after each start; Vault's development mode, which forgets every credential at a restart |
| 015-4 | The service signs in to Vault with an AppRole that may only read below `secret/etl/`. People write credentials with Vault's own command line | An endpoint that takes a credential, which FR-004 forbids storing or logging |
| 015-5 | A credential read from Vault is reused for 60 seconds, at most 5 minutes by configuration | Asking Vault on every use |
| 015-6 | A host listed by its exact name may lead to a private address, as FR-005 allows for the operator's list. A host that only a wildcard covers must lead to public addresses only | Refusing every private address, which shuts out sources inside the network |
| 015-7 | Disabling a source is a new version with `enabled: false`, so a disabled source keeps its history | Deleting it; a separate state outside the versions |
| 015-8 | `GET /v1/sources/{name}/credential` tells operators whether the credential can be read, and its version, never its value | Finding out when the first job fails |
| 015-9 | The settings that only one module needs (pagination, masking) are the source's `options`: up to 40 names with text values. A name that sounds like a credential is refused | A column per setting; free JSON |
| 015-10 | The database image is PostgreSQL 17 with pgvector from the start, because changing the image under existing data later changes its operating system and text ordering | `postgres:17-alpine` until PRD-029 |

### PRD-016: batch orchestrator

| ID | Choice | Alternatives |
|---|---|---|
| 016-1 | The orchestrator is the service's own: runs, leases and schedules in its PostgreSQL tables, as `factory` runs its steps, with Spring's cron parser. **[DEC-032](DEC-032-etl-platform.md) Q5 allowed the tables of Quartz and Spring Batch; neither library is used, so that exception is unused.** The rules of the PRD (one live run per source, one catch-up run, declared states, take-over within 2 minutes, runs waiting for each other) would have needed own tables beside those of the libraries | Quartz for schedules and Spring Batch for steps, as the architecture picture shows |
| 016-2 | A run consists of numbered steps. A step may run twice after a crash, so its output must be the same both times; its result is stored once, by the worker that holds the lease | One transaction over the output and the state, which object storage and Kafka cannot join |
| 016-3 | The lease lasts 60 seconds and is renewed every 15. A stopping container hands its runs back without using up an attempt; a silent worker uses up one, so a step that kills its workers ends after 3 | Waiting for the lease at every deployment |
| 016-4 | A run keeps the version of the source or job that it began with | Using changes in the middle of a run |
| 016-5 | A job that waits for others starts when the latest run of each has completed and it has not read that run yet. While the latest run of one is queued, running, failed or stopped, it waits | Reading the last completed run although a newer one failed |
| 016-6 | A failed run cannot be restarted once the job ran again, because it could move the cursor back. Backfills can | Allowing it and comparing cursors, which only each source's module understands |
| 016-7 | A disabled job misses its times; when it is enabled again it starts at the next one. After an outage each job gets one run | A catch-up run after enabling |
| 016-8 | The job kind `PROBE` does nothing but take steps. It lets operators and the tests of the deployed image check the orchestrator without a source | Testing only with real sources |
| 016-9 | All modules still run in one container; further containers come when a module needs one, from PRD-017 on | A separate orchestrator container now |

### PRD-017: batch extraction

| ID | Choice | Alternatives |
|---|---|---|
| 017-1 | A second container `etl-extractor` of the same image reads the sources; only it reaches the lake. Delivery deploys, rolls back and stops both together | The module inside the container `etl` |
| 017-2 | The lake is an own SeaweedFS with an own network. **It is not backed up**: it holds what the sources can give again, but the records as they were then, and sources that are gone, would be lost | Backing it up daily, which doubles its size on this disk; sharing the store of `factory` |
| 017-3 | A step reads one chunk of each partition, at most 32 MB of text or 5 minutes, and stores what each partition did at once. The date in the path is the day on which the run was requested, so a repeated step writes over the same names | One step per source, which repeats everything after a crash |
| 017-4 | The cursor holds the latest change and the fingerprints of the records of that moment. A record that changes again within the same moment is read again; beyond 150 records in one moment some are read twice, never missed | Asking for changes after the moment, which misses records |
| 017-5 | A source without a schema fails its run. The schema API belongs to the registry, so it stays when extraction is off | Accepting everything until a schema exists |
| 017-6 | The limit on requests is counted in the container. It holds because a source has at most one live run | A counter shared through the database |
| 017-7 | A pause that the source asks for is waited out up to 10 minutes, twice per page; a longer one fails the step, and the run can be restarted later | Holding a worker for an hour |
| 017-8 | Every REST or GraphQL source has a job, also without a schedule, so that operators can start it | A job only with a schedule, as after PRD-016 |
| 017-9 | The first source is prepared for the issues of `spring-projects/spring-boot`: public, active and in English. **It has not been read**: the machine that built this may not call other repositories, so it is tested with a stub that answers as GitHub does | Another public repository; only the address changes |
| 017-10 | Masking changes names after `@` and email addresses in the registered text fields. Names in plain words stay, as DEC-032 Q6 accepts | Recognizing names with a language model |

Measured for NFR-001 on 2026-12-26: 1 million records of 1 KB from a stub over HTTPS in 32 seconds, in one
partition. The test suite repeats it with 20,000 records. On the same day the deployed container was killed while
it read 200,000 records from a stub: another took the run over after the lease and stored every record once.

### PRD-018: event ingestion

| ID | Choice | Alternatives |
|---|---|---|
| 018-1 | A third container `etl-ingest` takes the events, on a port of its own; `etl` keeps the registry. **Both ports are open to this machine only**, so a real sender needs a hosted environment first | Events at the container `etl`, which then needs Kafka |
| 018-2 | Webhooks are signed as the open specification Standard Webhooks defines it (HMAC-SHA256 over ID, time and body), because no first sender is chosen. A sender with another scheme needs an adapter | A scheme of our own; that of one provider |
| 018-3 | The contract `api/asyncapi.yaml` in Git is the only source of topics and schemas. CI compares it with the version before, by [DEC-011](DEC-011-event-payload-checks.md) Q2; the service registers it in Apicurio and creates the topics. **A dataset of events therefore needs a release first**, and a source without a topic is refused | Registering schemas with the API, where no CI check sees them |
| 018-4 | The registry itself checks no compatibility: its rule disagrees with ours on additional fields, and two judges could block a start | Its `FORWARD` rule as a second check |
| 018-5 | Apicurio keeps its data in Kafka and has no sign-in, as Kafka has none ([DEC-010](DEC-010-sfpm-done-by-events.md) Q5): both are on the network `events` only | A database of its own |
| 018-6 | One client key per source. An own source for each client gives each its own rate, owner and switch | Several keys for one source |
| 018-7 | Only requests of a sender that proved who it is count toward its rate, so nobody else can use it up. The rate is counted per instance and starts anew each minute from the first request: at a turn of the minute up to twice the rate can pass | A limit per network address as well |
| 018-8 | An event that is no valid JSON is stored too, without a key; the processor sets it aside (PRD-019). MQTT messages that are not UTF-8 or above 1 MB can never be stored: they are counted, logged and acknowledged | Leaving them with the broker, where they block all later ones |
| 018-9 | After a message could not be stored, the MQTT session takes nothing more and is opened again, so the broker sends everything in order. One message at a time is stored | Storing in parallel, which loses the order |
| 018-10 | If one event of a batch is not confirmed, the whole batch is answered 503. The part that was stored is stored again when it is repeated | A Kafka transaction for each batch, which costs about a request more |
| 018-11 | With one broker, "all in-sync replicas" is one copy: a lost disk loses events. `etl.ingestion.replicas` sets more where there are more brokers | Three brokers on this machine |
| 018-12 | An event without the value of its ordering key gets its ID as key, so that repetitions meet in one partition, where the processor can drop them | No key, as the PRD does not say |
| 018-13 | Two libraries that Kafka's client brings, lz4-java and snappy-java, are pinned to newer versions, because its own have known vulnerabilities of level HIGH | Waiting for the next release of Kafka |
| 018-14 | The first datasets are synthetic: `orders` (webhook), `web-clicks` and `device-readings` (MQTT) | Waiting for real senders (DEC-032 Q7) |

Measured for NFR-001 on 2026-12-26 with the deployed container (2 CPUs), one broker and k6 on one machine: 500
requests per second for 60 seconds, 95% within 21 ms, none refused. With 1 CPU a container that just started missed
the objective for its first two minutes. AC-006 was tried on the contract itself: `check-api.sh` refuses the
removal of a required field of `orders` and accepts a new optional one.

### PRD-019: stream processing

| ID | Choice | Alternatives |
|---|---|---|
| 019-1 | A fourth container `etl-stream` runs Kafka Streams with its "exactly once" setting. Clean readers must read committed events only | A consumer with its own table of IDs in PostgreSQL, a transaction per event |
| 019-2 | An ID counts per source, and is compared within one partition. An event keeps its partition because its key is its ordering value, or its ID when it has none. **If a sender uses one ID for events with different keys, both are kept** | Sorting the events by ID first, which loses their order |
| 019-3 | The first event with an ID counts, even if a later one with this ID holds something else. An event without an ID is never dropped | Comparing the contents |
| 019-4 | An event that is refused does not use up its ID, so a corrected one may carry it | New IDs for corrected events |
| 019-5 | A reference dataset is an event dataset whose clean topic keeps the latest event of each key. The first is `devices`, for `device-readings`. The contract declares the enrichment, one per dataset | A table in PostgreSQL; an API for reference data |
| 019-6 | An event whose reference is missing goes on without it and is counted | Holding it back, which holds up the events behind it; a dead letter |
| 019-7 | Times are the fields with `format: date-time`, also in nested objects. One without an offset from UTC is refused | Reading it as UTC, which guesses |
| 019-8 | The dead-letter topics have one partition, so an offset names a letter. Its headers never hold values of the event; the event itself is there unchanged, for 7 days | The place in the raw topic as name, which is gone after 3 days |
| 019-9 | A replay goes through the raw topic again, so it is checked and enriched as any event, and comes after later events with its key. Each letter can be replayed once; one that fails again is a new letter | Writing the corrected event to the clean topic directly |
| 019-10 | Operators may read dead letters with their contents, since they correct them | Administrators only |
| 019-11 | The group `org.apache.kafka` joins the approved dependencies, for the library Kafka Streams, which has the version of the client that the service uses already | Apache Flink, a cluster of its own |
| 019-12 | The native library of the state store (RocksDB) is part of the image, and the container does not start without it. By default it unpacks itself to `/tmp`, where our containers may not run anything | Allowing programs in `/tmp`; unpacking to the volume of the state |
| 019-13 | Added with PRD-020: a guard around the state store. In Kafka Streams 4.4.0 the store of a dataset without events counts as corrupted at each opening, and the repair starts a rebalance that opens it again: in a test the partitions of other datasets stood still for more than 90 seconds. The guard tells Kafka Streams that an empty store is as good as new | Kafka Streams 4.3 with the client 4.4; its new transactional stores; waiting for a fix |

Measured for NFR-001 in the test suite on 2026-12-26: 1,000 events per second for 20 seconds, more than 95%
clean within 5 seconds. Another test kills one of two instances while 20,000 events are processed: every event
is clean once and in the order of its key, within 2 minutes. In a deployed stack the
container was killed while 30,000 events arrived at 1,000 per second: 29 seconds later all were clean, each once
and in order. **Not measured: restoring the IDs of a full day at
1,000 events per second (86 million) from Kafka**, which a new instance without the volume has to do.

### PRD-020: change data capture

| ID | Choice | Alternatives |
|---|---|---|
| 020-1 | Debezium runs in Kafka Connect, in a container `etl-connect` with an image of its own that is checked, signed and rolled back with the service | Debezium inside the service, which would keep positions itself |
| 020-2 | The worker is put together from Maven artifacts on the base image of our services, because the official image `apache/kafka` fails the vulnerability gate. **The broker of the deployment still runs that official image, which no check covers** | The official image with an exception |
| 020-3 | The API of Kafka Connect has no sign-in, and whoever reaches it can read any credential of a captured source. Only `etl-ingest` shares its network | A proxy with a password in front |
| 020-4 | Kafka Connect may read only credentials below `etl/captures/`; a source whose credential lies elsewhere is refused | The rights of the service, which reach every credential |
| 020-5 | Which tables, columns, topics and streams are read is in a reviewed file per source (`resources/captures`), so **a new capture needs a release**. All settings that matter for security are set in code and not in the file | Complete connector configurations as files; settings through the API |
| 020-6 | The service refuses a database user that may do more than replicate and read what is listed, every 15 seconds and not only at the start | Trusting the runbook |
| 020-7 | The administrator of the database creates the publication. The slot is never removed by the service, also not when a source is disabled: that would lose changes | Removing it, which protects the database but forgets the position |
| 020-8 | A change is a clean event with `operation`, `changedAt` and `row`; a deleted row has only its key. A value that PostgreSQL did not send is left out | The format of Debezium as it is |
| 020-9 | The topics of a partner's Kafka are read with MirrorMaker's connector over TLS and SCRAM-SHA-512; nothing is written to the partner | Reading with our own consumer |
| 020-10 | **A Kinesis stream is read again from its beginning after each restart**, because the connector of Apache Camel stores no position. Repetitions within 24 hours are dropped; with a longer retention of the stream, older events come twice | The connector of Lenses or AWS, whose licenses or state in DynamoDB do not fit |
| 020-11 | **MySQL is not captured yet.** Debezium needs a driver under a license that our gate refuses: [DEC-035](DEC-035-mysql-driver-license.md) asks the owner. The settings are written and tested without a server | Accepting the license without asking |
| 020-12 | Alerts that are no objectives are in `alert-rules.yaml` with tests. Nobody is notified until PRD-023 | Waiting for PRD-023 |
| 020-13 | Synthetic sources `shop-db`, `acme` and `market` show the three kinds; none is registered | Waiting for a real source |

Tried by hand on 2026-12-26: with the image itself in place of the worker of the tests, all captures of the test suite
work; with the capture stopped and 5.3 GB written to the database, `kbi.etl.cdc.slot-retained` exceeded the
limit of the alert (NFR-002), whose rule is tested with `promtool`; a changed checksum of one library stops the build (AC-006).

The fuzzing of this PRD found an error of PRD-015: an invalid option whose name holds a quote was answered 500. It is
answered 400 now.

Known limits: if the first snapshot is interrupted, it starts again, and a row deleted in between is not reported as
deleted. The snapshot of a large table has not been measured.

### PRD-021: lakehouse and transforms

| ID | Choice | Alternatives |
|---|---|---|
| 021-1 | The service writes the log of its Delta tables itself, in the oldest format (reader version 1, writer version 2) and with a conditional put of the object storage, so that only one of two writers wins. **DEC-032 names Delta Lake: the format is Delta, the writer is ours.** Tests read the tables with Delta's own library | The library of Delta, which needs a Hadoop file system and a separate lock for S3, and twice: in the service and in Spark |
| 021-2 | An engine is given files and SQL and gives back new files. Loading, merging, building, versions and restoring exist once, for both engines | A Spark program for each dataset, with a second implementation of the merge |
| 021-3 | The transform worker uses DuckDB inside the container `etl-transform` | A cluster for amounts that fit into one process |
| 021-4 | Spark runs in local mode in a container of its own with 1.5 GB, asked over HTTP with a password. A cluster needs another master and no other code | A cluster on one machine; starting containers through the Docker socket |
| 021-5 | The deployment gives `shipments` to Spark, so that both engines are in use; all other datasets stay in the worker | Spark for none, where nobody notices when it breaks |
| 021-6 | Events come into the lake from Kafka every two minutes or 32 MB. The position is stored in the table with the events, so each event is there once | Kafka Connect with an S3 connector, whose files can repeat events |
| 021-7 | Bronze holds batches and events in one table for each dataset, with the text as it came and the reason why an event is invalid | One table for each source |
| 021-8 | Of two rows with a key the one with the later `latest-by` wins; with the same time, the first to arrive. A deletion is applied when it is merged and leaves no trace, so **a row that arrives after its deletion, with an earlier time, comes back** | Keeping deleted keys, which works against erasure (PRD-023) |
| 021-9 | A gold table reads the silver table of its own dataset only and is built anew after each change | Joins of datasets here; they belong to the warehouse (PRD-022) |
| 021-10 | Gold tables of seven synthetic datasets show the ways to define one; no real reader exists yet | Waiting for a reader |
| 021-11 | A restored silver table gets what arrives afterwards; what was merged in between needs a backfill of those days | Merging it again at once, which brings the error back |
| 021-12 | Versions stay for 8 days. A tidy run once a day removes files that no kept version needs | Cleaning by hand |
| 021-13 | The jobs `transform-…` are created by an administrator, as the extraction jobs are | Jobs that appear with a release |

Tried by hand on 2026-12-26: twelve writers of one version at the same time gave one winner on SeaweedFS; one million
rows were written in 2.2 seconds with DuckDB, and 500 000 rows went through Spark over the object storage in 3.4 seconds
after a first job of 11.9 seconds. NFR-001 (30 minutes) and NFR-002 (10 minutes) hold in the tests with small
amounts; **they have not been measured with the volumes of DEC-031**, nor has a silver table with more than one
million rows.

Known limits: the pins of newer libraries under Spark replace versions with 25 known vulnerabilities, and only
what this service uses of Spark is tested with them. Bronze and raw files are not removed before PRD-023.

### PRD-022: warehouse and marts

| ID | Choice | Alternatives |
|---|---|---|
| 022-1 | The warehouse is a PostgreSQL server of its own, `etl-warehouse`, on a network that only its users join | A database in `etl-db`: a long query or a full disk would stop the orchestrator too |
| 022-2 | The module runs in `etl-transform`; there is no further Java container | A container `etl-sink`, about 400 MB of memory for a reader of topics |
| 022-3 | All clean events are in one table `raw.event` with the event as `jsonb`; staging gives columns to them. Its key has the time of receipt, so staging and not the table drops a sender's repetition | A table for each dataset, which a new field of a source would break |
| 022-4 | A null character in a text becomes U+FFFD, because PostgreSQL cannot store it | Leaving the event out |
| 022-5 | The service copies the gold tables that are marked `warehouse: true`, and only versions that are new | Foreign tables on the lake, which need an extension and let a mart fail with the storage |
| 022-6 | dbt Core 1.12 in a container that builds when it is asked, with one password. Its packages are pinned by hash and only wheels. `dbt-core-experimental-parser` is left out: it downloads a program of 176 MB when it is installed, for an option that is not used. dbt 2 is out, and is a program of its own | A container for each run, which needs the Docker socket; dbt 2 |
| 022-7 | dbt builds in `marts_next`; the server moves a mart to `marts` when its own tests and those of what it reads pass, each in a transaction of its own | All marts or none, where one bad mart holds up the others |
| 022-8 | A mart that is refused fails the run, which is tried three times, and an alert comes from a gauge that stays until a build passes | A run that is complete although a mart is not |
| 022-9 | The first marts: `orders_by_day` from the lake; `order_deliveries` and `customer_changes` from the last 30 days. `customer_name` is marked RESTRICTED for PRD-024 and PRD-026. Limits for their age: 3 hours, with a build each hour | Marts that wait for the dashboards |
| 022-10 | The reader has `statement_timeout`, which it could raise itself; so the service also stops queries of any role but its own after 60 seconds | Only the setting of the role |
| 022-11 | The disk limit is 20 GB, measured as the size of the database. The warehouse is not backed up: gold tables fill it again, and events come again from Kafka for 3 days | A quota of the file system, which Docker volumes do not have |
| 022-12 | An administrator creates the job `build-marts`, as with 021-13 | A job that appears with a release |
| 022-13 | The image check now also scans the Python packages of an image and their licenses. It looked only at packages of the operating system before | Python packages that no gate sees |
| 022-14 | The Semgrep rule against passwords in YAML knows dbt's `{{ env_var('NAME') }}` as a placeholder, only as the whole value and without a default | An ignored finding, or a profile that the server writes where the rule does not look |

Tried on 2026-12-26: a build of all marts with 14 tests takes 6 seconds with a few rows. NFR-001 (60 seconds) and
NFR-002 (30 minutes) hold in the tests with small amounts; **they have not been measured with the volumes of
DEC-031**. The image of dbt has 51 known vulnerabilities of the level HIGH in Debian's Python and its libraries,
none with a fixed version, so the gate reports them and passes.

### PRD-023: data quality and retention

| ID | Choice | Alternatives |
|---|---|---|
| 023-1 | The rules are in the reviewed file of each dataset and are checked by the transform, between silver and gold | A tool such as Great Expectations, a further runtime for four kinds of rules |
| 023-2 | A run of a source that is incomplete or has a key twice is not loaded at all, and stays out. A new run mends it | Loading the last of the repeated records |
| 023-3 | While a blocking rule is broken, dbt leaves out the marts that read events of the dataset, and the run of the marts is still complete. Marts from gold tables go on with the last good version | Failing the run, which sends the owner two alerts |
| 023-4 | The service measures each condition itself and shows it as a gauge with dataset and owner; the rules in Prometheus only compare | Exporters for Kafka and PostgreSQL, which know no owners |
| 023-5 | Alertmanager sends mails. The owner of a dataset is the address; `@name` becomes an address of an example domain, and Mailpit catches all of them | Slack, which needs a workspace and a secret; it is described in the configuration |
| 023-6 | An alert `EtlJobFailed` for every kind of job replaces `EtlTransformFailed`, the rule `complete-run` replaces `EtlBatchRefused`, and a capture is reported after 2 minutes and not 10, to keep NFR-001 | Keeping both |
| 023-7 | An event is overdue after 2 minutes, for the lake after 5, because it is written there every 2 minutes. A consumer that never took an event is not reported | A limit on the number of events, which says little about time |
| 023-8 | The lineage of a table is in its log: the runs with their source versions, and topics with offsets. It is kept for 400 days in each version | A lineage server such as Marquez |
| 023-9 | Every store has a `StoreKeeper`; `stores.yaml` declares the stores with their volumes. A test compares it with `compose.yaml`, and the service compares it with its keepers when it starts | A list that people keep by hand |
| 023-10 | Received records stay for 30 days in files, in bronze tables and in the warehouse. Typed and gold tables stay until the dataset is retired, because the PRD names no other time for them | 30 days for all, which empties the gold tables |
| 023-11 | Once an hour the service moves the beginning of the topics to their retention, because Kafka itself deletes whole segments only | Smaller segments, with many more files |
| 023-12 | An erasure rewrites the files with the person and deletes the old ones at once, so older versions with that person cannot be restored. Kafka is waited for | Encryption with a key for each person, which every reader would need |
| 023-13 | A request is searched for once a day until a search finds nothing anywhere, about 8 days. Then the identifier is deleted; until then `etl-db` holds it | Only the hash, with which nobody can search |
| 023-14 | A received record that broke its contract is erased if it has the identifier anywhere in its text. An identifier has no quotes, spaces or backslashes | Leaving such records until they expire |
| 023-15 | Deletion only reports until the owner turns `etl.data-quality.delete` on, a week after the delivery | Turning itself on after a week |
| 023-16 | The audit trail is never deleted; the 365 days of NFR-003 are read as the least | Deleting it after 365 days |

Known limits: the last 5 backups of `etl-db` hold the identifiers of requests that were open. A source that still has
the person sends them again. An erasure reads every file of the tables concerned; **its time has not been measured with
the volumes of DEC-031**. Of the conditions of AC-002, a failed job is followed to the mailbox in the deployed stack;
the others are tested up to their gauge, and from the gauge to the alert and its end.

### PRD-024: data API

| ID | Choice | Alternatives |
|---|---|---|
| 024-1 | The API reads the marts where dbt publishes them. DEC-030 Q1 A describes PostgreSQL copies of marts for services; since the marts are in PostgreSQL already (022-1), there is no second copy | A copy in a further database, which would be older and need its own deletion |
| 024-2 | One file, `datasets.yaml`, says what is published, and one program serves all of it, with a path of its own in the contract for each dataset. Tests compare the file with the marts, the gold tables and both contracts | A controller and classes for each dataset |
| 024-3 | A role `etl_api` of the warehouse reads marts and copies of gold tables and nothing else. The service itself decides which client sees which dataset | A database role for each client |
| 024-4 | Scopes are named `dataset:<name>` and `dataset:<name>:restricted`. The owner adds them to a client in Keycloak | Roles, which are for people here |
| 024-5 | GraphQL has a schema for each set of rights, so a hidden dataset or field is unknown in every answer, suggestions and introspection included | One schema that answers "forbidden", which tells that the field exists |
| 024-6 | The limit of 8 levels also holds for introspection. The usual query of GraphQL tools has more, so they need the file `schema.graphqls` | An exception for introspection |
| 024-7 | The cost of a query is the size of its pages times the fields, at most 2,000 | Counting time, which is known only afterwards |
| 024-8 | A refused GraphQL query gets HTTP 200 with `errors`; a warehouse that does not answer gives 503 in both APIs | Other statuses for GraphQL, which its clients seldom read |
| 024-9 | Filters compare for equality only, on columns that the file names, and never on a restricted one | Ranges and sorting, when a client needs them |
| 024-10 | The limit of 600 requests counts calendar minutes for each client, in the memory of the one container | Counting in a shared store, once there are more containers |
| 024-11 | A query in the warehouse is stopped after 2 seconds, and the client gets 503 | A longer wait, which keeps connections busy |
| 024-12 | The gate for contracts compares GraphQL schemas too, with graphql-js; a removed field fails | graphql-inspector, a larger package around the same comparison |
| 024-13 | The data API has SLOs of its own, 99.5% without errors and 95% within 500 ms, because the many events of senders would hide it in those of the service | Only the SLOs of the service |
| 024-14 | GraphQL Java alone runs the queries, in the version that Spring Boot names; it is a new approved group of dependencies | Spring for GraphQL, which has one schema for all clients (024-5) |

NFR-001 (500 ms) holds in the test that reads 1,000 records in 10 pages; **it has not been measured with the volumes
of DEC-031** or with many clients at once.

### PRD-026: dashboards, analytics and data sharing

This PRD came before PRD-025, because both need the shares and the sign-on of people.

| ID | Choice | Alternatives |
|---|---|---|
| 026-1 | The directory is LLDAP 0.6.4: small, and with a page for the owner. It is an image that is run and not changed (GPL-3.0) | OpenLDAP or 389 Directory Server, which are managed with LDIF files; FreeIPA, which is far larger |
| 026-2 | Membership in the group `people` is what enables a person, because LLDAP has no other switch. Keycloak, Metabase and the warehouse look for members only | An attribute that each of the three would have to know |
| 026-3 | Keycloak reads the directory and writes nothing to it. The accounts of factory in Keycloak stay as they are | Moving all people into the directory now |
| 026-4 | `scripts/people_access.py` sets up the directory, Keycloak and Metabase after each delivery, also in a realm that exists. The realm file of factory is unchanged | More steps by hand in the runbook |
| 026-5 | Metabase is the open source edition 0.66 (AGPL-3.0), an image that is run and not changed, with 1.5 GB of memory. With 1.25 GB it was killed | Superset or Grafana; DEC-030 chose Metabase |
| 026-6 | One mart, `business_metrics`, has a row for each metric, day and currency. Each metric is a part of its SQL and is described in words in `marts.yml` | The semantic layer of dbt, whose server needs an account at dbt Labs; metrics of Metabase, which notebooks cannot read |
| 026-7 | `gross_revenue` counts every order that is not `CANCELLED`, on the day of its latest change. **The owner should confirm this definition** | Only orders that were paid or shipped; the day of the order, which the gold table does not have |
| 026-8 | Dashboards and analysts read the marts without their restricted columns; dbt grants the others column by column | Leaving out a whole mart with one restricted column |
| 026-9 | Analysts are named in the configuration and sign in to PostgreSQL with their password of the directory. Their schema belongs to the service | A shared role for all analysts; passwords of their own |
| 026-10 | A workspace may take 1 GB and a query or transaction 60 seconds. PostgreSQL has no limit for space, so the service measures every 10 seconds and takes the right to write away; an analyst can go over the limit in between | A database or a disk for each analyst |
| 026-11 | A workspace holds tables only. A view on a mart would keep dbt from replacing it | Refreshing marts in place, which readers would see half done |
| 026-12 | Tables of analysts are deleted after 30 days, like the data they were copied from (PRD-023). For the erasure of a person the service looks for the identifier as a whole word in every row; **a copy that hides it, such as a hash, is found by nobody** and ends with its 30 days | Forbidding copies |
| 026-13 | A live board counts the events of the last hour in the memory of the service and reads them from Kafka again after a start, with a consumer group of its own that Kafka forgets after a week. The page asks every 2 seconds | Kafka Streams with a store; WebSockets |
| 026-14 | The service changes scopes with a client that may manage every client of the realm, as factory has one (DEC-025). Keycloak's finer permissions need a feature that is off | Only commands for the owner, who would have to end shares on time |
| 026-15 | A share without its file has ended, and one that was revoked never comes back | Deleting shares through the API, without a review |
| 026-16 | Who read what is counted for each client, dataset and minute, and kept for 400 days, so that a year's share can be looked at after it ended. A request fails when it cannot be logged | A line for each request; log files, which are not kept |
| 026-17 | The port of the warehouse is open on this machine for notebooks. Notebooks run on the analyst's machine; there is no JupyterHub | JupyterHub, a further service with its own access |
| 026-18 | Metabase, the directory and Vault speak no TLS inside the deployment's own networks, like all containers here | Certificates for each container |

Neither the directory nor Metabase is backed up, and their images are not scanned by the vulnerability gate, which
checks only images that this repository builds.

## Trade-offs

Going on without asking finishes the milestones sooner; a choice the owner rejects later has to be
reworked, possibly after later milestones built on it.

## Anti-patterns

- Reading an entry as the owner's own decision before they have reviewed it.
- Using this record to cover an action outside its instruction, such as publishing or spending.

## Verification

Each PRD's implementation tests the behavior its entries describe. The owner has not reviewed the
entries yet.
