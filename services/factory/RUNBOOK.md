# factory runbook

For the local deployment on Docker Compose ([deploy/local](../../deploy/local/README.md)).

## Overview

| Part | Address | Data |
|---|---|---|
| `factory` | `http://127.0.0.1:18100` | none of its own |
| `factory-db` (PostgreSQL) | only `factory` reaches it | volume `kbi-local_factory-db-data` |
| `keycloak` (single sign-on) | `http://127.0.0.1:18180`, realm `factory` | none of its own |
| `keycloak-db` (PostgreSQL) | only `keycloak` reaches it | volume `kbi-local_keycloak-db-data` |

`factory` needs `factory-db` to be ready, and Keycloak to check tokens: it fetches the signing keys
on the first request and caches them.

## Start and stop

```sh
python3 scripts/deliver-local.py factory                         # deploy the committed version
docker compose -f deploy/local/compose.yaml stop factory keycloak   # stop, keeping the data
docker start kbi-local-keycloak-db-1 kbi-local-factory-db-1 \
  kbi-local-keycloak-1 kbi-local-factory-1                       # start again
```

### First use: give people access

1. Read the Keycloak administrator password:
   `security find-generic-password -a "$USER" -s kbi-local/KEYCLOAK_ADMIN_PASSWORD -w`
2. Sign in at `http://127.0.0.1:18180` as `admin` and switch to the realm `factory`.
3. Create the users. Each of them may create projects and administers those they create.
4. A person gets a token with the device flow of the client `factory-cli`:

   ```sh
   curl -s -d client_id=factory-cli \
     http://127.0.0.1:18180/realms/factory/protocol/openid-connect/auth/device
   # Open verification_uri_complete from the answer in a browser and sign in, then:
   curl -s -d client_id=factory-cli \
     -d grant_type=urn:ietf:params:oauth:grant-type:device_code -d device_code=<device_code> \
     http://127.0.0.1:18180/realms/factory/protocol/openid-connect/token
   ```

5. Project members are named by their user ID in Keycloak (the token's `sub`), which the user's page
   in the console shows.

The realm is imported only when it does not exist: a change to
`deploy/local/keycloak/factory-realm.json` does not change a running installation.

## Health and diagnostics

- Health: `curl http://127.0.0.1:18100/actuator/health` (only health is exposed).
- Logs, one ECS JSON object per line: `docker logs kbi-local-factory-1`. Audit events have the
  message `audit event`, refused requests `security event`.
- Traces: Jaeger at `http://127.0.0.1:16686`, service `factory`. An error answer carries the trace ID.
- Metrics and SLO alerts: Prometheus at `http://127.0.0.1:19090`, job `kbi/factory`; business
  counters `kbi.factory.projects.created` and `kbi.factory.access.denied`.
- Who changed a project (there is no API for it yet):

  ```sh
  docker exec kbi-local-factory-db-1 psql -U factory -d factory -c \
    "select occurred_at, actor_subject, action_name, target from audit_event
     where project_id = '<id>' order by occurred_at"
  ```

## Common failures

| Symptom | Cause and remedy |
|---|---|
| Every request answers 401 | The token is expired (5 minutes), or its issuer is not `http://127.0.0.1:18180/realms/factory`: ask for a new token from that address, not from `localhost`. |
| 401 only after Keycloak was reinstalled | New signing keys: restart `factory`. |
| 404 for a project that exists | The caller is not a member of it. |
| 404 on every `/v1/projects` request | `FACTORY_FEATURES_PROJECTS` is not `true`. |
| 409 `CONCURRENT_CHANGE` | Someone changed the project: read it again and retry with its `version`. |
| `factory` restarts with `password authentication failed` | The Keychain item and the database volume disagree; set the role's password to the Keychain value with `psql` in `factory-db`. |
| `keycloak` is unhealthy | `docker logs kbi-local-keycloak-1`; the first start creates the schema and takes a few minutes. |

## Backup and restore

- `factory-db`: delivery writes a `pg_dump` to the volume `kbi-local_factory-db-backups` before every
  deployment, keeps 5 and restores it in a drill
  ([Data](../../deploy/local/README.md#data)). Restore with `pg_restore --clean --if-exists
  --single-transaction` from a container on the network `kbi-local_factory-data` that mounts that
  volume, with `factory` stopped.
- `keycloak-db` is **not backed up by delivery**. Project membership refers to Keycloak user IDs, so
  losing it orphans every membership. Back it up before changing Keycloak:

  ```sh
  docker exec kbi-local-keycloak-db-1 pg_dump -U keycloak -d keycloak -Fc > keycloak.dump
  docker exec -i kbi-local-keycloak-db-1 pg_restore -U keycloak -d keycloak --clean --if-exists \
    --single-transaction < keycloak.dump     # restore, with keycloak stopped
  ```

  The dump holds password hashes: keep it out of the repository.

## Rollback

Delivery rolls back by itself when the new version is unhealthy, keeping the data. By hand: take
`previous` from `deploy/local/.state/factory.json` and deploy that digest with
`FACTORY_IMAGE=<digest> docker compose -f deploy/local/compose.yaml up -d --wait factory`, with the
other variables set as `scripts/deliver-local.py` sets them. The previous release is tested against
the new schema before every deployment, so the data stays.

## Secrets and keys

| Keychain item `kbi-local/…` | Used by | Rotation |
|---|---|---|
| `FACTORY_DB_PASSWORD` | Flyway, backups | `alter role factory password` in `factory-db`, update the item, deploy again |
| `FACTORY_DB_RUNTIME_PASSWORD` | `factory` | update the item and deploy again: delivery sets the role's password |
| `KEYCLOAK_DB_PASSWORD` | `keycloak` | `alter role keycloak password` in `keycloak-db`, update the item, deploy again |
| `KEYCLOAK_ADMIN_PASSWORD` | first start only | change the password in the Keycloak console, then update the item |

Token signing keys belong to Keycloak (realm settings, Keys). After a key rotation `factory` fetches
the new key when it first sees its ID.
