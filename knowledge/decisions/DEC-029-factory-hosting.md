# DEC-029: Hosting the factory beyond the developer's machine

## What

Decide how and where the factory runs as a hosted environment.

- Status: decided
- Conflict / relationship IDs: none (infrastructure and product choices)
- Opened: 2026-12-26
- Decided: 2026-12-26
- Decision maker: repository owner (user)
- Supersedes / superseded by: none.
  [DEC-013](DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K24, which keeps delivery
  on the developer's machine, stays in force.

## Why

The repository owner asked on 2026-12-26 to "host the factory beyond my machine". No decided record
says where or how. Hosting costs money, needs accounts and credentials, and exposes a service that
builds code an agent wrote.

What the repository holds today, read from its files and not yet tried on a server:

| Today | Why it does not carry over to a server |
|---|---|
| `scripts/deliver-local.py` keeps every secret and the signing key in the macOS Keychain | It cannot run on a Linux server, and a server needs its own secret store |
| Images go to a registry on `localhost:5005` | A server needs a registry it can reach |
| Every port is published on `127.0.0.1` only | Nothing is reachable without a proxy or a private network in front, with TLS |
| Keycloak serves plain HTTP (`http-enabled=true`) on a local host name | A hosted sign-in needs TLS and its public name |
| `RateLimitFilter` counts by the address of the TCP peer and trusts no proxy header | Behind a reverse proxy all clients share one limit ([DEC-020](DEC-020-factory-agent-access.md) revisits this when hosted) |
| Passkeys are bound to the console's host name | Changing the name later invalidates every registered passkey |
| `sandbox-runner` mounts the Docker socket of the engine that also runs the databases | A build that escapes its container reaches the data and secrets ([DEC-023](DEC-023-factory-build-sandbox.md) revisits this when hosted) |
| Object storage is a local SeaweedFS | [DEC-017](DEC-017-factory-object-storage-and-retention.md) already says a hosted environment uses a managed S3-compatible service; the vendor is open |
| Mail goes to Mailpit, which keeps it in memory | Reminders reach nobody without an SMTP server |
| Backups stay in volumes of the same engine | Losing the machine loses the backups |

## Where

`services/factory`, `services/sandbox-runner`, their delivery and a new hosted environment. The local
deployment stays as it is.

## When

Before anything is provisioned or built for a hosted environment. When hosting is taken up again,
answer Q1 to Q3 and also revisit the records that wait for one: DEC-010 Q5 (broker
authentication), DEC-016 (identity provider), DEC-017 (object storage vendor), DEC-020 (request
limit), DEC-023 (build isolation), and the
[hosted environment follow-ups](../follow-ups/01-verification-follow-ups.md#hosted-environment).

## How

### Recommendation and question

- **Q1. Shape:**
  - A (recommended): two Linux virtual machines running containers. One runs factory, Keycloak and
    the databases; the other runs only `sandbox-runner`, its library mirror and the builds, with
    gVisor as the sandbox runtime. The runner already asks factory for work over HTTP.
  - B: one Linux virtual machine running everything.
  - C: managed Kubernetes with a managed database.
- **Q2. Who reaches it:**
  - A (recommended to start): a private network or VPN only. GitHub cannot send webhooks, so the
    factory finds merges and check results by looking, at least every five minutes.
  - B: the public internet, with TLS and webhooks.
- **Q3. How releases get there:**
  - A (recommended): GitHub Actions builds, checks and signs each image, pushes it to GitHub's
    container registry, and the host deploys it by digest.
  - B: the developer's machine builds and pushes, and the host deploys by digest.

Also needed from the owner, whatever the options: the provider and region for the machines and the
object storage, a monthly budget, the host name (before anyone registers a passkey) and an SMTP
server. Keycloak stays the identity provider unless the owner asks otherwise.

Nothing that depends on these answers is implemented while hosting is deferred.

### User decision

On 2026-12-26 the owner **deferred** hosting ("Defer server hosting") and gave no reason. The factory
keeps running on the developer's machine only. Q1 to Q3 are not answered: the options and
recommendations above are kept for when the owner takes hosting up again, and none of them is chosen.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 A Two machines | Untrusted builds cannot reach the data by escaping to their host; reuses the images and most of the Compose files | A second machine to pay for and patch; a network rule between the two | DEC-023's revisit condition is met |
| Q1 B One machine | Cheapest; closest to the local deployment | A container escape reaches every secret and database | Acceptable only if every person who can submit code is trusted with the host |
| Q1 C Kubernetes | Managed restarts, scaling and database | Manifests, policies and a deployment tool to build; the runner needs a Docker engine of its own anyway | Much more work than one owner's use asks for |
| Q2 A Private | Small attack surface; no rate-limit change needed if no proxy sits in front | Only people on the network can use it; no webhooks | PRD-013 NFR-002 still holds by looking |
| Q2 B Public | Anyone invited can use it; webhooks arrive | TLS, proxy handling for the rate limit, hardening and a scan of the public surface | PRD-013 NFR-001 becomes testable against GitHub |
| Q3 A CI delivery | Does not depend on one laptop; provenance comes from the build service | A deployment credential for CI; the signing setup changes | Changes DEC-013 K24 Q3 and Q4 |
| Q3 B Laptop delivery | Keeps today's script for building and signing | The script still needs a remote deploy step | Changes DEC-013 K24 Q3 |

## Anti-patterns

- Copying the local Compose deployment to a public server unchanged.
- Choosing a host name after people have registered passkeys.
- Running builds next to the databases for people who are not trusted with the host.
- Storing production secrets in the repository or in a file in an image.

## Verification

While deferred, nothing changes. When hosting is taken up again, this record lists the checks of the chosen shape: the end-to-end tests against the
hosted digest, a restore drill from off-host backups, that a build reaches only its database and the
mirror, and that the rate limit separates clients.
