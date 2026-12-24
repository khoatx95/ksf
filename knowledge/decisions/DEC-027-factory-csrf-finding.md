# DEC-027: Accept the SonarQube Cloud CSRF finding in the factory

## What

Accept one SonarQube Cloud finding instead of changing the code it reports.

- Status: decided
- Conflict / relationship IDs: none
- Opened: 2026-12-24
- Decided: 2026-12-24
- Decision maker: repository owner
- Supersedes / superseded by: none

## Why

Rule `java:S4502` ("Make sure disabling Spring Security's CSRF protection is safe here") reports
`CsrfProtection.forBearerTokens`, which narrows CSRF protection with
`requireCsrfProtectionMatcher`. It is the only vulnerability in the new code of `dev`, and it
fails the quality gate on the new-code security rating.

The API and the MCP server accept bearer tokens only, which a browser does not add to a
cross-site request by itself.

## Where

- Project `khoatx95_ksf`, branch `dev`, finding `AaKox8q-3qMpU4Nw9zu4`.
- `services/factory/src/main/java/com/kbi/factory/bootstrap/CsrfProtection.java`, used by
  `SecurityConfig` and `McpSecurityConfig`.

## When

The acceptance covers this finding only. Review it when a security filter chain of the factory
accepts a credential that a browser adds by itself (a session or authentication cookie, HTTP
Basic, a client certificate), or when `CsrfProtection` changes which requests it protects.

## How

### Recommendation and question

Accept the finding: protection stays on for every state-changing request that carries a cookie,
and no token is issued, so such a request without a bearer token is refused.

### User decision

The owner instructed: "Accept the finding in SonarCloud" (2026-12-24). No further rationale was
given. The finding is set to "Accepted" in SonarQube Cloud; the rule stays active.

## Trade-offs

| Option | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Accept the finding | Keeps requests without credentials answered 401 | The exception must be reviewed if authentication changes | CSRF protection where a cookie is carried (`CONFIG-04`) |
| Keep Spring Security's default matcher | No exception to maintain | State-changing requests without a credential would be answered 403, not 401 | Unmet: the 401 behaviour tested by `AuthorizationIT` |

## Anti-patterns

Deactivating `java:S4502` in the quality profile, excluding the file from analysis, or reading
this record as approval to disable CSRF protection elsewhere.

## Verification

- `AuthorizationIT` checks that a state-changing request with a cookie and no bearer token is
  answered 403, and one with no credential 401.
- In SonarQube Cloud, the finding shows "Accepted" and the quality gate of `dev` no longer fails
  on the new-code security rating.
