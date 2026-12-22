# DEC-020: MCP server, agent authentication and limits of the factory

## What

The library of the MCP server, how an agent obtains its token, what the token is bound to and where
requests are limited, for [PRD-004](../../docs/prd/PRD-004-mcp-server-and-agent-claims.md).

- Status: decided
- Conflict / relationship IDs: [STC-047](../standards/13-standard-conflicts.md) (OpenID Connect requires OAuth 2.0)
- Opened: 2026-12-22
- Decided: 2026-12-22
- Decision maker: repository owner (user)
- Supersedes / superseded by: none

## Why

- Spring AI is not an approved Maven group
  ([DEC-013](DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K23 Q2).
- The user's agent runs outside the factory and needs a token.
- K11 Q13b limits a token endpoint to 20 requests per minute per client address.

## Where

`services/factory`, its Keycloak realm and its local deployment.

## When

From PRD-004. Revisit the client registration when a wanted MCP client cannot use a pre-registered
client ID, and the limit when a hosted environment exists.

## How

### Recommendation and question

- **Q1. Library:** Spring AI 2.1 (recommended), the official MCP Java SDK, or no library.
- **Q2. Agent token:** issued by the factory (recommended), the OAuth 2.0 flow through Keycloak, or a
  CLI command.
- **Q3. Client ID:** one pre-registered public client (recommended), or Dynamic Client Registration.
- **Q4. Token binding:** the person's identity with a check on every call (recommended), or one
  project per token.
- **Q5. Limit:** a proxy in front of Keycloak (recommended), a limit on the MCP endpoint, or none.

### User decision

The user instructed on 2026-12-22: "Ask me to answer open question for prd 004-014 including from
prd 002 then approve all of them". The answers given in that conversation:

- **Q1: Spring AI 2.1.** Its stateless server (protocol revision 2026-07-28) keeps no session.
- **Q2: OAuth 2.0 through Keycloak.** Not the recommended factory-issued token.
- **Q3: one pre-registered public client** with PKCE.
- **Q4: one project per token.** Not the recommended check per call.
- **Q5: on the MCP endpoint.** Not the recommended proxy.

Conditions:

- The group `org.springframework.ai` is approved and is added to
  `config/conftest/policy/dependencies.rego` with its first use. Spring AI 2.1.1 is built on Spring
  Boot 4.2.1, so the parent of `factory` moves from 4.2.0 to 4.2.1 with it.
- The limit is 120 requests per minute per client address on the MCP endpoint (see the change below;
  the first answer was 20).
- Keycloak brute-force protection is on in the factory realm.
- If Keycloak cannot bind a token to one project without a preview feature or custom code that
  cannot be tested, ask the user again before changing the binding.

Rule changed: DEC-013 K11 Q13b, for agent tokens of `factory` only. Keycloak's token endpoint has
no limit per client address; the MCP endpoint has one instead.

Changed on 2026-12-22: the user instructed "raise the MCP limit to 120 requests a minute". This
replaces only the number in Q5; the place of the limit and its key stay as decided.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 Spring AI | Supports the Spring Boot line in use; little protocol code | A new dependency group and a parent upgrade | PRD-004 FR-001 |
| Q2 OAuth flow | Standard for MCP clients; the factory issues no credential | More Keycloak configuration | PRD-004 FR-002 |
| Q3 Pre-registered client | No unknown software registers itself | A client that requires self-registration cannot connect | PRD-004 FR-002 |
| Q4 One project per token | A leaked token reaches one project | Custom Keycloak configuration for projects created at run time | PRD-004 FR-002 |
| Q5 MCP endpoint | No new component | The token endpoint is unlimited; 120 calls per minute also bounds a working agent | PRD-004 NFR-003; K11 Q13b unmet at Keycloak |

## Anti-patterns

- Accepting a token that is bound to no project or to another one.
- Turning on Dynamic Client Registration to make a client work.
- Reading this exception as one for any other token endpoint.

## Verification

PRD-004 records the choices in FR-001, FR-002, FR-010, NFR-003 and its acceptance criteria. Its
implementation tests the token binding, the 121st request and authentication with a real Keycloak.
