# DEC-008: Security quality gates for Spring Boot services

## What

Decide how the security quality gate catalog the user supplied ("Security quality gates
for Spring Boot backend") becomes deterministic verification for services under
`services/`. The decision covers which security rules a service must verify, which
static rules block, the vulnerability and license thresholds, and which gates wait for
artifacts that do not exist yet.

- Status: decided
- Conflict / relationship IDs: PC-041, PC-051, STC-059, STC-061
- Opened: 2026-12-03
- Decided: 2026-12-03
- Decision maker: repository owner (user), in the session that requested the tooling
- Supersedes / superseded by: Q6 supersedes the severity threshold of
  [DEC-002](DEC-002-vulnerability-and-api-compatibility-gates.md) Q1 (CRITICAL only); its
  exception mechanism stays. Builds on
  [DEC-007](DEC-007-integration-tests.md) (rule tags and the Failsafe evidence gate).

## Why

The catalog lists 20 gates (SEC-01 to SEC-20) and 78 checklist rules with stable IDs:
`AUTHN-01` to `AUTHN-12`, `AUTHZ-01` to `AUTHZ-08`, `INPUT-01` to `INPUT-12`, `DATA-01`
to `DATA-09`, `CONFIG-01` to `CONFIG-09`, `TENANT-01` to `TENANT-09`, `ARCH-SEC-01` to
`ARCH-SEC-08`, `AUDIT-01` to `AUDIT-05` and `ABUSE-01` to `ABUSE-06`. It proposes
blocking thresholds and says that missing reports, scanner failures and expired
exceptions block. It calls its YAML specification and thresholds proposals, not
industry requirements.

Confirmed facts:

- Some gates already exist:

  | Gate | Existing verification | Blocking today |
  |---|---|---|
  | SEC-01 SAST | Repository Semgrep rules: hard-coded secrets, sensitive data in logs | Any finding |
  | SEC-02 SCA | Trivy 0.77.0 on dependency manifests ([DEC-002](DEC-002-vulnerability-and-api-compatibility-gates.md)) | CRITICAL with a fixed version |
  | SEC-03 Secrets | Gitleaks 8.30.1 on Git history | Any finding |
  | SEC-04, SEC-05, SEC-11 | Integration catalog rules `AUTHN-001`–`008`, `AUTHZ-001`–`006`, `TENANT-001`–`009` ([DEC-007](DEC-007-integration-tests.md)) | Missing, skipped or failing tagged `*IT` test |
  | SEC-12 | ArchUnit: Spring (including Spring Security) forbidden in the core; inbound adapters cannot use outbound adapters; security configuration only in `bootstrap` | Any violation |

- About 20 checklist rules restate an integration catalog rule. For example, `AUTHN-01`
  (missing token, HTTP 401) is `AUTHN-003`, and `CONFIG-05` (no stack trace) is
  `ERR-004`. The other checklist rules are new: unsupported signing algorithm, refresh
  token used as access token, oversized bodies, mass assignment, injection classes,
  encryption, CORS, CSRF, Actuator exposure, audit events and abuse limits.
- The registered security standards `STD-SEC-01` (ASVS), `STD-SEC-03` (OAuth 2.0),
  `STD-SEC-05` (JWT), `STD-SEC-07` (RBAC/ABAC), `STD-SEC-09` (password storage) and
  `STD-SEC-10` (audit logging) are not yet applicable, waiting for a service.
- Trivy's license scanner reads Maven poms with the pinned version (checked on
  2026-12-03). It classifies licenses as forbidden (for example AGPL-3.0), restricted
  (GPL, LGPL), reciprocal (EPL, MPL), notice (Apache-2.0, MIT) and unencumbered. A
  dual-licensed package is listed once per license. Logback, Spring Boot's default
  logger, appears as both EPL-1.0 (reciprocal) and LGPL-2.1 (restricted), so a rule that
  blocks every restricted license would fail every service.
- No service has a container image, deployment manifest or release artifact, so
  container scanning, infrastructure policy, DAST, SBOM signing and provenance have
  nothing to check.
- SpotBugs (and so FindSecBugs) is not adopted ([DEC-001](DEC-001-principle-verification-tooling.md),
  [DEC-004](DEC-004-standards-enforcement.md), STC-061). CodeQL needs GitHub code
  scanning; its results are not reproducible offline.
- `services/` is empty, so no rule can run against a real service yet.

## Where

- Catalog: a new standard `knowledge/standards/16-security-gates.md` and registry
  `config/standards/security-gates.json`, validated by
  `scripts/check-standards-registry.py`.
- Behavioral rules: the DEC-007 evidence gate (`scripts/check-integration-tests.py`) and
  each service's `integration-tests.json`.
- Static rules: `config/semgrep/rules/`, the ArchUnit rule set under `config/archunit/`,
  and `config/conftest/policy/`.
- Thresholds: `scripts/dependency-gate.py` (vulnerabilities) and a new license gate
  beside it.

## When

Decide before the first service is added. Revisit when a service produces a container
image, deployment manifest or release artifact (deferred gates), when a security fix is
first merged (SEC-20), when an ASVS level is selected (`STD-SEC-01`), or when a
threshold proves too noisy.

## How

### Work that does not depend on this decision

- The catalog becomes knowledge document `16-security-gates.md`, with gate and rule IDs
  unchanged. Rules that restate an integration catalog rule cite it.

### Not adopted by default

| Catalog item | Reason |
|---|---|
| `security-gates.yaml`, result JSON and a separate quality gate engine (sections 6, 7, 10) | The catalog calls them illustrative. The repository already keeps registries under `config/` and blocks through its check scripts; the registry records each gate's verifiers, state and trigger |
| CodeQL, FindSecBugs, TruffleHog, OSV-Scanner, OWASP Dependency-Check, Grype, ORT | Alternatives to tools already adopted (Semgrep, Gitleaks, Trivy). SpotBugs is not adopted (STC-061) |
| ASVS Level 2 as the baseline (section 11) | Selecting a versioned ASVS level is `STD-SEC-01`, which stays not yet applicable until a service profile needs it |
| Schemathesis, REST Assured as mandatory tools | The evidence gate checks rule evidence, not which library produced it |

### Recommendation and questions

Eight questions. Answer each one separately.

**Q1. Should the catalog become the security gate standard, with every gate and rule in a registry?**

- **Yes (recommended):** `16-security-gates.md` holds the 20 gates and 78 rules. The
  registry `config/standards/security-gates.json` records, for each gate, its verifiers,
  state (enforced, not yet applicable with a trigger, or deferred) and blocking
  condition; for each rule, whether a test (Q2) or a static rule (Q4, Q5) verifies it.
  A rule that restates an integration catalog rule records it as `sameAs`. The standards
  validator checks that the registry and the document agree.
- No: keep the existing security rows and decide rules when the first service exists.

**Q2. Should behavioral security rules use the DEC-007 evidence gate, required by capability?**

- **Yes (recommended):** the 66 behavioral rules (authentication, authorization, input
  validation, data protection, configuration, tenant isolation, audit and abuse) need a
  passing `@Tag("<RULE-ID>")` test in an `*IT` class, exactly like integration rules.
  Capabilities in `integration-tests.json` decide which apply. For example,
  `jwt-authentication` requires `AUTHN-01` to `AUTHN-06`, `multi-tenant` requires the
  `TENANT` rules, and `rate-limiter` requires `ABUSE-01`. Three capabilities are added:
  - `security`, detected from Spring Security dependencies; it requires the filter chain
    coverage, CSRF, session and audit rules;
  - `password-authentication`, declared; it requires the password storage, incorrect
    credential and repeated-login rules;
  - `encryption`, declared; it requires the encryption-at-rest, key rotation and
    tampered-ciphertext rules.

  A test tagged with either ID of a `sameAs` pair satisfies both. Conditional rules (for
  example refresh token replay, SSRF, CORS) may be listed in `notApplicable` with a
  reason. Waiving an unconditional security rule needs a decided record and an expiry
  date; an expired waiver fails (catalog section 5).
- No: security tests are reviewed by hand; only the existing integration rules gate.

**Q3. Should token validation tests use real signed tokens?**

- **Yes (recommended):** tests tagged with a token validation rule (`AUTHN-02` to
  `AUTHN-07`, `AUTHN-004` to `AUTHN-006`) must not use Spring Security Test shortcuts
  that skip the decoder: the `jwt()` and `opaqueToken()` request post-processors,
  `@WithMockUser`, `@WithUserDetails`, or a mocked `JwtDecoder`. Conftest checks it from
  the test sources. The catalog says mocked authentication alone does not verify
  signature validation.
- No: any test style counts.

**Q4. Should Semgrep block the statically detectable security weaknesses below?**

- **Yes (recommended):** repository-owned Semgrep rules, with fixtures, that fail on:

  | Rules | Detects |
  |---|---|
  | `INPUT-06` | SQL built by string concatenation or formatting passed to `JdbcTemplate`, `NamedParameterJdbcTemplate`, `EntityManager.createQuery` or `createNativeQuery`, or `Statement.execute*` |
  | `INPUT-07` | `Runtime.exec` or `ProcessBuilder` with a non-constant command |
  | `INPUT-08` | `SpelExpressionParser.parseExpression` with a non-constant expression |
  | `INPUT-10` | `ObjectInputStream.readObject`, Jackson `enableDefaultTyping` or `activateDefaultTyping` |
  | `DATA-04` | A string or byte-array literal passed to `SecretKeySpec` or `IvParameterSpec` |
  | `DATA-05`, `AUTHN-12` | MD5, SHA-1, DES, 3DES, RC4, ECB mode; `NoOpPasswordEncoder`, `StandardPasswordEncoder`, `Md5PasswordEncoder`, `LdapShaPasswordEncoder` |
  | `DATA-08` | A trust-all `X509TrustManager`, `NoopHostnameVerifier`, or `HostnameVerifier` returning `true` |
  | `CONFIG-01`, `CONFIG-05`, `CONFIG-06` | `management.endpoints.web.exposure.include: "*"`; `server.error.include-stacktrace: always`; a literal `spring.security.user.password` |

  These rules find patterns, not every vulnerability; the behavioral rules (Q2) still
  apply. CodeQL and FindSecBugs are not added.
- No: Semgrep keeps its current rules only.

**Q5. Should ArchUnit restrict security libraries to approved packages?**

- **Yes (recommended):** the remaining security architecture rules name approved
  components:

  | Rule | Allowed only in |
  |---|---|
  | `ARCH-SEC-03` JWT processing (`org.springframework.security.oauth2.jwt`, `com.nimbusds.jose`, `com.nimbusds.jwt`, `io.jsonwebtoken`) | `bootstrap`, `adapter.in.web` |
  | `ARCH-SEC-04` Cryptography (`javax.crypto`, `org.springframework.security.crypto.encrypt`, `org.bouncycastle`) | `adapter.out` |
  | `ARCH-SEC-05` Environment access (`System.getenv`, `System.getProperty`) | `bootstrap` |
  | `ARCH-SEC-06` Password encoder implementations (`org.springframework.security.crypto.*` encoders) | `bootstrap` (application code uses the `PasswordEncoder` interface through a port) |
  | `ARCH-SEC-08` Security context changes (`SecurityContextHolder.setContext`, `clearContext`, `createEmptyContext`) | `bootstrap`, `adapter.in` |

  `ARCH-SEC-01` and `ARCH-SEC-02` are already enforced by existing rules, and
  `ARCH-SEC-07` is verified by the filter chain coverage tests (Q2).
- No: these rules stay review items.

**Q6. Should the dependency gate also block HIGH vulnerabilities that have a fix? (supersedes DEC-002 Q1 in part, PC-051)**

- **Yes (recommended):** Trivy findings with severity CRITICAL or HIGH and a fixed version
  fail. Findings without a fix, and MEDIUM or lower, are reported only. Exceptions keep
  the DEC-002 mechanism (decided record and expiry date). More builds will fail without a
  code change when a new HIGH vulnerability is published; the fix is usually a version
  bump.
- No: keep CRITICAL only, as DEC-002 decided.

**Q7. Should forbidden licenses block the build?**

- **Yes (recommended):** a Trivy license scan fails when a dependency's only licenses are
  in Trivy's forbidden category (for example AGPL, SSPL-like and non-commercial
  licenses). A package that also offers a non-forbidden license passes. Restricted
  (GPL, LGPL) and reciprocal licenses are reported, not blocked, because the factory has
  no distribution policy yet. An exception needs a decided record and an expiry date.
- No: licenses are not checked.

**Q8. Should the gates that need a container image, deployment, release artifact or past security fix wait until one exists?**

- **Yes (recommended):** these gates are registered as not yet applicable, each with a
  trigger, and are not built now:

  | Gate | Trigger |
  |---|---|
  | SEC-10 API fuzzing (Schemathesis, ZAP API scan), SEC-13 DAST (ZAP) | A service is deployed to a test environment |
  | SEC-14 Container security (Trivy image scan) | A service has a Dockerfile or image build |
  | SEC-15 Infrastructure security (Conftest, Checkov) | Deployment manifests exist |
  | SEC-16 SBOM, signing and provenance (CycloneDX, Cosign, SLSA) | A release artifact is published |
  | SEC-19 load-based abuse tests (k6) | A performance environment exists; Q2 covers functional limits |
  | SEC-20 Security regression | The first security fix: its test is tagged with the vulnerability ID |

- No: build them now against fixtures; they have no real target until a service ships.

### User decision

On 2026-12-03 the user answered **Yes** to Q1 to Q8, the recommended option each time.
Scope: every Java service under `services/`. No rationale was given beyond the
recommendations.

| Question | Decision | Implemented by |
|---|---|---|
| Q1 catalog | The 20 gates and 78 rules form the security gate standard | `knowledge/standards/16-security-gates.md`, `config/standards/security-gates.json`, `scripts/check-standards-registry.py` |
| Q2 evidence | Behavioral rules need a passing tagged `*IT` test, required by capability; `sameAs` pairs share evidence; security waivers expire | `scripts/integration_tests.py`, `scripts/check-integration-tests.py` |
| Q3 real tokens | Token validation tests do not use decoder-skipping shortcuts | `config/conftest/policy/integration.rego` |
| Q4 SAST | Repository Semgrep rules for the listed weaknesses block | `config/semgrep/rules/java-security.yaml`, `config/semgrep/rules/config-security.yaml` |
| Q5 placement | Security libraries only in approved packages | ArchUnit rule `ARCH-SECURITY-COMPONENTS` |
| Q6 vulnerabilities | CRITICAL and HIGH with a fixed version block | `scripts/dependency-gate.py` |
| Q7 licenses | A dependency whose only licenses are forbidden blocks | `scripts/dependency-gate.py` (license scan) |
| Q8 deferred gates | SEC-10, SEC-13 to SEC-16, the load part of SEC-19, and SEC-20 wait for their triggers | Registry states and triggers in `security-gates.json` |

Conflict outcomes for this scope:

- PC-041 (defense in depth and KISS): three independent layers are kept for the listed
  weaknesses, a static pattern rule, an executed behavioral test and a dependency scan,
  because each catches what the others miss. No further scanners are added.
- PC-051 (quality gates and deployment frequency): fixable CRITICAL and HIGH
  vulnerabilities, forbidden licenses, failed security rules and expired waivers block
  the merge.
- STC-059 (OWASP Top 10 and ASVS complement each other): the Top 10 guides the static
  rules; ASVS stays `STD-SEC-01`, not yet applicable.
- STC-061 (SonarQube and SpotBugs overlap): FindSecBugs is not adopted.

A waiver of an unconditional security rule cites a decided record containing a fenced
block with the info string `integration-test-decision` and the JSON object
`{"service": "<name>", "rule": "<RULE-ID>", "expires": "<YYYY-MM-DD>"}`, the same object as
the waiver entry. This record contains no such block, so it approves no waiver.

Implementation notes (choices within the decided scope):

- The registry has 67 test rules, not the 66 counted in Q2: Q5 assigns `ARCH-SEC-07`
  (entry point policies) to the filter chain coverage tests, so it is a test rule
  equivalent to `CONFIG-07`. About 20 rules name an integration rule as `sameAs`.
- Which rules are conditional follows the catalog's wording ("where revocation
  required", "when rotation enabled") and features a service may lack (CORS, path access,
  SSRF-prone URLs). Issuer and audience validation (`AUTHN-04`, `AUTHN-05`) are
  unconditional for `jwt-authentication`, as the catalog lists them without a condition.
- `./scripts/check-semgrep.sh` runs with `--disable-nosem` for all rules. Otherwise an
  inline `nosemgrep` comment would suppress a finding without a decided record, which Q4
  and the existing "any finding fails" gate do not allow.
- The Semgrep rules match simple and fully qualified names (`MessageDigest` and
  `java.security.MessageDigest`).
- The real-token rule (Q3) applies per test class: a class tagged with a token
  validation rule may not use a shortcut anywhere. Tests that need `jwt()` move to another
  class.
- A package with several forbidden licenses needs one license exception per license.
  Several licenses on one package are treated as a choice (OR).
- Two follow-up triggers are added for Q8: `release` (SEC-16) and `security-fix` (SEC-20).
- Registry entries that these checks now cover move to `enforced`, each with what remains
  unverified: `STD-SEC-03`, `05`, `06`, `07`, `09` and `10`; the principles Secure by
  Default, Least Privilege, Zero Trust, Separation of AuthN and AuthZ, Data
  Confidentiality, Tenant Isolation, Input Sanitization and Security Auditability; and the
  architecture tests `ARCH-SEC-001`, `002`, `004` to `007` and `ARCH-DEP-007` (forbidden
  licenses). This settles DEC-006's open cryptography follow-up (`ARCH-SEC-005`).

## Trade-offs

All eight answers were Yes. The table records what each costs.

| Answer | Benefits | Costs and risks | Requirements satisfied or unmet |
|---|---|---|---|
| Q1 Yes | One registry shows every gate's state and evidence | A second catalog to keep consistent with the integration catalog | Satisfies "machine-readable, evidence-backed" (section 1) |
| Q2 Yes | Security behavior is executed, not assumed; agents cannot drop rules | More tagged tests per service; three more capabilities to declare | Satisfies "required tests executed, 100% pass" |
| Q3 Yes | Signature, expiry and issuer checks are really exercised | Tests need a signing key and token builder | Satisfies the catalog's real-token note |
| Q4 Yes | Common injection, crypto and TLS mistakes fail early | Pattern rules can miss variants and occasionally flag safe code | SAST blocking for the listed classes |
| Q5 Yes | Security-sensitive code stays in few, reviewable places | Adds placement constraints the team must follow | Security architecture enforced |
| Q6 Yes | Fixable HIGH vulnerabilities do not ship | More unrelated build failures after database updates (PC-051) | Section 5 threshold for HIGH |
| Q7 Yes | AGPL-style dependencies cannot slip in | No GPL/LGPL policy yet | Section 5 "prohibited licenses: 0" for forbidden licenses only |
| Q8 Yes | No tooling without a target | Those gates do not protect anything until their trigger | Gates remain visible in the registry |

## Anti-patterns

- Treating a clean scan or a passing test suite as proof that a service is secure.
- Tagging a test that uses `@WithMockUser` as evidence of token validation.
- Accepting a vulnerability or license finding without an expiring decision record.
- Building container, DAST or signing gates with nothing to scan and reporting them as
  enforced.

## Verification

Each adopted rule needs passing and failing fixtures, a self-test and a CI job, and the
security gate registry maps each rule to its check.

Evidence recorded on 2026-12-03, run locally (not yet on GitHub CI):

- Catalog: `python3 scripts/check-standards-registry.py` reports 20 security gates (14
  enforced, 6 not yet applicable) and 78 security rules: 67 tests, 45 of them always
  required when a capability applies, and 11 static rules.
  `python3 scripts/test-standards-registry.py` detects each kind of security catalog drift.
- Behavioral rules (Q2): `python3 scripts/test-integration-tests.py` passes. It covers
  security rules required by a declared capability, equivalent (`sameAs`) rules and
  expiring security waivers, plus a real Spring Boot 4.2.0 Failsafe build.
  `python3 scripts/check-integration-tests.py` skips because `services/` has no service.
- Token validation tests (Q3): `conftest verify` passes 71 tests, including the token
  shortcut cases. `python3 scripts/test-policies.py` passes end to end with a token
  validation test that uses `jwt()`.
- Semgrep (Q4): `python3 scripts/test-semgrep.py` passes with 49 expected findings and 33
  ok cases, including the security fixtures. It also checks that a `nosemgrep` comment does
  not suppress a finding.
- ArchUnit (Q5): `python3 scripts/test-architecture.py` and `./scripts/check-architecture.sh`
  pass. The second skips the applications, because none exist, after the rule regression
  tests pass, including the accepting and rejecting `ARCH-SECURITY-COMPONENTS` cases.
- Trivy (Q6, Q7): every gate case in `python3 scripts/test-dependencies.py` passes. These
  cover HIGH and CRITICAL findings with a fix, lower severities, forbidden, dual and
  restricted licenses, and license exceptions (approved, unused, expired, pending and
  mismatched). The explicit skip also passes. The two end-to-end scans did not run: the
  Log4Shell POM and the AGPL license POM need the Trivy vulnerability database, and its
  download failed with "no space left on device" on the local machine. This is not
  evidence that the scanner integration works; it needs a run with enough disk, for
  example in CI.
- The principle, architecture, pattern and documentation registries and self-tests pass,
  as do `./scripts/check-policies.sh`, `python3 scripts/check-docs.py` and
  `python3 scripts/follow-ups.py --check`.
- On GitHub CI, commit `fd96d81` (rerun of the `dependencies` job after a Maven Central rate
  limit, 2026-12-03): `python3 scripts/test-dependencies.py` passed with both end-to-end
  scans. CVE-2021-44228 failed the gate, and the AGPL dependency failed while dual-licensed
  Logback passed.
- Later correction, 2026-12-03: `scripts/semgrep-report.py` printed Semgrep scan errors but
  exited 0. A rule that timed out on a file therefore left the scan incomplete while the gate
  passed, which contradicted the decided threshold "Scanner failure or missing report:
  always". It now exits 2 on any scan error. `check-semgrep.sh` gives each rule
  `SEMGREP_TIMEOUT` seconds per file (default 30), and `python3 scripts/test-semgrep.py`
  covers clean, timed-out, unanalyzed and unreadable reports.
