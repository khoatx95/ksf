# 4. Security standards

## What

Security standards define applicable protection requirements and identity or access conventions.

Source: [Spring Boot Standards — shared conversation](https://chatgpt.com/s/t_6b0e27686b7c8191b435c733e157ca99).

## Why

They address inconsistent control strength, credential exposure, and security-sensitive behavior left without verification.

## Where

Apply them at application entry points, trust boundaries, authorization, transport, credential storage, and audit facilities.

## When

Use the requirements applicable to the data, callers, and trust boundaries of the selected service profile.

Applicability, enforcement levels, and tool choices follow the
[standards catalog guidance](README.md); this list does not select every tool or
make every convention mandatory for every service.

## How

| Standard | Purpose |
|---|---|
| OWASP ASVS | Application security requirements |
| OWASP Top 10 | Common application security risks |
| OAuth 2.0 | Delegated authorization |
| OpenID Connect | Authentication and identity |
| RFC 7519 | JSON Web Token (JWT) |
| TLS | Secure network communication |
| RBAC / ABAC conventions | Access control |
| Secret management | Protect sensitive credentials |
| Password storage conventions | Secure password hashing |
| Audit logging | Track security-sensitive activities |
| Data masking | Protect sensitive information |

Common tools: Spring Security, Vault, Trivy, OWASP Dependency-Check.

## Trade-offs

Standardized controls improve consistency and reviewability; they add operational work and may affect performance or access workflows.

Related: [standards conflicts and decision questions](13-standard-conflicts.md).

## Anti-patterns

Confusing authentication with authorization, treating a token format as a complete security policy, and declaring compliance solely from tool installation.

## Verification

Verify relevant security requirements through access and input tests, configuration review, dependency checks, and evidence for sensitive operations.

The [security quality gates](16-security-gates.md) map these standards to gates, static rules, thresholds and tagged tests ([DEC-008](../decisions/DEC-008-security-quality-gates.md)).
