# 10. Configuration standards

## What

Configuration standards define how settings, secrets, and feature controls reach a running service.

Source: [Spring Boot Standards — shared conversation](https://chatgpt.com/s/t_6b0e27686b7c8191b435c733e157ca99).

## Why

They address environment drift, invalid startup state, hardcoded deployment assumptions, and inconsistent runtime behavior.

## Where

Apply them to typed configuration, environment variables, profiles, secret injection, and feature-flag management.

## When

Use them when deploying the same service into different environments or changing runtime controls.

Applicability, enforcement levels, and tool choices follow the
[standards catalog guidance](README.md); this list does not select every tool or
make every convention mandatory for every service.

## How

| Standard | Purpose |
|---|---|
| Twelve-Factor App | Cloud-ready application practices |
| Externalized configuration | Separate configuration from code |
| Environment variable conventions | Consistent configuration naming |
| Spring profile conventions | Environment-specific configuration |
| Configuration validation | Detect invalid configuration at startup |
| Feature flag conventions | Control feature availability |
| Secret injection conventions | Secure runtime configuration |

## Trade-offs

External settings support artifact reuse; configuration combinations and overrides add validation and operational complexity.

Related: [standards conflicts and decision questions](13-standard-conflicts.md).

## Anti-patterns

Rebuilding an artifact to change settings, relying on undocumented profile overrides, embedding secrets, and enabling flags without defined behavior.

## Verification

Verify configuration precedence, startup validation for missing or invalid values, secret injection, and representative feature-flag states.
