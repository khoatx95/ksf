# DEC-016: Identity provider, service name and project creation of the factory

## What

Three choices that [PRD-001](../../docs/prd/PRD-001-access-and-projects.md) needs before its
service can be built: the single sign-on provider, the service name, and who may create a project.

- Status: decided
- Conflict / relationship IDs: [STC-047](../standards/13-standard-conflicts.md) (OpenID Connect requires OAuth 2.0)
- Opened: 2026-12-22
- Decided: 2026-12-22
- Decision maker: repository owner (user)
- Supersedes / superseded by: none; changes rule [DEC-013](DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K11 Q13e

## Why

- FR-001 requires single sign-on. DEC-013 K11 Q13e deferred OpenID Connect until a browser client
  or identity federation exists, and this product adds both.
- The service name sets the `services/` folder, the Java package, the Maven coordinates, the
  database, and the `<service>.features.*` and `kbi.<service>.*` prefixes of every milestone.
- FR-004 lets an administrator create a project, but FR-002 defines roles only for members of a
  project, so no role covers the creation of the first one.

## Where

The service of PRD-001, its local deployment (`deploy/local/compose.yaml`) and its tests. Later
milestones extend the same service and inherit all three choices.

## When

From PRD-001. Revisit the provider when a hosted environment exists, and the token handling when
PRD-006 adds the web console, which keeps no HTTP session (DEC-013 K30 Q2).

## How

### Recommendation and question

In every option the service is a stateless OAuth 2.0 resource server: it validates the signature,
algorithm, issuer, audience and lifetime of an access token, keeps no session and stores no
password. A member is identified by the token's `sub` claim. The browser login flow belongs to
PRD-006.

**Q1. Which identity provider?**

- A (recommended): Keycloak in the local Compose deployment. The service stays provider-neutral.
- B: an existing hosted provider (Google, Microsoft Entra ID, Auth0, Okta); you register a client.
- C: no provider yet; the service only takes an issuer and keys from configuration, and the local
  deployment cannot be used until a provider is chosen.

**Q2. What is the service name?** Recommended: `control-plane`, as the PRD proposes.

**Q3. Who may create a project?**

- A (recommended): a person whose token carries the platform role `platform-admin`, assigned in
  the identity provider. The creator becomes the project's first administrator.
- B: the subjects listed in the service configuration.
- C: every authenticated person, who then becomes its administrator.

### User decision

Answered by the user on 2026-12-22, in the conversation that asked to implement PRD-001:

- **Q1: A.** Keycloak in the local Compose deployment. The service stays provider-neutral.
- **Q2: `factory`.** Not the recommended `control-plane`. The service is `services/factory`, with
  package `com.kbi.factory`, flags `factory.features.*` and metrics `kbi.factory.*`.
- **Q3: A.** A person whose token carries the platform role `platform-admin` may create a
  project and becomes its first administrator.

Revised by the user on 2026-12-22, after the implementation: "I want to allow any user can create
project and become the first admin".

- **Q3: C.** This supersedes the answer A above. Every authenticated person may create a project
  and becomes its first administrator. "Any user" means any account of the identity provider;
  a request without a valid token is still rejected (FR-001), and self-registration in Keycloak
  stays off. The platform role `platform-admin`, its claim settings and its realm role are
  removed, since nothing else used them. FR-004 of PRD-001 says so.

Rule changed: DEC-013 K11 Q13e. OpenID Connect is adopted as the single sign-on of `factory`; the
rest of K11 stays in force.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 A Keycloak | Runs on this machine with no external account; end-to-end tests can obtain real tokens | One more container to run and keep updated | FR-001 |
| Q1 B Hosted provider | No identity server to operate | Needs an account, client registration and network access; automated tests cannot sign in without a second setup | FR-001 |
| Q1 C None yet | Smallest change | The deployed service rejects every request | FR-001 only in tests |
| Q3 A Platform role | Assigned and revoked in one place; no redeploy | Relies on a provider-specific claim name, set by configuration | FR-004 |
| Q3 B Configured subjects | Works with any provider | Changing administrators needs a redeploy | FR-004 |
| Q3 C Anyone | Simplest; no role to assign | Any account in the provider can create any number of projects, and a 409 on a taken name shows that some project has that name | FR-004 as revised; no limit per person |

## Anti-patterns

Keeping a login session or a password store in the service, accepting a token without checking its
issuer and audience, or letting a project role grant platform rights.

## Verification

PRD-001 records the choices. The `*IT` tests of `services/factory` send real signed tokens, and
`ProjectsE2E` signs in at a real Keycloak (`python3 scripts/test-deployed.py factory`).

The dependants of DEC-013 K11 Q13e changed with the implementation: the ASVS matrix treats factory
as an OAuth 2.0 resource server (V6.8, V10.3 checked by rules; V10.4, V10.6 and V10.7 reviewed in
the Keycloak realm), STD-SEC-04 waits for an OpenID Connect client (PRD-006), and the
`identity-federation` trigger says so.

Also part of the choice of Keycloak: its image is built from `deploy/local/keycloak/` with the
realm in it, and its secrets belong to the `factory` entry of `scripts/deliver-local.py`.
