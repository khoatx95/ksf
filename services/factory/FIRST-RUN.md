# First real run

A checklist for the first product that goes from an input to a merged pull request on GitHub, on the
local deployment. It needs a Mac, because delivery keeps its secrets in the macOS Keychain, and your
own GitHub account.

This path has not been walked yet. Publishing, following pull requests and changing an existing
product were tested only against a stand-in for GitHub
([DEC-025](../../knowledge/decisions/DEC-025-factory-implementation-choices.md), 012-9, 013-8 and
014-9), so expect to find something: [write down what happens](#what-to-write-down).

Use a throwaway repository and an input that holds nothing confidential.

| Part | Shows | Needs GitHub |
|---|---|---|
| [1. Deploy](#1-deploy) | The committed version runs on this machine | no |
| [2. Prepare a person and a project](#2-prepare-a-person-and-a-project) | Sign-in, roles and a passkey | no |
| [3. Connect the agent](#3-connect-the-agent) | An agent reaches the project | no |
| [4. Set up GitHub](#4-set-up-github) | The factory may write to one repository | yes |
| [5. Turn publishing on](#5-turn-publishing-on) | The new settings are in use | yes |
| [6. Run the product](#6-run-the-product) | Input to merged pull request | yes |
| [7. Change the product](#7-change-the-product) | A second feature on `main` | yes |

To try the pipeline without GitHub first, skip parts 4 and 5: the run is then `COMPLETED` once its
code is approved. It cannot be published afterwards, so part 6 needs a new run.

## 1. Deploy

You need Docker running with at least 5 GB of free disk, Python 3, Java 21, Node 24 and Google
Chrome (delivery runs the browser tests), and a clean checkout of `main`.

**Set no `FACTORY_FEATURES_*`, `FACTORY_PUBLISH_*` or `FACTORY_WEBHOOKS_*` variable in this shell.**
They would reach delivery's throwaway test stack, whose tests are meant for the default settings.

```sh
python3 scripts/deliver-local.py factory
python3 scripts/deliver-local.py sandbox-runner
```

"Nothing to release" means that this version is deployed already.

- [ ] Both print `... is deployed`.
- [ ] `curl http://127.0.0.1:18100/actuator/health/readiness` and
  `curl http://127.0.0.1:18110/actuator/health/readiness` answer `UP`.

If the Keycloak realm is older than this version, do the upgrades in the runbooks of
[factory](RUNBOOK.md#upgrade-a-realm-created-before-agent-access) and
[sandbox-runner](../sandbox-runner/RUNBOOK.md#upgrade-a-realm-created-before-the-sandbox) first.

## 2. Prepare a person and a project

1. Create a user in the realm `factory`, as in
   [First use](RUNBOOK.md#first-use-give-people-access), with a password and a verified email address.
2. Open `http://localhost:18100/console/` (not `127.0.0.1`) and sign in as that user.
3. On the page Passkeys, add a passkey.
4. On the page Projects, create the project `Tool lending`. Leave "Needs a second approver" off when
   you are alone. The name matters: part 5 names the project by it.
5. You are now the project's administrator, which is not enough to submit inputs or to approve. The
   console cannot change roles, so give yourself the other two over the API. The last part of the
   project page's address is the project's ID.

   ```sh
   API=http://127.0.0.1:18100
   KEYCLOAK=http://127.0.0.1:18180/realms/factory/protocol/openid-connect
   PROJECT=<project-id>
   field() { python3 -c 'import json, sys; print(json.load(sys.stdin)[sys.argv[1]])' "$1"; }

   LOGIN="$(curl -s -d client_id=factory-cli "$KEYCLOAK/auth/device")"
   open "$(printf '%s' "$LOGIN" | field verification_uri_complete)"
   ```

   Sign in and consent in the browser as the same user, then:

   ```sh
   TOKEN="$(curl -s -d client_id=factory-cli \
     -d grant_type=urn:ietf:params:oauth:grant-type:device_code \
     -d device_code="$(printf '%s' "$LOGIN" | field device_code)" "$KEYCLOAK/token" | field access_token)"

   curl -s -H "Authorization: Bearer $TOKEN" "$API/v1/projects/$PROJECT" | python3 -c '
   import json, sys
   project = json.load(sys.stdin)
   for member in project["members"]:
       member["roles"] = ["ADMINISTRATOR", "DEVELOPER", "APPROVER"]
   print(json.dumps({"version": project["version"], "members": project["members"]}))' |
     curl -s -X PUT -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
       -d @- "$API/v1/projects/$PROJECT/members"
   ```

   This gives every member of the project all three roles, so do it while you are the only one. The
   token works for 5 minutes; after a 401, sign in again.

- [ ] The last answer lists you with the three roles.

## 3. Connect the agent

1. Ask for access with the token of part 2:

   ```sh
   curl -s -X PUT -H "Authorization: Bearer $TOKEN" "$API/v1/projects/$PROJECT/agent-access"
   ```

2. Configure your agent's MCP client with `mcpUrl`, `clientId` and `scope` from the answer. It must
   take a pre-registered client ID, redirect to `http://localhost/...` or `http://127.0.0.1/...`, and
   speak the stateless MCP revision 2026-07-28. For example, with Claude Code:

   ```sh
   claude mcp add --transport http --client-id factory-agent --callback-port 8765 factory <mcpUrl>
   claude mcp login factory
   ```

   No agent is known to work yet, this one included: the repository's tests use clients of their own.
3. Sign in at Keycloak and consent to the project.

- [ ] The agent lists the tools `get_task`, `submit_spec`, `submit_design` and `submit_code`.

If this fails, stop here: nothing later works without it. Note the client, its version and the
error; [Common failures](RUNBOOK.md#common-failures) lists the usual ones.

## 4. Set up GitHub

1. Create a private repository, for example `tool-lending`, **with a README**, so that it has a
   branch. That branch must be named `main`. GitHub Actions must be allowed to run in it.
2. Create a GitHub App in your account (Settings, Developer settings, GitHub Apps, New GitHub App):

   | Setting | Value |
   |---|---|
   | Name, homepage URL | Any; GitHub requires both |
   | Webhook, Active | Off: GitHub cannot reach this machine |
   | Repository permissions, read and write | **Actions**, **Checks**, **Contents**, **Pull requests**, **Workflows** |
   | Where can it be installed | Only on this account |

   All five are needed: the factory asks for them together, and GitHub refuses the request when one
   is missing. GitHub adds read access to metadata by itself.
3. Note the App ID. Generate a private key, which GitHub downloads as a `.pem` file, and move it out
   of the downloads and never into the repository:

   ```sh
   mkdir -p ~/.config/kbi && chmod 700 ~/.config/kbi
   mv ~/Downloads/<app>.private-key.pem ~/.config/kbi/factory-app.pem
   chmod 600 ~/.config/kbi/factory-app.pem
   ```

4. Install the App (Install App, on the App's page) with "Only select repositories" and the one
   repository.

- [ ] The repository's settings list the App under GitHub Apps.

## 5. Turn publishing on

1. In a new shell, so that no later delivery picks the variables up, go to the root of the repository
   and set:

   ```sh
   export FACTORY_FEATURES_PUBLISH=true
   export FACTORY_FEATURES_WEBHOOKS=true
   export FACTORY_PUBLISH_APP_ID=<app-id>
   export FACTORY_PUBLISH_PRIVATE_KEY="$(cat ~/.config/kbi/factory-app.pem)"
   export FACTORY_PUBLISH_REPOSITORIES="Tool lending=<owner>/tool-lending"
   export FACTORY_WEBHOOKS_SECRET="$(openssl rand -hex 32)"
   ```

   `FACTORY_FEATURES_WEBHOOKS` is what makes a run follow its pull request, also where GitHub cannot
   call: the factory then looks at least every five minutes. It needs a secret even though no webhook
   arrives here.
2. In the same shell, run the command of [Change settings](RUNBOOK.md#change-settings).

**The next delivery of `factory` turns publishing off again.** Do this part again after each one.

- [ ] The command prints `factory runs with the new settings`.

If `factory` does not become healthy, `docker logs kbi-local-factory-1` names the setting. The key and
the repository are first used in part 6, so a wrong permission shows only there.

## 6. Run the product

Submit an input on the project's page. Keep it small, for example:

```markdown
# Tool lending

Neighbours lend each other tools. Provide an API for it.

- Register a tool with a name of 1 to 100 characters.
- List the tools, a page at a time.
- Borrow a tool, naming the borrower. A tool that is borrowed cannot be borrowed again.
- Return a borrowed tool. A tool that is not borrowed cannot be returned.
```

| Step | You | Then the run is | Check |
|---|---|---|---|
| 1 | Press "Start a run" beside the input | `WAITING_FOR_AGENT` | |
| 2 | Tell the agent: "Take the factory's waiting task with `get_task` and work on it until it needs a person." | `AGENT_WORKING`, then `WAITING_FOR_APPROVAL` | Every open question of the spec has an answer |
| 3 | "Review the design": read it and approve with the passkey, or reject with a reason | `WAITING_FOR_AGENT` | The history shows the approval |
| 4 | Tell the agent to take the run again and write the code and tests | `FACTORY_RUNNING` while it is built and reviewed | The first build downloads its libraries, so it is slower |
| 5 | If the run is `WAITING_FOR_AGENT` again, tell the agent to read `get_report` and fix it | `WAITING_FOR_APPROVAL` | A step has 3 attempts; then the run is `PAUSED` |
| 6 | "Review the code": read it and approve with the passkey | `WAITING_FOR_MERGE` | The run's page links the pull request |
| 7 | On GitHub, compare the pull request with what you approved and wait for its checks | `WAITING_FOR_MERGE` | The check `checks` is green |
| 8 | Merge the pull request | `COMPLETED` within about five minutes | |

- [ ] The pull request is on the branch `factory/run-<number>-<id>` and holds `docs/spec/spec-<version>.json`.
- [ ] The run is `COMPLETED` without anybody recording the merge by hand.

When it stops:

| What you see | What to do |
|---|---|
| `PAUSED` | The history on the run's page says why. Fix the cause, then "Resume with new retries". |
| `PAUSED` after publishing failed three times | Look for `factory step failed` in `docker logs kbi-local-factory-1`. Usually the App is not installed on the repository or lacks a permission. After you add one, GitHub asks you to accept it on the installation. |
| "No repository is set for this project" | The name in `FACTORY_PUBLISH_REPOSITORIES` is not the project's exact name. |
| `COMPLETED` right after the code approval | Publishing was off. Do part 5 again and start a new run. |
| A check fails | The factory runs it once more; a second failure gives the run back to the agent. |
| `WAITING_FOR_MERGE` ten minutes after the merge | Look for `pull request look failed` in the log. |

More causes are in the [runbook](RUNBOOK.md#rollback).

## 7. Change the product

1. In the shell of part 5, run `export FACTORY_FEATURES_BROWNFIELD=true` and the command of
   [Change settings](RUNBOOK.md#change-settings) again. In a new shell, set all the variables of part 5
   first.
2. Submit a second input to the same project, for example "A borrower gives a date by which the tool
   comes back. List the tools that are overdue.", and start a run from it.
3. Go through part 6 again.

- [ ] The design review shows what the design breaks of the contract and migrations on `main`.
- [ ] The migrations of the first run are unchanged, and the new one has a higher version.
- [ ] The second pull request holds only what the change needs, and its merge completes the run.

## What to write down

Record the outcome in the pull request or issue that follows from it, without tokens, keys or the
content of a private repository:

- the agent and its version, and whether it connected without changes;
- how often each step returned the run to the agent, and why:
  [DEC-022](../../knowledge/decisions/DEC-022-factory-generated-code-rules.md) waits for this to
  judge the review's thresholds;
- how long the build, the review and the whole run took;
- each place where this guide, a message or GitHub's behavior was not as described;
- whether the generated product is one you would keep.

What this run cannot show is a webhook that GitHub delivers: that waits for a hosted factory
([DEC-029](../../knowledge/decisions/DEC-029-factory-hosting.md)).

## Clean up

1. In a shell without the variables of part 5, run the command of
   [Change settings](RUNBOOK.md#change-settings): publishing is off again. Stop or finish runs that wait
   for a merge first.
2. On GitHub, uninstall the App, delete its private key or the App itself, and delete the repository.
3. Delete `~/.config/kbi/factory-app.pem`.
