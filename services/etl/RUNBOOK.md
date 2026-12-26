# etl runbook

For the local deployment on Docker Compose ([deploy/local](../../deploy/local/README.md)).

## Overview

| Part | Address | Data |
|---|---|---|
| `etl` | `http://127.0.0.1:18120` | none of its own |
| `etl-db` (PostgreSQL with pgvector) | only `etl` reaches it | volume `kbi-local_etl-db-data` |
| `vault` (HashiCorp Vault) | only `etl` reaches it | volume `kbi-local_vault-data`, with its unseal key |
| `keycloak` | `http://127.0.0.1:18180`, realm `factory` | shared with `factory` |

## Start and stop

```sh
python3 scripts/deliver-local.py etl                                 # deploy the committed version
docker compose -f deploy/local/compose.yaml stop etl vault           # stop, keeping the data
docker start kbi-local-etl-db-1 kbi-local-vault-1 kbi-local-keycloak-1 kbi-local-etl-1   # start again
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
```

| Metric | Meaning |
|---|---|
| `kbi_etl_sources_registered_total`, `kbi_etl_sources_disabled_total` | sources registered and disabled |
| `kbi_etl_runs_started_total`, `kbi_etl_runs_failed_total` | runs that a worker took and runs that used up their attempts, per `job_kind` |
| `kbi_etl_runs_start_delay_milliseconds` | how long after its scheduled time a run started; the objective is 60 seconds |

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
| `CREDENTIAL_UNAVAILABLE`, `The credential cannot be read from Vault` | Vault does not answer or refuses the AppRole: `docker logs kbi-local-vault-1`. After 5 failures the service waits 30 seconds before it asks again. |
| `vault` stays unhealthy | It could not open its storage. Its log says why; the unseal key is in the volume. |

## Backup and restore

As in [the local delivery](../../deploy/local/README.md#data): every delivery backs the database up and
rehearses the restore. Backups are in the volume `kbi-local_etl-db-backups`.

**Vault is not backed up.** If its volume is lost, write the credentials again; the paths are in the
registry.

## Rollback

Delivery rolls back by itself when the new version is unhealthy. To turn a module off without a
rollback, set its flag, such as `ETL_FEATURES_SOURCE_REGISTRY=false`. Migrations only add, so the
previous version works with the newer schema.

## Secrets and keys

| Keychain item `kbi-local/…` | Used by | Rotation |
|---|---|---|
| `ETL_DB_PASSWORD` | Flyway, as the owner `etl` | change the role's password in `etl-db`, update the item, deploy again |
| `ETL_DB_RUNTIME_PASSWORD` | `etl`, as `etl_app` | update the item and deliver: delivery sets the role's password |
| `ETL_VAULT_SECRET_ID` | `etl`, to sign in to Vault | update the item and deliver: Vault accepts the new one when it starts; remove the old one with `vault write auth/approle/role/etl/secret-id/destroy secret_id=-` |
