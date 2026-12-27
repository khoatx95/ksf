# etl runbook

For the local deployment on Docker Compose ([deploy/local](../../deploy/local/README.md)).

## Overview

| Part | Address | Data |
|---|---|---|
| `etl` | `http://127.0.0.1:18120` | none of its own |
| `etl-extractor` | no published port | none of its own; the same image as `etl` |
| `etl-ingest` | `http://127.0.0.1:18121`, only `/v1/events/…` | none of its own; the same image as `etl` |
| `etl-stream` | `http://127.0.0.1:18122`, only `/v1/dead-letters/…` | volume `kbi-local_etl-stream-data`: the IDs of 24 hours, with a copy in Kafka |
| `etl-connect` (Kafka Connect) | only `etl-ingest` reaches its API | none of its own: settings and positions are in Kafka, topics `etl-connect-…` |
| `etl-transform` | `http://127.0.0.1:18123`, `/v1/tables/…`, `/v1/quality-results`, `/v1/erasures`, `/v1/shares/…`, `/v1/live-boards/…` and the page `/boards/` | volume `kbi-local_etl-transform-data`: files during a run; the same image as `etl` |
| `etl-data-api` | `http://127.0.0.1:18124`, only `/v1/datasets/…` and `/v1/graphql` | none of its own; the same image as `etl` |
| `etl-spark` | only `etl-transform` reaches it, with a password | volume `kbi-local_etl-spark-data`: files during a job |
| `directory` (LLDAP) | `http://127.0.0.1:18170` | volume `kbi-local_directory-data`: the people with their passwords, hashed |
| `metabase`, `metabase-db` | `http://127.0.0.1:18130` | volume `kbi-local_metabase-db-data`: dashboards, and no data of the marts |
| `etl-warehouse` (PostgreSQL) | `127.0.0.1:15433`, for analysts | volume `kbi-local_etl-warehouse-data`: the marts and what they are made of |
| `etl-dbt` | only `etl-transform` reaches it, with a password | none |
| `kafka` | `127.0.0.1:19094` | volume `kbi-local_kafka-data`: the events of the last 3 days, and dead letters of 7 |
| `apicurio` (Apicurio Registry) | only containers on the network `events` reach it | in Kafka, topic `kafkasql-journal` |
| `etl-lake` (SeaweedFS) | only `etl-extractor`, `etl-transform` and `etl-spark` reach it | volume `kbi-local_etl-lake-data` |
| `etl-db` (PostgreSQL with pgvector) | only the containers of etl reach it | volume `kbi-local_etl-db-data` |
| `vault` (HashiCorp Vault) | only the containers of etl reach it | volume `kbi-local_vault-data`, with its unseal key |
| `alertmanager` | `http://127.0.0.1:19093`; its mails are at `http://127.0.0.1:18025` | volume `kbi-local_alertmanager-data`: silences and what was sent |
| `keycloak` | `http://127.0.0.1:18180`, realm `factory` | shared with `factory` |

## Start and stop

```sh
python3 scripts/deliver-local.py etl                                 # deploy the committed version
docker compose -f deploy/local/compose.yaml stop etl-ingest etl-connect etl-stream etl-extractor \
  etl-data-api etl-transform etl-spark etl-dbt etl-warehouse etl \
  apicurio kafka etl-lake vault                               # stop, keeping the data
docker start kbi-local-etl-db-1 kbi-local-vault-1 kbi-local-keycloak-1 \
  kbi-local-etl-lake-1 kbi-local-kafka-1 kbi-local-apicurio-1 \
  kbi-local-etl-1 kbi-local-etl-extractor-1 kbi-local-etl-ingest-1 \
  kbi-local-etl-stream-1 kbi-local-etl-connect-1 \
  kbi-local-etl-warehouse-1 kbi-local-etl-dbt-1 \
  kbi-local-etl-spark-1 kbi-local-etl-transform-1 kbi-local-etl-data-api-1   # start again
```

To change a setting of the deployed version, follow
[the runbook of factory](../factory/RUNBOOK.md#change-settings) with `etl` in place of `factory` and the
variables that begin with `ETL_`.

### First use: give people access

1. In the Keycloak console, realm `factory`, open the person under **Users**.
2. Under **Role mapping**, assign the role `administrator`, `operator` or `reader` of the client
   `etl-api`.
3. The person signs in with the client `etl-cli` (device authorization grant) and uses the access token.

People of the directory can sign in as well; Keycloak shows one after searching for the name.

### Add or remove a person

1. Open `http://127.0.0.1:18170` and sign in as `admin`. The password is in the Keychain:
   `security find-generic-password -s kbi-local/DIRECTORY_ADMIN_PASSWORD -w`.
2. Create the user with an email address, a first and a last name (Keycloak needs all three) and a password.
3. Add the user to the group `people`. From now on the person can sign in to Metabase and Keycloak.
4. For the live boards, [give the person a role](#first-use-give-people-access).

To lock a person out, take them out of the group `people`. New sign-ins fail at once everywhere, and Keycloak renews no
session. **A session at Metabase goes on for up to 8 hours**: to end it now, sign in to Metabase as
`admin@kbi.example` (`kbi-local/METABASE_ADMIN_PASSWORD`) and deactivate the person under **Admin settings**, **People**.

### Give an analyst a workspace

1. Add the person to the directory, with a name of lowercase letters, digits, `.` and `-`.
2. Add the name to `ETL_SHARING_ANALYSTS` in `scripts/deliver-local.py`, separated by commas, and deliver.
3. The analyst signs in to the database `warehouse` at `127.0.0.1:15433` with the password of the directory. Tables
   without a schema in their name go to the workspace.

Take the name out and deliver to end it. The tables are deleted when they are 30 days old.

### A workspace is full

The workspace takes more than 1 GB (`kbi_etl_workspaces_used_ratio` is above 1). Its running query was stopped, and
the analyst can read, empty and delete rows, but not write. Within 10 seconds after `truncate` or after the service's
owner dropped a table, writing works again. Deleted rows free their space only after a vacuum, so prefer `truncate`.

### Add a share

1. In the Keycloak console, realm `factory`, create the client of the recipient as for
   [a client of the data API](#add-a-client-of-the-data-api), without step 4. `pretend-partner` is there already.
2. Add a file to `src/main/resources/shares`, have it reviewed and deliver. `ReviewedSharesTest` refuses one that is
   too long or has a restricted column.
3. `GET /v1/shares` shows it as active; the recipient has its rights within a minute. Give it the client's secret, from
   the tab **Credentials**.

### End a share

`POST /v1/shares/{name}/revocations` as an administrator. The scopes are gone at once, and tokens that the recipient has
work for 5 minutes at most. A revoked share never comes back; for a new one, use another name. Then remove its file.

### A share cannot be applied

The alert `EtlSharesNotApplied`: the rights of a recipient could not be changed, so **an ended share may still work**.

- The log of `etl-transform` says `The rights of a recipient cannot be changed`: Keycloak is away or refuses the client
  `etl-provisioner`. Deliver again to renew its secret and its role. Until then, disable the recipient's client by hand.
- Nothing in the log: the client that a share names does not exist. Create it.

### Upgrade a realm created before etl

Keycloak imports the realm only when it does not exist. For an existing one, add by hand in the console:

1. The client `etl-api`, with the client roles `reader`, `operator` and `administrator`.
2. The public client `etl-cli` with only the device authorization grant, and in its dedicated scope an
   **Audience** mapper with the custom audience `etl-api`, in the access token.

### Add a client of the data API

In the Keycloak console, realm `factory`:

1. Under **Client scopes**, create `dataset:<name>` for each dataset the client may read, if it is not there yet, with
   **Include in token scope** on. `dataset:<name>:restricted` adds the restricted columns: give it only to clients that
   need them. The names are in [datasets.yaml](src/main/resources/datasets.yaml).
2. Create a client with **Client authentication** and **Service accounts roles** on, and every other flow off.
3. In its dedicated scope, add an **Audience** mapper with the custom audience `etl-api`, in the access token.
4. Under its **Client scopes**, add those of step 1 as **Default**. Give it no role of `etl-api`: the scopes are enough,
   and a role would let it read the registry of sources too.

`GET /v1/datasets` with a token of the client shows what it can read. To take a right away, remove the scope; tokens
that it already has work until they expire.

### Add or rotate a source's credential

The command reads the value from the keyboard, so it is not on a command line of this machine:

```sh
docker exec -it kbi-local-vault-1 sh -c 'export VAULT_ADDR=http://127.0.0.1:8200
  VAULT_TOKEN=$(sed -n "s/^Initial Root Token: //p" /vault/file/keys); export VAULT_TOKEN
  read -rsp "Value: " value; echo
  printf "%s" "$value" | vault kv put secret/etl/sources/orders token=-'
```

The source names the path without the engine: `"credentialPath": "etl/sources/orders"`. A new value is in
use within 60 seconds. `GET /v1/sources/{name}/credential` shows the version the service reads.

### Allow another host

Set `ETL_SOURCES_ALLOWED_HOSTS` to the whole list, separated by commas. Prefer exact names: a name such
as `*.example.com` accepts every host of that domain that has public addresses.

### Read the issues of a GitHub repository

The first source ([DEC-032](../../knowledge/decisions/DEC-032-etl-platform.md) Q3): the issues of one
public repository, without the people in them. Any public repository works; DEC-033 017-9 proposes
`spring-projects/spring-boot`. As an administrator:

1. Store a GitHub access token without any permission at `etl/sources/github-issues`, field `token`, as
   above. Without a token GitHub allows 60 requests an hour, and `auth` and `credentialPath` go away.
2. `POST /v1/sources` with

   ```json
   {"name": "github-issues", "definition": {
     "type": "REST_API", "dataset": "github-issues", "schedule": "17 * * * *", "owner": "data",
     "endpoint": "https://api.github.com/repos/spring-projects/spring-boot/issues?state=all&sort=updated&direction=asc",
     "credentialPath": "etl/sources/github-issues", "classification": "INTERNAL", "enabled": true,
     "orderingKey": "number",
     "options": {"auth": "bearer", "pagination": "link", "page.size-param": "per_page",
       "changes.field": "/updated_at", "changes.param": "since", "rate.per-minute": "60",
       "personal.fields": "/user,/assignee,/assignees,/closed_by,/milestone/creator",
       "masked.fields": "/title,/body"}}}
   ```

3. `PUT /v1/sources/github-issues/schema` with

   ```json
   {"type": "object", "required": ["id", "number", "title", "state", "created_at", "updated_at"],
    "properties": {"id": {"type": "integer"}, "number": {"type": "integer"},
      "title": {"type": "string"}, "body": {"type": ["string", "null"]},
      "state": {"enum": ["open", "closed"]}, "comments": {"type": "integer"},
      "created_at": {"type": "string"}, "updated_at": {"type": "string"},
      "closed_at": {"type": ["string", "null"]}, "user": false}}
   ```

   `"user": false` refuses a record that still names its author.

### Take the events of a sender

1. The dataset needs a topic in [api/asyncapi.yaml](api/asyncapi.yaml): add a channel, a message and a
   schema, and deliver. The synthetic datasets `orders`, `web-clicks` and `device-readings` have one.
2. Store the credential, as above. A signing key for webhooks and a key for clickstream:

   ```sh
   docker exec -it kbi-local-vault-1 sh -c 'export VAULT_ADDR=http://127.0.0.1:8200
     VAULT_TOKEN=$(sed -n "s/^Initial Root Token: //p" /vault/file/keys); export VAULT_TOKEN
     head -c 24 /dev/urandom | base64 | tr -d "\n" | vault kv put secret/etl/sources/shop signing_key=-
     vault kv get -field=signing_key secret/etl/sources/shop'
   ```

   Give the value to the sender over a safe way. For an MQTT broker store `username` and `password`, and add
   its host to the allowed hosts.
3. `POST /v1/sources`, for example

   ```json
   {"name": "shop", "definition": {"type": "WEBHOOK", "dataset": "orders", "owner": "data",
     "classification": "CONFIDENTIAL", "enabled": true, "orderingKey": "orderId",
     "credentialPath": "etl/sources/shop"}}
   ```

A sender on another machine cannot reach `127.0.0.1:18121`: that needs a hosted environment or a proxy with
TLS in front, which this deployment has not.

**Rotate a key:** store the new value, then give it to the sender. The old one stops to work within 60
seconds, and what the sender signs with it until then is refused with 401.

**Stop a sender:** change the source to `"enabled": false`; it is refused within 5 seconds.

### Capture the changes of a PostgreSQL database

1. Add `src/main/resources/captures/<source>.yaml` with the tables and columns, as `shop-db.yaml` does, and the
   dataset with `x-change-log` to [api/asyncapi.yaml](api/asyncapi.yaml). Have both reviewed, and deliver.
2. The administrator of the database needs `wal_level=logical` and TLS, and creates a user that can only replicate
   and read the listed columns, and a publication named `etl_` plus the source with `_` for `-`:

   ```sql
   create user etl_reader with login replication password '…';
   grant usage on schema public to etl_reader;
   grant select (customer_id, name, email, city, updated_at) on public.customers to etl_reader;
   create publication etl_shop_db for table public.customers;
   alter system set max_slot_wal_keep_size = '20GB';
   ```

   The last line protects the database: beyond that size it drops the log that the slot keeps. The capture then
   has to start again with a snapshot. Columns that are masked must be granted as well.
3. Store the credential below `etl/captures/`, the only place that Kafka Connect may read:

   ```sh
   docker exec -it kbi-local-vault-1 sh -c 'export VAULT_ADDR=http://127.0.0.1:8200
     VAULT_TOKEN=$(sed -n "s/^Initial Root Token: //p" /vault/file/keys); export VAULT_TOKEN
     vault kv put secret/etl/captures/shop-db username=etl_reader password=-'
   ```
4. Add the host to the allowed hosts, then `POST /v1/sources` with the type `POSTGRESQL`, the endpoint
   `postgresql+tls://db.example.com:5432/shop`, the dataset and `"credentialPath": "etl/captures/shop-db"`.

`docker logs kbi-local-etl-ingest-1` tells within 15 seconds why a source is refused.

### Mirror the stream of a partner

As above, without the steps in a database. A `PARTNER_KAFKA` source has the endpoint
`kafka+tls://broker.partner.example:9093` and the credential `username` and `password` for SCRAM-SHA-512; nothing is written to the
partner's cluster. A `KINESIS` source has the endpoint of the region, such as
`https://kinesis.eu-central-1.amazonaws.com`, the option `region`, and the credential `access_key` and `secret_key`.

### Stop a capture

`"enabled": false` at the source, or `ETL_FEATURES_CHANGE_CAPTURE=false` for all of them, stops the connector
within 15 seconds. **The replication slot stays, so that the capture can go on without a gap, and the database keeps
its log until then.** If the capture will not go on, the administrator of the database removes the slot:

```sql
select pg_drop_replication_slot('etl_shop_db');
drop publication etl_shop_db;
```

After that, forget the position, or the connector looks for a slot that is not there:

```sh
docker run --rm --network kbi-local_etl-capture curlimages/curl -sS -X DELETE \
  http://etl-connect-admin:8083/connectors/shop-db/offsets
```

### A replication slot grows

`EtlReplicationSlotGrows`: a source database keeps more than 5 GB of its log for the capture, and its disk may
fill up.

1. Is the source disabled, or the flag off? Turn it on again, or remove the slot as above.
2. `docker logs kbi-local-etl-connect-1`: the connector cannot reach the database or Kafka, or it is slower than
   the changes. Once it reads again, the slot shrinks within minutes.
3. If the disk of the database is about to fill up, remove the slot. The changes since the last event are then
   replaced by a new snapshot; rows deleted in between are not reported.

### A source is not captured

`EtlCaptureDown`: a source is registered and enabled, but its connector has not run for 2 minutes.
`docker logs kbi-local-etl-ingest-1` names the reason:

| Message | Action |
|---|---|
| `its user may do too much` | The user may read more than the file lists: take the right away. |
| `The host is not on the operator's list` | Add it to the allowed hosts. |
| `the source database cannot be asked` | Address, TLS certificate, user or password (`PostgreSQL answered 28P01`). |
| none of these | `docker logs kbi-local-etl-connect-1` shows the error of the connector. It is started again every 15 seconds. |

### Fill the tables of a dataset

Events reach the lake by themselves, every two minutes. The tables need a job for each dataset, which an
administrator creates once, here with a run every ten minutes:

```sh
curl -X PUT http://127.0.0.1:18120/v1/jobs/transform-orders -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"version":0,"kind":"TRANSFORM","enabled":true,
  "schedule":"*/10 * * * *","options":{"dataset":"orders"}}'
```

A job that depends on an extraction (`"dependsOn":["extract-…"]`) runs after it instead. `GET
http://127.0.0.1:18123/v1/tables/silver` shows the tables with their versions and rows.

### Restore a table

1. Stop its job, or the next run changes the table again: `PUT /v1/jobs/transform-…` with `"enabled":false`
   and the version that `GET` shows.
2. `GET /v1/tables/silver/orders/versions` lists the versions, each with its time. Those of the last 7 days
   can be restored.
3. `POST /v1/tables/silver/orders/restores` with `{"version":12}`. This is a new version with the content of
   the old one, so it can be undone the same way.
4. Remove the cause and turn the job on. It adds what arrives from now on, **not what was merged between the
   restored version and the restore**. To merge those days again, start a run with a backfill:
   `POST /v1/jobs/transform-orders/runs` with `{"backfill":{"from":"2026-12-25","to":"2026-12-26"}}`.

A gold table is built again whenever its silver table changes, so restore the silver table if that one is wrong.

### A job fails

`EtlJobFailed`: the last run of a job used up its three attempts. `GET /v1/jobs/{name}/runs` on `etl` shows the
`failure`; [Common failures](#common-failures) has those of extractions, [A mart is refused](#a-mart-is-refused)
those of the marts. After a failed transform the tables keep their last version, and other datasets go on:

| Failure | Action |
|---|---|
| a column `was removed`, or `was` one type `and is` another `now` | If the source is wrong, register the right schema. If the change is meant, name the column in `retired` or `types` of `src/main/resources/lakehouse/<dataset>.yaml` and deliver. |
| `The transform failed in DuckDB` | `docker logs kbi-local-etl-transform-1` |
| `The transform failed in Spark` | `docker logs kbi-local-etl-spark-1`; for `OutOfMemoryError` raise its memory limit in `compose.yaml`. |
| `Somebody else changed the table at the same time` | A restore met the run. The next attempt continues. |
| `The lake does not take or give data` | `docker logs kbi-local-etl-lake-1`. |

The alert ends with the next run that is complete, or when the job is turned off.

### A data rule is broken

`EtlDataRuleFailed`: the data of a dataset does not do what `src/main/resources/lakehouse/<dataset>.yaml` promises
under `quality`. `GET http://127.0.0.1:18123/v1/quality-results` shows what was measured. If the rule is `BLOCKING`,
gold tables and marts keep their last version until it is met. The log of `etl-transform` names the dataset and run.

| Rule | Meaning | Action |
|---|---|---|
| `rows` | The table has fewer rows than promised. | The source sent too little, or deleted its rows: look at its last runs or events. |
| `unique` | Rows of the table share a key. | [Restore](#restore-a-table) the version before and report it: the transform should not allow it. |
| `required` | Rows lack a value that is always there. | Correct the source; a later version of the row replaces the broken one. |
| `complete-run` | A file of a run in the lake is not the one that its manifest names, so the run was not loaded. | Read the period again with a backfill of the job `extract-…`. |
| `unique-in-run` | A run brought a key twice, so it was not loaded. | Correct the source, then start its job again. |

A run that was not loaded stays out for good. The last two rules are met again with the next good run of the source.

### Data is stale

`EtlDataStale`: no record of the dataset came within its limit `fresh`. Gold tables and marts still show the old
data. Look at the job of its source, or at `kbi_etl_events_received_total`. If the source rests on purpose, raise
`within` in the file of the dataset.

### Events wait too long

`EtlEventsOverdue`: events are in Kafka, but the consumer that the alert names has not taken them for minutes.

| Consumer | Look at |
|---|---|
| `etl-stream` | `docker logs kbi-local-etl-stream-1` |
| `etl-lakehouse`, `etl-warehouse` | `docker logs kbi-local-etl-transform-1` |

A consumer that is only slow catches up by itself: compare the number of the alert after some minutes.

### The data API fails or is slow

`EtlDataApiAvailability` or `EtlDataApiLatency`. HTTP 503 means that the warehouse did not answer, or not within 2 seconds:
look at `docker logs kbi-local-etl-warehouse-1`, and whether a build of the marts or a long query keeps it busy. If one
filter is slow, its columns need an index in `dbt/models/marts/marts.yml`. `kbi_etl_data_api_requests_total` shows
requests by client, and `kbi_etl_data_api_rejected_total` those that were refused.

### A manifest is missing

`EtlManifestMissing`: the last run of a source is complete, but its `_manifest.json` is not in the lake, so its
records are in no table. Somebody deleted it, or the lake lost it. Run the job again with a backfill.

### Deletion only reports at first

Retention and erasure only report what they would delete until somebody turns them on, which should be **one week
after the first delivery with `ETL_FEATURES_DATA_QUALITY`** (PRD-023):

1. Look at `kbi_etl_quality_records_expired_total{outcome="reported"}` per `store_name`. It counts the same records
   in every round, once an hour. More than you expect means a wrong `retired-on` in a file of a dataset.
2. Look at the stores of a request: `GET http://127.0.0.1:18123/v1/erasures/{id}`.
3. Set `ETL_DATA_QUALITY_DELETE` to `true` for `etl` in `SERVICES` of `scripts/deliver-local.py` and deliver.

**Deleted data does not come back.**

| Store | Kept |
|---|---|
| files of extractions, received records in the lake | 30 days |
| typed and gold tables | until the day `retired-on` of the dataset |
| events and marts in the warehouse | 30 days of receipt; marts are made of what is there |
| events in Kafka | 3 days, dead letters 7 |
| erasure requests and the audit trail | 365 days; the audit trail is not deleted |

### Erase a person

```sh
curl -X POST http://127.0.0.1:18123/v1/erasures -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"personKind":"customer","identifier":"c-17"}'
```

An administrator does this. `persons` in the files of the datasets names the kinds and the column of each. Note the
`id` of the answer: no answer names the person. The request is complete when a search found nothing in any store. That
takes about 8 days, because Kafka keeps dead letters for 7 and the search is once a day. The marts have to be built in
between. Table versions with the person can no longer be restored.

Two things are not covered: data that the source still has and sends again, so erase the person there first; and the
last 5 backups of `etl-db`, which hold the identifier of requests that were open when they were made.

### A request to erase a person is late

`EtlErasureLate`: a request is open for more than 12 of its 14 days.
`GET http://127.0.0.1:18123/v1/erasures/{id}` shows the store with `"isClean":false`:

| Store | Action |
|---|---|
| all of them, `erasedRecords` 0 | [Deletion only reports](#deletion-only-reports-at-first). |
| `raw-files`, `lake-tables` | The person comes again and again: erase them in the source. |
| `warehouse` | The job `build-marts` does not run, or a mart is held back. |
| `event-topics` | The source still sends events of the person with old times, or the retention of a topic was raised. |
| one is missing | It could not be searched: the log of `etl-transform` says why. |

### Data is not deleted

`EtlDeletionFailed`: a store could not be cleaned for 3 hours. The log of `etl-transform` has
`nothing was deleted from the store` with the reason. The next round makes up for it.

### Build the marts

Clean events reach the warehouse by themselves. An administrator creates one job for the marts, after the jobs
`transform-…` of the datasets with a gold table that is marked `warehouse: true`:

```sh
curl -X PUT http://127.0.0.1:18120/v1/jobs/build-marts -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"version":0,"kind":"MARTS","enabled":true,"schedule":"20 * * * *","options":{}}'
```

Read a mart:

```sh
docker exec -it kbi-local-etl-warehouse-1 psql -U etl_warehouse -d warehouse \
  -c 'select * from marts.orders_by_day order by changed_on desc limit 20'
```

### A mart is refused

`EtlMartRefused`: a test of a mart, or of something it reads, failed in the last build. Readers still see its last
version. `GET /v1/jobs/build-marts/runs` names the tests in `failure`; the table `mart` of `etl-db` keeps them.

1. Find the rows: `docker logs kbi-local-etl-dbt-1` shows each failed test. The new version of the mart is still in
   the schema `marts_next`, so the query of the test can be repeated there.
2. Correct the source, or the model in `services/etl/dbt/models`, and deliver.
3. Start the job again. The alert ends with the first build that passes.

`the data of … does not meet its rules` is no failed test: [a data rule is broken](#a-data-rule-is-broken), and the mart
is built again once it is met. `readers did not let go of the published table` means that queries held the table for more than 80 seconds. The
next build tries again.

### A mart is overdue

`EtlMartOverdue`: readers see a version that is older than `refreshed_within_hours` of the mart.

| Cause | Action |
|---|---|
| The job `build-marts` fails or is disabled | `GET /v1/jobs/build-marts/runs`; if a test failed, see [above](#a-mart-is-refused) |
| `The marts cannot be built` | `docker logs kbi-local-etl-dbt-1`; `docker restart kbi-local-etl-dbt-1` if it does not answer |
| `cannot be loaded into the warehouse` | `docker logs kbi-local-etl-warehouse-1` |

### The warehouse is almost full

`EtlWarehouseFull`: the database takes more than 80% of `etl.warehouse.disk-limit` (20 GB). See what takes the
space:

```sh
docker exec kbi-local-etl-warehouse-1 psql -U etl_warehouse -d warehouse -c "select oid::regclass, \
  pg_size_pretty(pg_total_relation_size(oid)) from pg_class where relkind in ('r','m') \
  order by pg_total_relation_size(oid) desc limit 10"
```

If the volume has room, raise the limit with `ETL_WAREHOUSE_DISK_LIMIT`. Otherwise remove a mart that nobody
reads: delete its model, deliver, and `drop table marts.<name>`.

### Read a topic

```sh
docker exec kbi-local-kafka-1 /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 \
  --topic etl.raw-orders.v1 --from-beginning --timeout-ms 5000 --property print.key=true \
  --property print.headers=true
```

### Work with dead letters

1. `GET http://127.0.0.1:18122/v1/dead-letters/orders` lists them, newest first, with the broken rules. The
   entry with `/{offset}` shows the event.
2. Find the cause. If the sender is right and the schema wrong, change [api/asyncapi.yaml](api/asyncapi.yaml)
   and deliver first.
3. Replay up to 100 letters, corrected or as they were:

   ```sh
   curl -X POST http://127.0.0.1:18122/v1/dead-letters/orders/replays -H "Authorization: Bearer $TOKEN" \
     -H 'Content-Type: application/json' \
     -d '{"letters":[{"offset":12},{"offset":15,"event":{"orderId":"o-1","status":"PAID"}}]}'
   ```

A letter is replayed once. If it fails again, it is a new letter. A replayed event comes after the later
events with its key. The audit trail shows `DEAD_LETTER_REPLAYED` or `DEAD_LETTER_CORRECTED`.

### Process events again from the beginning

Raw events of the last 3 days can be processed again, for example after an error in the processor. **Readers
of the clean topics then get those events a second time.** Stop `etl-stream`, then:

```sh
docker exec kbi-local-kafka-1 /opt/kafka/bin/kafka-streams-application-reset.sh \
  --bootstrap-server localhost:9092 --application-id etl-stream --input-topics etl.raw-orders.v1
docker volume rm kbi-local_etl-stream-data
```

### Measure the ingestion

With a clickstream source `load` that has the option `rate.per-minute` `60000`:

```sh
BASE_URL=http://127.0.0.1:18121 SOURCE=load API_KEY=… ./scripts/check-performance.sh services
```

It fills the topic with synthetic events, so use the throwaway stack (`scripts/test-deployed.py etl --keep`,
port `28121`).

### Look into the lake

```sh
docker exec kbi-local-etl-lake-1 sh -c \
  "echo 'fs.ls -l /buckets/etl-lake/raw/source=github-issues' | weed shell -master=127.0.0.1:9333"
```

### Work with jobs and runs

Operators start, stop and restart runs with the API ([README](README.md#api)); `etl-cli` gives the token.

- **Run a job now:** `POST /v1/jobs/{name}/runs` with `{}`.
- **Read days again:** the same with `{"backfill":{"from":"2026-11-01","to":"2026-11-30"}}`. The cursor
  stays where it is.
- **Read from the beginning, or from a known place:** stop the live run, then `PUT /v1/jobs/{name}/cursor`
  with `{}` or `{"position":"…"}`. `GET` shows the position that a module uses.
- **Stop all schedules:** `ETL_FEATURES_ORCHESTRATOR=false`. When it is on again, each job that missed
  times gets one run.

## Health and diagnostics

`http://127.0.0.1:18120/actuator/health/readiness` is `UP` while the database answers. Vault does not
count: without it the registry works, and only reading credentials fails.

```sh
docker logs kbi-local-etl-1
docker logs kbi-local-etl-extractor-1
docker logs kbi-local-etl-ingest-1
docker logs kbi-local-etl-stream-1
docker logs kbi-local-etl-connect-1
docker logs kbi-local-etl-transform-1
docker logs kbi-local-etl-spark-1
```

The readiness of `etl-stream` is `UP` only while events are processed.

| Metric | Meaning |
|---|---|
| `kbi_etl_sources_registered_total`, `kbi_etl_sources_disabled_total` | sources registered and disabled |
| `kbi_etl_runs_started_total`, `kbi_etl_runs_failed_total` | runs that a worker took and runs that used up their attempts, per `job_kind` |
| `kbi_etl_runs_start_delay_milliseconds` | how long after its scheduled time a run started; the objective is 60 seconds |
| `kbi_etl_extractions_records_total`, `kbi_etl_extractions_rejected_total` | records stored and refused by finished runs, per `source_name` |
| `kbi_etl_events_received_total` | events stored in raw topics, per `source_name` |
| `kbi_etl_events_rejected_total` | refused requests and messages, per `reason`: `unauthenticated`, `rate_limited`, `invalid`, `too_large` (MQTT only; HTTP answers 413 before the counter) and `unavailable` |
| `kbi_etl_stream_processed_total`, `kbi_etl_stream_repeated_total` | events that became clean, and those dropped as repetitions, per `dataset_name` |
| `kbi_etl_stream_dead_lettered_total` | events set aside, per `dataset_name` and `reason` |
| `kbi_etl_stream_reference_missing_total` | clean events whose reference was not there |
| `kbi_etl_stream_delay_milliseconds` | from the ingestion of an event until it is clean; the objective is 95% within 5 seconds |
| `kbi_etl_cdc_changes_total` | clean changes of rows, per `dataset_name` and `operation` |
| `kbi_etl_cdc_lag_milliseconds` | from the change in the database until it is clean; the objective is 95% within 10 seconds |
| `kbi_etl_cdc_slot_retained_bytes` | the log that a database keeps for the capture, per `source_name` |
| `kbi_etl_cdc_down` | 1 while a source should be captured but is not |
| `kbi_etl_lakehouse_events_archived_total` | events put into the lake, per `dataset_name` |
| `kbi_etl_lakehouse_archive_delay_milliseconds` | how old the oldest event of a file was when it was in the lake; the objective is 95% within 10 minutes |
| `kbi_etl_lakehouse_rows_merged_total`, `kbi_etl_lakehouse_rows_deleted_total` | rows that a transform wrote into and removed from a silver table |
| `kbi_etl_lakehouse_rows_refused_total` | records without a key or with a value that does not fit its type; they stay in bronze |
| `kbi_etl_lakehouse_batches_refused_total`, `kbi_etl_lakehouse_runs_failed_total` | batches with a wrong file, and transforms that used up their attempts |
| `kbi_etl_warehouse_rows_loaded_total` | clean events loaded into the warehouse, per `dataset_name` |
| `kbi_etl_warehouse_load_delay_milliseconds` | how old the oldest event of a batch was when it was in `raw`; the objective is 95% within 60 seconds |
| `kbi_etl_warehouse_dbt_runs_total` | builds of the marts, per `outcome`: `complete` or `failed` |
| `kbi_etl_quality_rules_failed` | 1 while a rule is broken, per `dataset_name`, `rule_name` and `rule_severity` |
| `kbi_etl_quality_jobs_failed`, `kbi_etl_quality_manifests_missing` | 1 while the last run of a job failed, or of a source is without its manifest |
| `kbi_etl_quality_events_overdue`, `kbi_etl_quality_dead_letters` | events that wait too long, per `consumer_name`, and dead letters of the last hour; marks of transactions are counted with them |
| `kbi_etl_quality_records_expired_total` | records older than their retention, per `store_name` and `outcome`: `deleted` or `reported` |
| `kbi_etl_quality_deletion_failed` | 1 while a store could not be cleaned |
| `kbi_etl_quality_erasures_completed_total`, `kbi_etl_quality_erasure_age_seconds` | requests that are complete, and how long the oldest open one waits |
| `kbi_etl_warehouse_mart_refused`, `kbi_etl_warehouse_mart_overdue` | 1 while the last build did not replace a mart, or while it is older than its limit, per `mart_name` |
| `kbi_etl_warehouse_disk_used_ratio` | the share of its disk limit that the warehouse takes |
| `kbi_etl_warehouse_queries_stopped_total` | queries and transactions of readers that took more than 60 seconds |
| `kbi_etl_workspaces_used_ratio` | the share of its limit that a workspace takes, per `workspace_name` |
| `kbi_etl_shares_active`, `kbi_etl_shares_revoked` | shares that give rights today, and those that were revoked |
| `kbi_etl_shares_failed` | recipients whose rights could not be changed |

After a crash the counters of the stream can hold events of a transaction that was not kept.

Security events are log lines with `security.event`: `authentication_failed`, `authorization_denied`,
`endpoint_refused`, `sender_refused`, `rate_limited`. The alerts `EtlAvailability`, `EtlLatency`, `EtlDataApiAvailability` and `EtlDataApiLatency` come from [slo.yaml](slo.yaml),
all others from [alert-rules.yaml](alert-rules.yaml), whose annotation `runbook` names the section here.
Alertmanager mails an alert to the label `owner` and mails again when it is over, or after 12 hours. Silence one at
`http://127.0.0.1:19093`. In the local deployment Mailpit holds all mails; `@name` becomes `name@owners.kbi.example`.

## Common failures

| Symptom | Cause and action |
|---|---|
| Every call answers 403 | The token has no role of the client `etl-api`: assign one and sign in again. |
| Every call answers 401 | The token is for another audience or expired. Sign in with `etl-cli`. |
| `ENDPOINT_REFUSED` | The host is not on the list, or a wildcard covers it but it leads to a private address. |
| `CREDENTIAL_MISSING` | Nothing is stored at the source's path. |
| `RUN_LIVE` | The job has a queued or running run: wait for it or stop it. |
| `NEWER_RUN` | The job ran again after the failed run. Start a new run: it continues from the cursor. |
| A run stays `QUEUED` | No container that runs has the module for that kind of job, or every worker is busy. The run starts by itself once one is free. |
| A run is `FAILED` | Its `failure` says why the third attempt failed. Fix the cause, then restart it: it continues after the last committed step. |
| `The source has no schema` | Register one, then restart the run. |
| `The source answers 401` or `403` | The credential is wrong or lacks a right: rotate it, then restart the run. |
| `The source allows no request for over 10 minutes` | The limit of the source is used up. Restart the run later, or lower `rate.per-minute`. |
| Many rejected records | The source changed its records. Compare the `violations` in the rejected part, register a new schema and run a backfill. |
| `The lake does not take or give data` | `docker logs kbi-local-etl-lake-1`; restart the run once it is healthy. |
| A sender gets 401 | The answer never says why: the source is unknown, disabled or of another type, its credential is missing or different, or the sender's clock is more than 5 minutes off. |
| A sender gets 429 | It sends more than the source's `rate.per-minute`. |
| `EVENTS_NOT_STORED` | The log says what is away: Kafka (`docker logs kbi-local-kafka-1`) or Vault. Senders repeat; nothing that was answered 202 is lost. After failures the service waits 4 seconds before it asks Kafka again. |
| `The topics cannot be prepared` | The schema registry or Kafka is away. It is tried again every 30 seconds; existing topics keep working. |
| `a broker cannot be reached` or `a source cannot be subscribed to` | The MQTT broker refuses the credential, its certificate is not trusted, or its host is not allowed. It is tried again every 5 seconds; the broker keeps up to 3 days of messages if it is set up to. |
| A client of the data API gets 404 | Its token lacks the scope of the dataset, or the mart was never built. The answer does not tell which. |
| Metabase or Keycloak refuses a person | They are not in the group `people` of the directory, or the directory is away: `docker logs kbi-local-directory-1`. |
| The live board says that a role is needed | Give the person the role `reader` of `etl-api`, and load the page again. |
| `A workspace holds tables only` | An analyst tried to create a view, a function or a type. `create table … as select …` works. |
| `permission denied for table customer_changes` | The table has a restricted column: name the others instead of `*`. |
| A GraphQL tool cannot load the schema | Its query has more than 8 levels: give it [api/schema.graphqls](api/schema.graphqls). |
| Many dead letters `SCHEMA_VIOLATED` | A sender changed its events. The message names the rule and the place. |
| Dead letters `PROCESSING_FAILED` | An error of the service: the log has the stack trace. Replay them after the fix. |
| `etl-stream` is unhealthy | It waits for the topics (`The topics cannot be prepared`), or Kafka is away. After an error that it cannot handle it is started anew within 5 seconds; the log says why. |
| `EVENTS_UNAVAILABLE` | Kafka does not answer while dead letters are read. |
| `The contract has no topic` | Add the dataset to `api/asyncapi.yaml` and deliver. |
| `CREDENTIAL_UNAVAILABLE`, `The credential cannot be read from Vault` | Vault does not answer or refuses the AppRole: `docker logs kbi-local-vault-1`. After 5 failures the service waits 30 seconds before it asks again. |
| `vault` stays unhealthy | It could not open its storage. Its log says why; the unseal key is in the volume. |

## Backup and restore

As in [the local delivery](../../deploy/local/README.md#data): every delivery backs the database up and
rehearses the restore. Backups are in the volume `kbi-local_etl-db-backups`.

**Vault is not backed up.** If its volume is lost, write the credentials again; the paths are in the
registry.

**The lake is not backed up either.** If its volume is lost, reset the cursor of each `extract-…` job to
the beginning (`PUT /v1/jobs/{name}/cursor` with `{}`) and run it: the source is read again as it is now.
Then restart `etl-transform`: it keeps its position in the lake, so it reads the events of the last 3 days
from Kafka again. **Older events are lost.**

**The warehouse is not backed up.** If its volume is lost, the next start creates it again. Stop `etl-transform` and
let it read the clean events of the last 3 days again:

```sh
docker exec kbi-local-kafka-1 /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 \
  --group etl-warehouse --all-topics --reset-offsets --to-earliest --execute
```

Start `etl-transform` and the job `build-marts`. Marts from gold tables are complete at once; those from
`raw.event` know only the last 3 days at first.

**Kafka is not backed up.** If its volume is lost, the events of the last 3 days that nobody has read yet are
lost. The service creates the topics and registers the schemas again by itself.

**The directory and Metabase are not backed up.** If a volume is lost, the next delivery creates the group, the
connections and the dashboard `Business metrics` again; the people and all other dashboards have to be made again.

## Rollback

Delivery rolls back by itself when the new version is unhealthy. To turn a module off without a
rollback, set its flag, such as `ETL_FEATURES_SOURCE_REGISTRY=false`. Migrations only add, so the
previous version works with the newer schema. With `ETL_FEATURES_BATCH_EXTRACTION=false` the runs of
sources wait in the queue; files in the lake and cursors stay. With `ETL_FEATURES_EVENT_INGESTION=false`
senders get 401 or 404 and nothing is stored; events in Kafka stay until their retention ends. With
`ETL_FEATURES_STREAM_PROCESSING=false` raw events wait up to 3 days and are processed once it is on again. With `ETL_FEATURES_CHANGE_CAPTURE=false`
the connectors stop, but **the replication slots stay and make the databases keep their log**:
[remove them](#stop-a-capture) unless the capture goes on soon. With `ETL_FEATURES_WAREHOUSE=false` the marts keep
their last version, and clean events wait up to 3 days. With `ETL_FEATURES_DATA_QUALITY=false` the rules only report,
nothing is deleted, and requests to erase a person stay open. With `ETL_FEATURES_DATA_API=false` applications get 401 or
404 from the data API; dashboards and jobs go on. With `ETL_FEATURES_DASHBOARDS_AND_SHARING=false` **every share ends**
within a minute, analysts cannot sign in to the warehouse, and the live boards are gone; dashboards in Metabase go on.

## Secrets and keys

| Keychain item `kbi-local/…` | Used by | Rotation |
|---|---|---|
| `ETL_DB_PASSWORD` | Flyway, as the owner `etl` | change the role's password in `etl-db`, update the item, deploy again |
| `ETL_DB_RUNTIME_PASSWORD` | `etl`, as `etl_app` | update the item and deliver: delivery sets the role's password |
| `ETL_VAULT_SECRET_ID` | `etl`, to sign in to Vault | update the item and deliver: Vault accepts the new one when it starts; remove the old one with `vault write auth/approle/role/etl/secret-id/destroy secret_id=-` |
| `ETL_CONNECT_VAULT_SECRET_ID` | `etl-connect`, to read `secret/etl/captures/…` | as above, with the role `etl-connect` |
| `ETL_WAREHOUSE_PASSWORD` | `etl-transform`, as the owner `etl_warehouse` | change the role's password in `etl-warehouse`, update the item, deliver again |
| `ETL_WAREHOUSE_SINK_PASSWORD`, `ETL_WAREHOUSE_DBT_PASSWORD`, `ETL_WAREHOUSE_READER_PASSWORD` | the roles `etl_sink`, `etl_dbt` and `etl_reader` | update the item and deliver: `etl-transform` sets the passwords when it starts |
| `ETL_WAREHOUSE_API_PASSWORD` | `etl-data-api`, as `etl_api` | as above |
| `ETL_WAREHOUSE_DASHBOARDS_PASSWORD` | `metabase`, as `etl_dashboards` | as above |
| `ETL_KEYCLOAK_CLIENT_SECRET` | `etl-transform`, to change the scopes of recipients as `etl-provisioner`, which may change every client of the realm | update the item and deliver |
| `DIRECTORY_READER_PASSWORD` | `keycloak`, `metabase` and `etl-warehouse`, to look people up | update the item and deliver |
| `DIRECTORY_ADMIN_PASSWORD` | the administrator of the directory | change it on its page, then update the item |
| `DIRECTORY_KEY_SEED` | the key that protects the passwords in the directory | not possible: every person would need a new password |
| `DIRECTORY_JWT_SECRET`, `METABASE_SESSION_KEY` | sessions of the directory and of Metabase | update the item and deliver: everybody signs in again |
| `METABASE_ADMIN_PASSWORD` | the administrator of Metabase | change it in Metabase, then update the item |
| `METABASE_DB_PASSWORD` | `metabase` and `metabase-db` | change the role's password in `metabase-db`, update the item, deliver again |
| `ETL_DBT_PASSWORD` | `etl-transform`, to ask `etl-dbt` for a build | update the item and deliver |
| `ETL_LAKE_ACCESS_KEY`, `ETL_LAKE_SECRET_KEY` | `etl-extractor` and `etl-lake` | update the items and deliver: both containers get them |
