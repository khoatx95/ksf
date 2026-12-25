# sandbox-runner runbook

For the local deployment on Docker Compose ([deploy/local](../../deploy/local/README.md)).

## Overview

| Part | Address | Data |
|---|---|---|
| `sandbox-runner` | `http://127.0.0.1:18110` (health only) | none |
| `sandbox-mirror` (Reposilite) | only the runner and the sandboxes | volume `kbi-local_sandbox-mirror-data`, a cache |

The runner needs `factory`, Keycloak, the mirror and the Docker socket. While it is down, submitted
code waits: nothing is lost.

**It holds the Docker socket**, which is as much as root on this machine (DEC-023). Nothing else
mounts it, and no sandbox gets it.

## Start and stop

```sh
python3 scripts/deliver-local.py sandbox-runner                          # deploy the committed version
docker compose -f deploy/local/compose.yaml stop sandbox-runner sandbox-mirror
docker start kbi-local-sandbox-mirror-1 kbi-local-sandbox-runner-1       # start again
```

The first build pulls the build image and fills the mirror from Maven Central, so it takes longer.

### Upgrade a realm created before the sandbox

Keycloak imports the realm only when it does not exist. For an existing one, add the client by hand
in the console (`http://127.0.0.1:18180`, realm `factory`):

1. Create the client `sandbox-runner`: client authentication on, only **service accounts** as the
   flow.
2. Under **Client scopes**, the dedicated scope: add a mapper **Audience** with the custom audience
   `factory-sandbox`, in the access token.
3. Under **Credentials**, set the secret to the Keychain item:
   `security find-generic-password -a "$USER" -s kbi-local/SANDBOX_RUNNER_KEYCLOAK_CLIENT_SECRET -w`

## Health and diagnostics

`http://127.0.0.1:18110/actuator/health/readiness` is `UP` when the Docker engine and the mirror
answer. It does not show whether the factory takes the runner's token: that is in the log.

```sh
docker logs kbi-local-sandbox-runner-1
docker ps -a --filter label=com.kbi.sandbox=kbi-local      # the containers of the sandboxes
```

| Metric | Meaning |
|---|---|
| `kbi_sandbox_builds_milliseconds_count{outcome=…}` | builds by outcome |
| `kbi_sandbox_builds_milliseconds_sum` | how long they took |

The alert `SandboxOutages` fires when too many builds end without a verdict on the code.

## Common failures

| Symptom | Cause and action |
|---|---|
| Log: `the factory is not reachable` with `The identity provider gave no token` | Keycloak is down, the client `sandbox-runner` is missing (see above) or its secret differs from the Keychain item. |
| Log: `the factory is not reachable` with `The factory gave no work` | `factory` is down, its sandbox feature is off or it does not take the audience. |
| Readiness `DOWN`, `permission denied` on the socket | The container's user is not in the socket's group: set `DOCKER_SOCKET_GID` to it. Delivery sets it. |
| Runs pause with `The sandbox is not available` | The engine could not do its part: the reason is in the run's last build. Fix it, then stop the run and start another. |
| Runs pause with a missing library | Approve it in [shared.json](../../deploy/sandbox/mirror/shared.json), deliver the runner (which rebuilds the mirror), then stop the run and start another. |
| `The library mirror could not fetch a library` | Maven Central does not answer, or the mirror's disk is full. |
| `The build ran out of memory` | Raise `SANDBOX_RUNNER_LIMITS_MEMORY`, within what the machine has. |
| Containers labelled `com.kbi.sandbox` remain | A runner that was killed: its next start removes them. |

## Backup and restore

The runner stores nothing. The mirror's volume is a cache of Maven Central: it is not backed up, and
removing it only makes the next build download again. The approved list is in the repository.

## Rollback

Delivery rolls back by itself when the new version is unhealthy. By hand: take `previous` from
`deploy/local/.state/sandbox-runner.json` and deploy that digest with
`SANDBOX_RUNNER_IMAGE=<digest> docker compose -f deploy/local/compose.yaml up -d --wait sandbox-runner`,
with the other variables set as `scripts/deliver-local.py` sets them.

To stop reviewing, set `FACTORY_FEATURES_REVIEW=false` on the factory.

To stop building without a rollback, set `FACTORY_FEATURES_SANDBOX=false` on the factory: code is
then accepted without a build. A run that already waits at the build step pauses, as after three
outages: no runner can take its build.

## Secrets and keys

| Keychain item `kbi-local/…` | Used by | Rotation |
|---|---|---|
| `SANDBOX_RUNNER_KEYCLOAK_CLIENT_SECRET` | `sandbox-runner`, to sign in | set the new secret on the client `sandbox-runner` in the Keycloak console, update the item, deploy again |

The builds get no secret.
