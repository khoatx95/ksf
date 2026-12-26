# factory runbook

For the local deployment on Docker Compose ([deploy/local](../../deploy/local/README.md)). To take a
first product from an input to a merged pull request, follow [First real run](FIRST-RUN.md).

## Overview

| Part | Address | Data |
|---|---|---|
| `factory` | `http://127.0.0.1:18100` | none of its own |
| `factory-db` (PostgreSQL) | only `factory` reaches it | volume `kbi-local_factory-db-data` |
| `factory-store` (SeaweedFS, S3 API) | only `factory` reaches it | volume `kbi-local_factory-store-data` |
| `keycloak` (single sign-on) | `http://127.0.0.1:18180`, realm `factory` | none of its own |
| `keycloak-db` (PostgreSQL) | only `keycloak` reaches it | volume `kbi-local_keycloak-db-data` |

`factory` needs `factory-db` and `factory-store` to be ready, and Keycloak to check tokens: it
fetches the signing keys on the first request and caches them.

## Start and stop

```sh
python3 scripts/deliver-local.py factory                         # deploy the committed version
docker compose -f deploy/local/compose.yaml stop factory keycloak   # stop, keeping the data
docker start kbi-local-keycloak-db-1 kbi-local-factory-db-1 kbi-local-factory-store-1 \
  kbi-local-keycloak-1 kbi-local-factory-1                       # start again
```

### Change settings

Delivery stops when there is nothing new to release, so it does not apply a changed setting. To give
the deployed version other settings, export them in a shell and run this from the root of the
repository. It uses the secrets of the Keychain and recreates only `factory`:

```sh
PYTHONPATH=scripts python3 - <<'PY'
import importlib, os
delivery = importlib.import_module("deliver-local")
shell = delivery.Shell()
if not shell.state("factory").get("current"):
    raise SystemExit("Deliver factory first: python3 scripts/deliver-local.py factory")
env = delivery.ensure_secrets(shell, print)
env.update({name: value for name, value in os.environ.items() if name.startswith("FACTORY_FEATURES_")})
for name, service in delivery.SERVICES.items():
    env[service["image"]] = shell.state(name).get("current", "scratch")
delivery.compose(shell, env, "up", "-d", "--wait", "--wait-timeout", "300", "factory")
print("factory runs with the new settings")
PY
```

- A setting that is not exported gets its default: export every one that is to stay, each time.
- The next delivery of `factory` goes back to the defaults of `scripts/deliver-local.py`. Run this again
  after it, and deliver from a shell without these variables: they would reach its test stack too.
- Wherever this runbook says to set a `FACTORY_FEATURES_*`, `FACTORY_PUBLISH_*` or `FACTORY_WEBHOOKS_*`
  variable, this is how.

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

### Open the web console

Open `http://localhost:18100/console/` (not `127.0.0.1`: passkeys need a host name) and sign in as a
user of the realm `factory`. Before the first approval, add a passkey on the page Passkeys; if the
sign-in is older than 5 minutes the page asks to sign in again.

A person who lost every passkey signs in again and adds a new one. To take away a lost passkey's
use, remove it on the same page.

### Connect an agent

1. A project member with the role `DEVELOPER` or `ADMINISTRATOR` asks for access:
   `curl -s -X PUT -H "Authorization: Bearer <token>" http://127.0.0.1:18100/v1/projects/<id>/agent-access`
2. Configure the MCP client with `mcpUrl`, `clientId` and `scope` from the answer. It must accept a
   pre-registered client ID (no Dynamic Client Registration) and redirect to `http://127.0.0.1/...`
   or `http://localhost/...`.
3. The client opens Keycloak; sign in and consent to the project.

To cut an agent off, end its session in the Keycloak console (user, Sessions). Its access token
works for at most 5 more minutes. To free a run it holds:
`curl -X DELETE -H "Authorization: Bearer <token>" http://127.0.0.1:18100/v1/projects/<id>/runs/<run>/claim`

### Upgrade a realm created before agent access

A realm imported before PRD-004 lacks the clients `factory-agent` and `factory-provisioner`. Create
them once, from the repository root, after the deployment that added them:

```sh
kc() { docker exec -i kbi-local-keycloak-1 /opt/keycloak/bin/kcadm.sh "$@" --config /tmp/kcadm.config; }
docker exec kbi-local-keycloak-1 sh -c 'KC_CLI_PASSWORD="$KEYCLOAK_ADMIN_PASSWORD" /opt/keycloak/bin/kcadm.sh \
  config credentials --server http://127.0.0.1:8080 --realm master --user admin --config /tmp/kcadm.config'
for client in factory-agent factory-provisioner; do
  SECRET="$(security find-generic-password -a "$USER" -s kbi-local/FACTORY_KEYCLOAK_CLIENT_SECRET -w)" \
    python3 -c 'import json, os, sys
realm = json.load(open("deploy/local/keycloak/factory-realm.json"))
client = next(c for c in realm["clients"] if c["clientId"] == sys.argv[1])
if "secret" in client:
    client["secret"] = os.environ["SECRET"]
print(json.dumps(client))' "$client" | kc create clients -r factory -f -
done
kc add-roles -r factory --uusername service-account-factory-provisioner \
  --cclientid realm-management --rolename manage-clients
```

### Upgrade a realm created before the console

A realm imported before PRD-006 lacks the client `factory-console`. Create it once, from the
repository root:

```sh
kc() { docker exec -i kbi-local-keycloak-1 /opt/keycloak/bin/kcadm.sh "$@" --config /tmp/kcadm.config; }
docker exec kbi-local-keycloak-1 sh -c 'KC_CLI_PASSWORD="$KEYCLOAK_ADMIN_PASSWORD" /opt/keycloak/bin/kcadm.sh \
  config credentials --server http://127.0.0.1:8080 --realm master --user admin --config /tmp/kcadm.config'
python3 -c 'import json
realm = json.load(open("deploy/local/keycloak/factory-realm.json"))
client = next(c for c in realm["clients"] if c["clientId"] == "factory-console")
print(json.dumps(client).replace("${KEYCLOAK_FACTORY_CONSOLE_URL}", "http://localhost:18100"))' \
  | kc create clients -r factory -f -
```

## Health and diagnostics

- Health: `curl http://127.0.0.1:18100/actuator/health` (only health is exposed).
- Logs, one ECS JSON object per line: `docker logs kbi-local-factory-1`. Audit events have the
  message `audit event`, refused requests `security event`.
- Traces: Jaeger at `http://127.0.0.1:16686`, service `factory`. An error answer carries the trace ID.
- Metrics and SLO alerts: Prometheus at `http://127.0.0.1:19090`, job `kbi/factory`; business
  counters `kbi.factory.projects.created`, `kbi.factory.access.denied`,
  `kbi.factory.specs.versions`, `kbi.factory.artifacts.bytes`, `kbi.factory.mcp.calls`,
  `kbi.factory.claims.expired`, `kbi.factory.submissions.accepted` and `.rejected` (by `kind`),
  `kbi.factory.approvals.granted` and `.rejected`, `kbi.factory.scaffolds.created`,
  `kbi.factory.code.submissions` and `.refused`, `kbi.factory.builds.duration` (by `outcome`) and
  `.outages`.
- Retention: the log message `deleted expired artifact content` counts what a run deleted;
  `expired artifact content not deleted; the next run retries` names what it could not.
- Who changed a project (there is no API for it yet):

  ```sh
  docker exec kbi-local-factory-db-1 psql -U factory -d factory -c \
    "select occurred_at, actor_subject, action_name, target_resource from audit_event
     where project_id = '<id>' order by occurred_at"
  ```

## Common failures

| Symptom | Cause and remedy |
|---|---|
| Every request answers 401 | The token is expired (5 minutes), or its issuer is not `http://127.0.0.1:18180/realms/factory`: ask for a new token from that address, not from `localhost`. |
| The console's sign-in ends at Keycloak with "Invalid parameter: redirect_uri" | The realm lacks the console's client, or the console was opened at another address than `http://localhost:18100`. |
| "Passkey was not accepted" | The challenge is older than 5 minutes or already used, the passkey was removed, or the console was opened at another address than the configured one: try again. |
| 401 only after Keycloak was reinstalled | New signing keys: restart `factory`. |
| 404 for a project that exists | The caller is not a member of it. |
| 404 on every `/v1/projects` request | `FACTORY_FEATURES_PROJECTS` is not `true`. |
| 404 on every `/inputs` request of a project you can read | `FACTORY_FEATURES_SPECS` is not `true`. |
| 404 on every `/runs` request of a project you can read | `FACTORY_FEATURES_RUNS` is not `true`. |
| A run stays `FACTORY_RUNNING` | Look for `factory step failed` in the log. A job of a stopped instance is taken again when its lease expires, within 2 minutes; `FACTORY_RUNS_WORKER=false` on every instance leaves all jobs queued. |
| A run is `PAUSED` | A step used up its 3 attempts; `GET .../history` shows when. Stop the run and start another. |
| 404 on `/mcp/...` and `.../agent-access` | `FACTORY_FEATURES_MCP` is not `true`. |
| An agent finds no `submit_spec` or `submit_design` tool | `FACTORY_FEATURES_DESIGN_STAGES` is not `true`. |
| An approved run completes without a project | `FACTORY_FEATURES_SCAFFOLDING` is not `true`. |
| An agent finds no `submit_code` tool | `FACTORY_FEATURES_CODE_SUBMISSION` is not `true`. |
| A run stays `FACTORY_RUNNING` at the step `BUILD` | The [sandbox runner](../sandbox-runner/RUNBOOK.md) is down or busy: a build waits while the runner is busy and counts as an outage when it stops asking. |
| A run is `PAUSED` after builds | A library the mirror does not have, or the third outage: `get_report` names it. Stop the run and start another once it is fixed. |
| `submit_code` refuses the `baseVersion` | Another submission of the run made a newer code version: the agent calls `get_task` and submits against the version it names. |
| 503 `AGENT_ACCESS_UNAVAILABLE` | `factory` cannot use Keycloak's admin API: Keycloak is down, the client `factory-provisioner` is missing or lacks `manage-clients`, or its secret differs from the Keychain item. The log message `identity provider failed to prepare agent access` has the cause. |
| 401 from the MCP server | The token is expired, is not an agent token (audience `factory-mcp`) or names no single project. |
| 403 from the MCP server | The token is for another project, or the person is no member of it. |
| 429 from the MCP server | More than 120 requests in a minute from one address: wait `Retry-After` seconds. |
| An agent is told that the run is claimed | Another claim holds it until the time named; release it if its agent is gone. |
| 403 when submitting an input | The caller is a member without the role `DEVELOPER`. |
| 413 `REQUEST_TOO_LARGE` | An input above 1 MiB, or another request above 64 KiB. |
| `Object storage failed` in the log | `factory-store` is down or refuses the credentials: `docker logs kbi-local-factory-store-1`. After a stall it may refuse writes for a few seconds. |
| 409 `CONCURRENT_CHANGE` | Someone changed the project: read it again and retry with its `version`. |
| `factory` restarts with `password authentication failed` | The Keychain item and the database volume disagree; set the role's password to the Keychain value with `psql` in `factory-db`. |
| `keycloak` is unhealthy | `docker logs kbi-local-keycloak-1`; the first start creates the schema and takes a few minutes. |

## Backup and restore

A backup of `factory` is a `pg_dump` in the volume `kbi-local_factory-db-backups` and, beside it, a
copy of every artifact the database names in `kbi-local_factory-store-backups`, listed in a manifest
of the dump's name. Delivery writes one before every deployment; the last 5 are kept
([Data](../../deploy/local/README.md#data)). Both volumes are on this machine: they protect against
a damaged volume or a bad change, not against losing the machine.

```sh
python3 scripts/backup.py factory                 # back up now (the deployment must be running)
python3 scripts/backup.py factory --schedule      # back up at least every 24 hours (once per machine)
python3 scripts/restore-drill.py factory          # prove that the newest backup restores
```

**Schedule the backups once** after the first delivery: nothing else takes one between deliveries.
`--schedule` installs a macOS LaunchAgent that looks every hour and backs up when the newest dump is
older than 23 hours; it needs the machine on, you signed in and Docker running. Its log is
`~/Library/Logs/kbi-backup-factory.log`; `--unschedule` removes it.

Restore, into the running deployment or an empty one (deliver `factory` first on a new machine):

1. Stop the service: `docker stop kbi-local-factory-1`.
2. Choose the backup: `docker run --rm -v kbi-local_factory-db-backups:/backups:ro alpine ls /backups`.
3. Restore the database from a container on its network (`<file>.dump` is the chosen backup):

   ```sh
   export PGPASSWORD="$(security find-generic-password -a "$USER" -s kbi-local/FACTORY_DB_PASSWORD -w)"
   docker run --rm --network kbi-local_factory-data -e PGPASSWORD \
     -v kbi-local_factory-db-backups:/backups:ro \
     postgres:17-alpine@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73 \
     pg_restore -h factory-db -U factory -d factory --clean --if-exists --single-transaction \
     --exit-on-error /backups/<file>.dump
   unset PGPASSWORD
   ```

4. Restore the artifacts of the same backup; each is read back against its digest:
   `python3 scripts/backup.py factory --restore-objects <file>.manifest`
5. Start the service: `docker start kbi-local-factory-1`.

Content that expired after the backup is restored with it and deleted again by the next purge. Content
that expired before stays out: it is deleted from the backups as old manifests are dropped, at most 5
backups later.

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

To stop scaffolding without a rollback, set `FACTORY_FEATURES_SCAFFOLDING=false`: designs approved
from then on complete their run, and existing projects stay readable.

To stop building, set `FACTORY_FEATURES_SANDBOX=false`: code is then accepted without a build, and
the run stays with the agent. A run that already waits at the build step pauses, as after three
outages: no runner can take its build.

To stop reviewing, set `FACTORY_FEATURES_REVIEW=false`: a passing build then completes its run, and
stored reviews are kept but not served.

To stop approving code, set `FACTORY_FEATURES_CODE_APPROVAL=false`: a passing build then completes
its run, no reminder is made and waiting mails stay unsent. A run that already waits for the
approval of its code cannot be approved any more; stop it, or turn the flag on again.

Reminders that do not arrive: `select recipient, failed_attempts, due_at from mail_outbox where
sent_at is null` in `factory-db` shows what waits; check the mail server. Mails are retried on their
own. A person gets none until they used the console with a verified address.

To stop publishing, set `FACTORY_FEATURES_PUBLISH=false`: an approved run completes without a
pull request, and branches and pull requests already made stay in GitHub.

A run that publishing paused says why on its console page. Common causes: no repository is set for
the project (set `FACTORY_PUBLISH_REPOSITORIES`), the repository has no `main`, a person
committed to the run's branch or closed its pull request. Fix it, then resume. A run that paused
after failed attempts usually means GitHub was unreachable or refused: look for `factory step failed`
in the log, check that the App is installed on the repository with write access to contents, pull
requests and workflows, then resume.

A run that stays in `WAITING_FOR_MERGE` waits for its pull request to be merged or closed; it counts
toward the project's limit of unfinished runs until then. If GitHub shows it merged and the run does
not follow within ten minutes, look for `pull request look failed` in the log: GitHub may be
unreachable, or the App may lack write access to checks or actions. A person can end it meanwhile
with the command line (`result <project> <run> merged`) or stop it.

To stop following pull requests, set `FACTORY_FEATURES_WEBHOOKS=false`: a newly published run
completes at once. Runs already waiting stay so; stop them, or turn the flag on again.

To rotate the webhook secret, set the new `FACTORY_WEBHOOKS_SECRET`
([Change settings](#change-settings)), then enter it in the App's settings. Webhooks
refused in between only delay a look by up to five minutes.

A run paused because `main` changed the contract or the migrations needs a person: redo its design
from the console, which takes `main` afresh, or undo the change on `main` and resume. A claim that
fails while the flag `factory.features.brownfield` is on usually means GitHub could not be read;
the agent can ask again.

To stop changing existing products, set `FACTORY_FEATURES_BROWNFIELD=false`: new runs start from
the starter again, and what runs took from `main` stays. Stop runs in progress on an existing
product first: without the flag their publishing still compares with what they took.

To stop taking code, set `FACTORY_FEATURES_CODE_SUBMISSION=false`: stored code versions stay
readable and incomplete uploads are still discarded.

## Secrets and keys

| Keychain item `kbi-local/…` | Used by | Rotation |
|---|---|---|
| `FACTORY_DB_PASSWORD` | Flyway, backups | `alter role factory password` in `factory-db`, update the item, deploy again |
| `FACTORY_DB_RUNTIME_PASSWORD` | `factory` | update the item and deploy again: delivery sets the role's password |
| `FACTORY_STORE_ACCESS_KEY`, `FACTORY_STORE_SECRET_KEY` | `factory`, `factory-store`, backups | update the items and deploy again: both containers are recreated with them |
| `FACTORY_KEYCLOAK_CLIENT_SECRET` | `factory`, to create project scopes | set the new secret on the client `factory-provisioner` in the Keycloak console, update the item, deploy again |
| `KEYCLOAK_DB_PASSWORD` | `keycloak` | `alter role keycloak password` in `keycloak-db`, update the item, deploy again |
| `KEYCLOAK_ADMIN_PASSWORD` | first start only | change the password in the Keycloak console, then update the item |

The private key of the GitHub App is not generated by delivery and has no Keychain item: it is
given to `factory` in `FACTORY_PUBLISH_PRIVATE_KEY` where publishing is turned on. To rotate it,
generate a key in the App's settings on GitHub, set it ([Change settings](#change-settings)) and
delete the old key there.

Token signing keys belong to Keycloak (realm settings, Keys). After a key rotation `factory` fetches
the new key when it first sees its ID.
