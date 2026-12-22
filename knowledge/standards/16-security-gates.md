# 16. Security quality gates

## What

The security quality gate catalog for Spring Boot services: 20 gates (SEC-01 to SEC-20), each with its verifiers and blocking condition, and 78 checklist rules with stable IDs. A gate blocks the merge when its policy is violated, when its evidence is missing, or when its scanner fails.

Source: the user-supplied catalog "Security quality gates for Spring Boot backend", adopted with the choices of [DEC-008](../decisions/DEC-008-security-quality-gates.md). Rule and gate IDs are unchanged. The catalog calls its thresholds and its YAML specification proposals; the decided thresholds are recorded here.

## Why

Security controls that are only configured, or only reviewed, can regress silently. Each rule here maps to a deterministic check: a static rule, a scan with a threshold, or a tagged test that must run and pass. Missing reports, skipped tests and expired exceptions never count as success.

## Where

| Part | Location |
|---|---|
| Registry | [`config/standards/security-gates.json`](../../config/standards/security-gates.json) |
| Behavioral rules | Tagged `*IT` tests, checked by `scripts/check-integration-tests.py` ([15-integration-tests.md](15-integration-tests.md)) |
| Token validation tests | [`config/conftest/policy/integration.rego`](../../config/conftest/policy/integration.rego) |
| Static rules | [`config/semgrep/rules/`](../../config/semgrep/rules/java-security.yaml) and the ArchUnit rule `ARCH-SECURITY-COMPONENTS` ([config/archunit/README.md](../../config/archunit/README.md)) |
| Vulnerability and license thresholds | `scripts/dependency-gate.py` ([config/trivy/README.md](../../config/trivy/README.md)) |
| Secrets | `scripts/check-secrets.sh` ([config/gitleaks/README.md](../../config/gitleaks/README.md)) |

## When

Static rules, scans and thresholds apply to every service. A behavioral rule applies when a service declares or shows one of its capabilities, using the vocabulary of the [integration test catalog](15-integration-tests.md#when) and these additions:

| Capability | Meaning | Detected from |
|---|---|---|
| `security` | The service uses Spring Security | `spring-boot-starter-security`, `spring-boot-starter-oauth2-resource-server`, `spring-boot-starter-security-oauth2-resource-server`, `spring-boot-starter-oauth2-client`, `spring-boot-starter-security-oauth2-client`, `spring-security-config`, `spring-security-web`; `@EnableWebSecurity`, `@EnableWebFluxSecurity`, `@EnableMethodSecurity` |
| `password-authentication` | The service verifies passwords it stores | declared only |
| `encryption` | The service encrypts data at rest | declared only |

A conditional rule depends on a feature the service may not have, such as refresh tokens or CORS for browser clients. It may be listed in `notApplicable` with a reason. An unconditional rule can only be waived by a decided record, with an expiry date (DEC-008 Q2).

## How

### Gates

| Gate | Name | Blocks when | Verification | State |
|---|---|---|---|---|
| SEC-01 | Static application security testing (SAST) | Blocking security finding detected | semgrep | enforced |
| SEC-02 | Software composition analysis (SCA) | Vulnerability exceeds policy threshold | trivy | enforced |
| SEC-03 | Secret detection | Unapproved secret detected | gitleaks, semgrep | enforced |
| SEC-04 | Authentication | Invalid credentials or tokens accepted | conftest, tagged tests | enforced |
| SEC-05 | Authorization | Unauthorized operation succeeds | tagged tests | enforced |
| SEC-06 | Input validation | Input violating security contract accepted | tagged tests | enforced |
| SEC-07 | Injection prevention | Unsafe code pattern or successful injection | semgrep, tagged tests | enforced |
| SEC-08 | Sensitive data protection | Sensitive data exposed or improperly protected | semgrep, tagged tests | enforced |
| SEC-09 | Security configuration | Prohibited configuration detected | semgrep, tagged tests | enforced |
| SEC-10 | API security | API security contract violated | schemathesis | enforced |
| SEC-11 | Multi-tenant isolation | Cross-tenant access succeeds | tagged tests | enforced |
| SEC-12 | Security architecture | Security boundary violated | archunit | enforced |
| SEC-13 | Dynamic application security testing (DAST) | Runtime finding exceeds threshold | zap | enforced |
| SEC-14 | Container security | Prohibited vulnerability or image configuration | trivy, conftest | enforced |
| SEC-15 | Infrastructure security | Deployment violates security policy | conftest | enforced |
| SEC-16 | Software supply chain security | Required SBOM, signature or provenance missing or invalid | cyclonedx, maven-enforcer | enforced |
| SEC-17 | License compliance | Prohibited license detected | trivy | enforced |
| SEC-18 | Security logging and auditing | Required audit event missing or sensitive data logged | semgrep, tagged tests | enforced |
| SEC-19 | Abuse protection | Rate or concurrency limit violated | tagged tests | enforced |
| SEC-20 | Security regression | Previously fixed vulnerability reproduced | Trigger: security-fix | not-yet-applicable |

The security requirement baseline is OWASP ASVS 5.0.0 Level 2
([DEC-013](../decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K11 Q12). The
[ASVS matrix](../../config/standards/asvs.json) maps each of its 253 Level 1 and 2
requirements to the rules here that check it, a manual review, a recorded gap or a reason it
does not apply.

Decided thresholds ([DEC-008](../decisions/DEC-008-security-quality-gates.md)):

| Verification | Blocks |
|---|---|
| Static security rules (Semgrep, ArchUnit) | Any finding; inline `nosemgrep` comments are ignored |
| Known vulnerabilities (Trivy) | CRITICAL or HIGH with a fixed version (Q6) |
| Licenses (Trivy) | A package whose licenses are all in the forbidden category (Q7) |
| Secrets (Gitleaks) | Any finding |
| Behavioral rules | A required rule without a passing tagged test; a skipped, failing or erroring one (Q2) |
| Exceptions | Only through a decided record; expired ones block |
| Scanner failure or missing report | Always |

### Tagging

A behavioral rule is verified exactly like an integration rule: an `*IT` test carries `@Tag("<RULE-ID>")`, for example `@Tag("AUTHN-06")`. When a rule names another rule in *Same as*, a passing test tagged with either ID counts for both.

Token validation rules (`AUTHN-02` to `AUTHN-07`, and `AUTHN-004` to `AUTHN-006` of the integration catalog) need real signed tokens. Their test classes must not use the `jwt()`, `opaqueToken()`, `mockJwt()` or `mockOpaqueToken()` request post-processors, `@WithMockUser` or `@WithUserDetails`, or a mocked `JwtDecoder` or `OpaqueTokenIntrospector` (DEC-008 Q3).

### Static rules

| Rule | Detects |
|---|---|
| `kbi.java.sql-injection` | SQL built by concatenation or formatting passed to JDBC, JPA or `JdbcClient` (INPUT-06) |
| `kbi.java.command-injection` | `Runtime.exec` or `ProcessBuilder` with a non-constant argument (INPUT-07) |
| `kbi.java.spel-injection` | A SpEL expression parsed from a non-constant value (INPUT-08) |
| `kbi.java.unsafe-deserialization` | Java serialization, `XMLDecoder`, Jackson default typing, `@JsonTypeInfo(use = Id.CLASS)` (INPUT-10) |
| `kbi.java.hardcoded-crypto-key` | Literal or zero keys and IVs in `SecretKeySpec`, `IvParameterSpec`, `GCMParameterSpec`, `PBEKeySpec` (DATA-04) |
| `kbi.java.weak-cryptography` | MD5, SHA-1, DES, 3DES, RC2, RC4, Blowfish, ECB and mode-less `AES` (DATA-05) |
| `kbi.java.weak-password-encoder` | `NoOpPasswordEncoder`, `StandardPasswordEncoder` and other digest encoders (AUTHN-12) |
| `kbi.java.insecure-tls` | Trust-all trust managers, disabled host name verification (DATA-08) |
| `kbi.java.default-credentials` | `User.withDefaultPasswordEncoder()` and literal builder passwords (CONFIG-06) |
| `kbi.config.actuator-exposure-all` | `management.endpoints.web.exposure.include` with `*` (CONFIG-01) |
| `kbi.config.error-stacktrace` | `server.error.include-stacktrace` other than `never` (CONFIG-05) |
| `ARCH-SECURITY-COMPONENTS` | JWT libraries outside `bootstrap` and `adapter.in.web`; cryptography outside `adapter.out`; password encoder implementations and environment access outside `bootstrap`; security context changes outside `bootstrap` and `adapter.in` (ARCH-SEC-03 to ARCH-SEC-06, ARCH-SEC-08) |

### AUTHN Authentication

Gates: SEC-04. Catalog tools: Spring Security Test, MockMvc, JUnit, Testcontainers.

| ID | Verification | Expected result | Applies | Same as |
|---|---|---|---|---|
| AUTHN-01 | Missing access token | HTTP 401 | always with `jwt-authentication` | AUTHN-003 |
| AUTHN-02 | Invalid JWT signature | HTTP 401 | always with `jwt-authentication` | AUTHN-005 |
| AUTHN-03 | Expired access token | HTTP 401 | always with `jwt-authentication` | AUTHN-004 |
| AUTHN-04 | Invalid issuer | HTTP 401 | always with `jwt-authentication` | — |
| AUTHN-05 | Invalid audience | HTTP 401 | always with `jwt-authentication` | — |
| AUTHN-06 | Unsupported signing algorithm | HTTP 401 | always with `jwt-authentication` | — |
| AUTHN-07 | Refresh token used as access token | HTTP 401 | conditional with `jwt-authentication` | — |
| AUTHN-08 | Revoked token, where revocation required | HTTP 401 | conditional with `jwt-authentication` | AUTHN-008 |
| AUTHN-09 | Valid access token | Authentication succeeds | always with `jwt-authentication` | AUTHN-001 |
| AUTHN-10 | Incorrect credentials | Authentication fails | always with `password-authentication` | AUTHN-002 |
| AUTHN-11 | Refresh token replay when rotation enabled | Rejected | conditional with `jwt-authentication` | — |
| AUTHN-12 | Password storage | Approved password hashing algorithm | always with `password-authentication` | — |

### AUTHZ Authorization

Gates: SEC-05. Catalog tools: Spring Security Test, MockMvc, JUnit.

| ID | Verification | Expected result | Applies | Same as |
|---|---|---|---|---|
| AUTHZ-01 | Missing required permission | HTTP 403 | always with `rbac` | AUTHZ-002 |
| AUTHZ-02 | Incorrect role | HTTP 403 | always with `rbac` | — |
| AUTHZ-03 | Access another user's resource | Denied | conditional with `rbac` | AUTHZ-004 |
| AUTHZ-04 | Administrative endpoint accessed by ordinary user | Denied | conditional with `rbac` | — |
| AUTHZ-05 | Unauthorized method invocation | AccessDeniedException | conditional with `rbac` | AUTHZ-003 |
| AUTHZ-06 | Privilege escalation | Denied | always with `rbac` | AUTHZ-005 |
| AUTHZ-07 | Authorized request | Allowed | always with `rbac` | AUTHZ-001 |
| AUTHZ-08 | Endpoint without explicit authorization policy | Build fails under proposed policy | always with `security` and `rest-api` | CONFIG-07 |

### INPUT Input validation and injection prevention

Gates: SEC-06, SEC-07. Catalog tools: MockMvc, Bean Validation, jqwik, Semgrep, FindSecBugs, Testcontainers.

| ID | Verification | Expected result | Applies | Same as |
|---|---|---|---|---|
| INPUT-01 | Missing required fields | Rejected | always with `rest-api` | — |
| INPUT-02 | Oversized request body | Rejected | always with `rest-api` | — |
| INPUT-03 | Invalid field format | Rejected | always with `rest-api` | — |
| INPUT-04 | Invalid numeric range | Rejected | conditional with `rest-api` | — |
| INPUT-05 | Unauthorized property assignment | Protected fields unchanged | conditional with `rest-api` | — |
| INPUT-06 | SQL injection | No unintended database operation | always with `relational-database` | — |
| INPUT-07 | OS command injection | No unauthorized command execution | conditional with `rest-api` or `messaging` | — |
| INPUT-08 | SpEL injection | No unauthorized evaluation | conditional with `rest-api` or `messaging` | — |
| INPUT-09 | Path traversal | Denied | conditional with `rest-api` | — |
| INPUT-10 | Unsafe deserialization | Rejected | conditional with `rest-api` or `messaging` | — |
| INPUT-11 | SSRF | Prohibited destination blocked | conditional with `external-http-client` | — |
| INPUT-12 | Malformed JSON | Rejected safely | always with `rest-api` | — |

### DATA Sensitive data protection

Gates: SEC-08. Catalog tools: JUnit, Semgrep, Testcontainers.

| ID | Verification | Expected result | Applies | Same as |
|---|---|---|---|---|
| DATA-01 | Password in API response | Never exposed | always with `password-authentication` and `rest-api` | — |
| DATA-02 | Access token in logs | Never exposed | always with `jwt-authentication` | — |
| DATA-03 | Fields requiring encryption | Encrypted at rest | always with `encryption` | — |
| DATA-04 | Hardcoded encryption key | Build fails | always (static) | — |
| DATA-05 | Prohibited cryptographic algorithm | Build fails | always (static) | — |
| DATA-06 | Key rotation | Old and new data handled according to policy | always with `encryption` | — |
| DATA-07 | Modified AES-GCM ciphertext | Decryption rejected | always with `encryption` | — |
| DATA-08 | TLS certificate validation disabled | Build fails | always (static) | — |
| DATA-09 | Invalid TLS certificate | Connection rejected | conditional with `external-http-client` | — |

### CONFIG Security configuration

Gates: SEC-09. Catalog tools: ArchUnit, Semgrep, Spring Boot Test.

| ID | Verification | Expected result | Applies | Same as |
|---|---|---|---|---|
| CONFIG-01 | Production Actuator endpoints | Only approved endpoints exposed | always with `observability` | — |
| CONFIG-02 | Swagger/OpenAPI endpoints | Disabled or protected according to policy | conditional with `rest-api` | — |
| CONFIG-03 | CORS | Only approved origins permitted | conditional with `rest-api` | — |
| CONFIG-04 | CSRF | Appropriate for authentication mechanism | always with `security` and `rest-api` | — |
| CONFIG-05 | Exception stack trace | Not exposed to clients | always with `rest-api` | ERR-004 |
| CONFIG-06 | Default credentials | Prohibited | always (static) | — |
| CONFIG-07 | Security filter chain coverage | Every endpoint has intended security policy | always with `security` and `rest-api` | — |
| CONFIG-08 | Management endpoints | Protected according to policy | always with `observability` and `security` | — |
| CONFIG-09 | Session management | Matches application security model | always with `security` and `rest-api` | — |

### TENANT Multi-tenant isolation

Gates: SEC-11. Catalog tools: JUnit, Testcontainers, REST Assured, ArchUnit.

| ID | Verification | Expected result | Applies | Same as |
|---|---|---|---|---|
| TENANT-01 | Read another tenant's resource | Denied | always with `multi-tenant` | TENANT-001 |
| TENANT-02 | Update another tenant's resource | Denied | always with `multi-tenant` | TENANT-002 |
| TENANT-03 | Delete another tenant's resource | Denied | always with `multi-tenant` | TENANT-003 |
| TENANT-04 | List resources | Only authorized tenant data returned | always with `multi-tenant` | TENANT-004 |
| TENANT-05 | Manipulated tenant identifier | Denied | always with `multi-tenant` | — |
| TENANT-06 | Cache key isolation | No cross-tenant leakage | always with `multi-tenant` and `cache` | TENANT-005 |
| TENANT-07 | Background job tenant context | Correct tenant selected | always with `multi-tenant` and `scheduled-job` | — |
| TENANT-08 | Kafka event tenant context | Correct tenant selected | always with `multi-tenant` and `messaging` | TENANT-006 |
| TENANT-09 | Missing required tenant context | Rejected | always with `multi-tenant` | TENANT-007 |

### ARCH-SEC Security architecture

Gates: SEC-12. Catalog tools: ArchUnit, Semgrep.

| ID | Verification | Expected result | Applies | Same as |
|---|---|---|---|---|
| ARCH-SEC-01 | Framework-independent domain cannot depend on Spring Security | ArchUnit | always (static) | — |
| ARCH-SEC-02 | Controller cannot directly access persistence repositories | ArchUnit | always (static) | — |
| ARCH-SEC-03 | JWT processing restricted to approved components | ArchUnit | always (static) | — |
| ARCH-SEC-04 | Cryptography restricted to approved components | ArchUnit, Semgrep | always (static) | — |
| ARCH-SEC-05 | Secrets accessed through approved providers | ArchUnit, Semgrep | always (static) | — |
| ARCH-SEC-06 | Password hashing restricted to approved implementations | ArchUnit, Semgrep | always (static) | — |
| ARCH-SEC-07 | Protected entry points declare approved authorization policies | ArchUnit, custom rules | always with `security` and `rest-api` | CONFIG-07 |
| ARCH-SEC-08 | Security context modification restricted to approved components | ArchUnit | always (static) | — |

### AUDIT Auditing

Gates: SEC-18. Catalog tools: JUnit, Logback ListAppender.

| ID | Verification | Expected result | Applies | Same as |
|---|---|---|---|---|
| AUDIT-01 | Failed authentication | Security event recorded | always with `security` | — |
| AUDIT-02 | Authorization failure | Security event recorded | always with `security` | — |
| AUDIT-03 | Permission modification | Audit record created | conditional with `security` | — |
| AUDIT-04 | Sensitive operation | Actor and operation recorded | conditional with `security` | — |
| AUDIT-05 | Sensitive audit fields | Redacted | always with `security` | — |

### ABUSE Abuse protection

Gates: SEC-19. Catalog tools: JUnit, Testcontainers, k6.

| ID | Verification | Expected result | Applies | Same as |
|---|---|---|---|---|
| ABUSE-01 | Rate limit exceeded | Rejected, typically HTTP 429 | always with `rate-limiter` | RES-010 |
| ABUSE-02 | Concurrency limit exceeded | Rejected or bounded | conditional with `rest-api` | — |
| ABUSE-03 | Excessive pagination size | Rejected or capped | conditional with `rest-api` | — |
| ABUSE-04 | Repeated failed login attempts | Throttled according to policy | always with `password-authentication` | — |
| ABUSE-05 | Distributed rate limiting | Enforced across instances | conditional with `rate-limiter` | — |
| ABUSE-06 | Excessive processing duration | Timeout enforced | conditional with `rest-api` | — |

### Not adopted

The catalog's `security-gates.yaml`, result JSON and quality gate engine are replaced by the registry and the existing check scripts. CodeQL, FindSecBugs, TruffleHog, OSV-Scanner, OWASP Dependency-Check, Grype and ORT are alternatives to adopted tools. An ASVS level is `STD-SEC-01`, not yet selected.

## Trade-offs

Rule tags and thresholds make security evidence checkable and stop agents from dropping criteria. They prove that the listed checks ran, not that the service is secure: pattern rules miss variants, and a passing test proves only what it asserts. HIGH vulnerability blocking and license scanning add failures that need no code change.

Related: [security standards](04-security-standards.md), [standards conflicts](13-standard-conflicts.md) (STC-059, STC-061) and [principle conflicts](../principles/12-principle-conflicts.md#security) (PC-041).

## Anti-patterns

Tagging a test that authenticates with `@WithMockUser` as proof of token validation; marking an unconditional rule not applicable; suppressing a finding inline; accepting a vulnerability or license without an expiring decision; and treating a green pipeline as complete security assurance.

## Verification

`python3 scripts/check-standards-registry.py` checks that this document and the registry list the same gates, capabilities and rules. The behavioral rules are checked by `python3 scripts/check-integration-tests.py`, the static rules by `./scripts/check-semgrep.sh` and `./scripts/check-architecture.sh`, the thresholds by `./scripts/check-dependencies.sh`, and token validation tests by `./scripts/check-policies.sh`. Each has a self-test with failing and passing fixtures.
