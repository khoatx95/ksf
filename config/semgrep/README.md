# Semgrep rules

`./scripts/check-semgrep.sh [services-directory]` scans production Java and the
YAML and properties configuration under `services/` with the repository's
[rules](rules). Any finding fails. Inline `nosemgrep` comments are ignored
(`--disable-nosem`): a finding cannot be suppressed without changing a rule, and a rule
change goes through the [decision process](../../knowledge/decisions/README.md).
An incomplete scan fails too, with exit 2: a rule that timed out on a file, or a file
Semgrep could not analyze. Scanner failures block
([DEC-008](../../knowledge/decisions/DEC-008-security-quality-gates.md)). Each rule gets
`SEMGREP_TIMEOUT` seconds per file (default 30); raise it on a slow host rather than
accepting a partial scan.

| Rule | Principle | Detects |
|---|---|---|
| `kbi.java.hardcoded-secret` | Externalized Configuration, Secrets Management | A string literal assigned to a credential-like name (password, secret, token, apiKey, credential) |
| `kbi.config.hardcoded-secret` | Same | A credential-like YAML key with a literal value rather than a `${...}` placeholder, or dbt's `{{ env_var('NAME') }}` without a default; neither a nested mapping, such as an OpenAPI schema property, nor `true` or `false` is a value |
| `kbi.properties.hardcoded-secret` | Same | The same, in `.properties` files |
| `kbi.java.sensitive-data-in-logs` | Sensitive Data Protection | A credential-like value passed to `log`/`logger` `trace`/`debug`/`info`/`warn`/`error` |
| `kbi.java.sql-injection` | Input Sanitization ([DEC-008](../../knowledge/decisions/DEC-008-security-quality-gates.md) Q4, INPUT-06) | SQL built by concatenation, `String.format` or `formatted` and passed to `JdbcTemplate`, `JdbcClient`, JPA or JDBC query methods, directly or through a local variable |
| `kbi.java.command-injection` | Input Sanitization (INPUT-07) | `Runtime.exec`, `ProcessBuilder` or `ProcessBuilder.command` with a non-constant argument |
| `kbi.java.spel-injection` | Input Sanitization (INPUT-08) | `parseExpression` or `parseRaw` with a non-constant expression |
| `kbi.java.unsafe-deserialization` | Input Sanitization (INPUT-10) | `ObjectInputStream`, `XMLDecoder`, `SerializationUtils.deserialize`, Jackson default typing, `@JsonTypeInfo(use = Id.CLASS or MINIMAL_CLASS)` |
| `kbi.java.hardcoded-crypto-key` | Data Confidentiality (DATA-04) | A literal, zero-filled or decoded-literal key, IV or password in `SecretKeySpec`, `IvParameterSpec`, `GCMParameterSpec` or `PBEKeySpec` |
| `kbi.java.weak-cryptography` | Data Confidentiality (DATA-05) | MD5, SHA-1, DES, 3DES, RC2, RC4, Blowfish, ECB, mode-less `AES`, `HmacMD5`, and the MD5 and SHA-1 helpers of Commons Codec, Spring and Guava |
| `kbi.java.weak-password-encoder` | Password storage (AUTHN-12) | `NoOpPasswordEncoder`, `StandardPasswordEncoder`, `MessageDigestPasswordEncoder`, `Md4PasswordEncoder`, `LdapShaPasswordEncoder` and older digest encoders |
| `kbi.java.insecure-tls` | Data Confidentiality (DATA-08) | An empty `checkServerTrusted`, `getAcceptedIssuers` returning `null`, `NoopHostnameVerifier`, Netty's `InsecureTrustManagerFactory`, `TrustAllStrategy`, `TrustSelfSignedStrategy`, and host name verifiers or trust strategies that always return `true` |
| `kbi.java.default-credentials` | Secure by Default (CONFIG-06) | `User.withDefaultPasswordEncoder()` and a literal `password("...")` on a builder |
| `kbi.config.actuator-exposure-all`, `kbi.properties.actuator-exposure-all` | Secure by Default (CONFIG-01, CONFIG-08) | `management.endpoints.web.exposure.include` containing `*` |
| `kbi.config.error-stacktrace`, `kbi.properties.error-stacktrace` | Secure by Default (CONFIG-05) | `server.error.include-stacktrace` set to `always`, `on_param` or `on-trace-param` |
| `kbi.java.mapstruct-unmapped-target-policy` | Data Mapper pattern ([DEC-005](../../knowledge/decisions/DEC-005-pattern-enforcement.md) Q4) | `unmappedTargetPolicy = ReportingPolicy.IGNORE` or `WARN` in `@Mapper`, `@MapperConfig` or `@BeanMapping`, which would override the compiler's `ERROR` policy |

How the scan runs:

- **Pinned image.** Semgrep 1.187.0 runs from the Docker image pinned in
  [tools.json](../tools/tools.json), through `scripts/semgrep.sh`.
- **Isolated.** The container has no network and no host mounts. `scripts/semgrep.sh` streams
  only the rules, `.semgrepignore` and the scanned directories into it, without build output,
  and extracts them at their host paths so reported paths match. On Docker Desktop for macOS,
  each container with a host directory mount left the Docker backend about 10% CPU busier until
  Docker restarted; repeated hook runs made every later check slow.
- **No telemetry.** Metrics and the version check are off.
- **Explicit scope.** The repository's [.semgrepignore](../../.semgrepignore)
  replaces Semgrep's defaults, which skip any `test/` or `tests/` directory. It
  excludes build output and `src/test/`, because test sources may contain fake
  credentials on purpose.

```sh
./scripts/check-semgrep.sh
python3 scripts/test-semgrep.py
```

`test-semgrep.py` scans the annotated fixtures in [tests](tests). Every line after a
`ruleid: <id>` comment must produce exactly that finding, and no line after an
`ok: <id>` comment may produce one. It also checks the runner's skip, clean and
failing paths. Add both kinds of annotation when you add or change a rule.

Limits:

- The rules match names and shapes. They do not find a secret stored under an
  innocuous name, and they do not decide whether a value is real.
- The security rules see one file at a time. Data flow across methods, and weaknesses
  without a rule, are left to the behavioral rules of the
  [security gate catalog](../../knowledge/standards/16-security-gates.md) and to review.
  Types are matched by simple or fully qualified name, so an alias or wrapper hides a
  call.
- [Gitleaks](../gitleaks/README.md) covers secrets in Git history by content.
