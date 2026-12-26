# etl runbook

For the local deployment on Docker Compose ([deploy/local](../../deploy/local/README.md)).

## Overview

| Part | Address | Data |
|---|---|---|
| `etl` | `http://127.0.0.1:18120` | none of its own |
| `etl-extractor` | no published port | none of its own; the same image as `etl` |
| `etl-lake` (SeaweedFS) | only `etl-extractor` reaches it | volume `kbi-local_etl-lake-data` |
| `etl-db` (PostgreSQL with pgvector) | only the containers of etl reach it | volume `kbi-local_etl-db-data` |
| `vault` (HashiCorp Vault) | only the containers of etl reach it | volume `kbi-local_vault-data`, with its unseal key |
| `keycloak` | `http://127.0.0.1:18180`, realm `factory` | shared with `factory` |

## Start and stop

```sh
python3 scripts/deliver-local.py etl                                 # deploy the committed version
docker compose -f deploy/local/compose.yaml stop etl-extractor etl etl-lake vault           # stop, keeping the data
docker start kbi-local-etl-db-1 kbi-local-vault-1 kbi-local-keycloak-1 \
  kbi-local-etl-lake-1 kbi-local-etl-1 kbi-local-etl-extractor-1     # start again
```

To change a setting of the deployed version, follow
[the runbook of factory](../factory/RUNBOOK.md#change-settings) with `etl` in place of `factory` and the
variables that begin with `ETL_`.

### First use: give people access

1. In the Keycloak console, realm `factory`, open the person under **Users**.
2. Under **Role mapping**, assign the role `administrator`, `operator` or `reader` of the client
   `etl-api`.
3. The person signs in with the client `etl-cli` (device authorization grant) and uses the access token.

### Upgrade a realm created before etl

Keycloak imports the realm only when it does not exist. For an existing one, add by hand in the console:

1. The client `etl-api`, with the client roles `reader`, `operator` and `administrator`.
2. The public client `etl-cli` with only the device authorization grant, and in its dedicated scope an
   **Audience** mapper with the custom audience `etl-api`, in the access token.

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
```

| Metric | Meaning |
|---|---|
| `kbi_etl_sources_registered_total`, `kbi_etl_sources_disabled_total` | sources registered and disabled |
| `kbi_etl_runs_started_total`, `kbi_etl_runs_failed_total` | runs that a worker took and runs that used up their attempts, per `job_kind` |
| `kbi_etl_runs_start_delay_milliseconds` | how long after its scheduled time a run started; the objective is 60 seconds |
| `kbi_etl_extractions_records_total`, `kbi_etl_extractions_rejected_total` | records stored and refused by finished runs, per `source_name` |

Security events are log lines with `security.event`: `authentication_failed`, `authorization_denied`,
`endpoint_refused`. The alerts `EtlAvailability` and `EtlLatency` come from [slo.yaml](slo.yaml).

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
| `CREDENTIAL_UNAVAILABLE`, `The credential cannot be read from Vault` | Vault does not answer or refuses the AppRole: `docker logs kbi-local-vault-1`. After 5 failures the service waits 30 seconds before it asks again. |
| `vault` stays unhealthy | It could not open its storage. Its log says why; the unseal key is in the volume. |

## Backup and restore

As in [the local delivery](../../deploy/local/README.md#data): every delivery backs the database up and
rehearses the restore. Backups are in the volume `kbi-local_etl-db-backups`.

**Vault is not backed up.** If its volume is lost, write the credentials again; the paths are in the
registry.

**The lake is not backed up either.** If its volume is lost, reset the cursor of each `extract-…` job to
the beginning (`PUT /v1/jobs/{name}/cursor` with `{}`) and run it: the source is read again as it is now.

## Rollback

Delivery rolls back by itself when the new version is unhealthy. To turn a module off without a
rollback, set its flag, such as `ETL_FEATURES_SOURCE_REGISTRY=false`. Migrations only add, so the
previous version works with the newer schema. With `ETL_FEATURES_BATCH_EXTRACTION=false` the runs of
sources wait in the queue; files in the lake and cursors stay.

## Secrets and keys

| Keychain item `kbi-local/…` | Used by | Rotation |
|---|---|---|
| `ETL_DB_PASSWORD` | Flyway, as the owner `etl` | change the role's password in `etl-db`, update the item, deploy again |
| `ETL_DB_RUNTIME_PASSWORD` | `etl`, as `etl_app` | update the item and deliver: delivery sets the role's password |
| `ETL_VAULT_SECRET_ID` | `etl`, to sign in to Vault | update the item and deliver: Vault accepts the new one when it starts; remove the old one with `vault write auth/approle/role/etl/secret-id/destroy secret_id=-` |
| `ETL_LAKE_ACCESS_KEY`, `ETL_LAKE_SECRET_KEY` | `etl-extractor` and `etl-lake` | update the items and deliver: both containers get them |
