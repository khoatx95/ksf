# Structural responsibility checks

PMD checks production Java under `services/` for signs of excessive responsibility.
The shared [ruleset](structure.xml) uses PMD's default thresholds, made explicit
for review. It complements the repository's
[coding standards](../../knowledge/standards/01-coding-standards.md) and
[architecture](../../knowledge/architecture/01-code-architecture.md).

| Rule | Reporting condition |
| --- | --- |
| `GodClass` | PMD's combined high complexity, high foreign-data access, and low cohesion heuristic |
| `TooManyMethods` | More than 10 methods, excluding PMD's simple getter/setter predicates |
| `TooManyFields` | More than 15 field declarations, excluding static and final fields |
| `ExcessiveParameterList` | At least 10 parameters |
| `NcssCount` | At least 60 non-commenting source statements in a method/constructor, or 1,500 in a class |

These are review signals, not proof of the Single Responsibility Principle.
PMD does not determine business ownership, validate behavior, or enforce ports and
adapters dependency direction with this ruleset. Review responsibilities and
dependencies with the [shared ArchUnit verifier](../archunit/README.md) and
application-specific tests. Avoid splitting cohesive code solely to satisfy
a metric. If a finding needs an exception to repository standards, use the
[scoped decision process](../../knowledge/decisions/README.md) before suppressing it.

## Code implementation principles

The same runner also applies [principles.xml](principles.xml), using PMD 7.30.0's
default thresholds made explicit. These rules map to principles in the
[principle registry](../principles/registry.json):

| Rule | Principle | Reporting condition |
| --- | --- | --- |
| `CognitiveComplexity` | KISS | Cognitive complexity of a method of at least 15 |
| `CyclomaticComplexity` | KISS | At least 10 for a method, or 80 for a class |
| `UnusedPrivateField`, `UnusedPrivateMethod`, `UnusedLocalVariable` | YAGNI | Unused private code |
| `UnusedFormalParameter` | YAGNI | Unused parameters of private methods. Parameters named `unused*` or `ignored*` are exempt |
| `CloseResource` | Resource Lifecycle Management | An `AutoCloseable` (and JDBC types) that is not closed |

Scoped exceptions for these rules use the same process as the structural rules.

## Exception handling (coding standards)

The runner also applies [standards.xml](standards.xml): the exception-handling
conventions of the [coding standards](../../knowledge/standards/01-coding-standards.md),
adopted by [DEC-004](../../knowledge/decisions/DEC-004-standards-enforcement.md) Q6,
with PMD 7.30.0 defaults.

| Rule | Reporting condition |
| --- | --- |
| `EmptyCatchBlock` | A catch block that does nothing |
| `AvoidLosingExceptionInformation` | A catch block that calls `getMessage()` and the like without using the result |
| `PreserveStackTrace` | A new exception thrown from a catch block without the caught one as its cause |
| `AvoidPrintStackTrace` | `printStackTrace()` instead of logging |
| `AvoidCatchingThrowable`, `AvoidCatchingNPE` | Catching `Throwable` or `NullPointerException` |
| `DoNotThrowExceptionInFinally`, `ReturnFromFinallyBlock` | A `finally` block that hides the original outcome |
| `AvoidThrowingRawExceptionTypes`, `AvoidThrowingNullPointerException` | Throwing `RuntimeException`, `Exception`, `Throwable`, `Error` or `NullPointerException` directly |

`AvoidCatchingGenericException` is not adopted: top-level handlers such as message
listeners legitimately catch `Exception`. The rules do not show that each exception is
mapped to the right response; HTTP services verify that with MockMvc tests.
Scoped exceptions use the same process as the structural rules.

## Duplication (DRY), report-only

`./scripts/check-duplication.sh [services-directory]` runs PMD's copy/paste detector
on production Java and writes `build/reports/pmd/duplication.txt`. CPD has no default
threshold and none is decided
([DEC-001](../../knowledge/decisions/DEC-001-principle-verification-tooling.md)). It
therefore reports duplicates of `CPD_MINIMUM_TOKENS` tokens (default 100, the value
used in PMD's CPD documentation) and never fails on them. Similar code may represent
different business knowledge, so whether to merge it is a review question.

## Run

Prerequisites: JDK 21 (the CI runtime), Bash, `curl`, `unzip`, and either
`sha256sum` or `shasum`, and Python 3.9+ for report auditing and verification.
Set `JAVA_HOME` when needed. The first analysis downloads the official PMD 7.30.0
distribution and verifies its pinned SHA-256 digest. Later runs reuse
`.cache/pmd/`; remove that directory to reinstall. The first run needs network
access to GitHub. Tool files and reports are ignored by Git.

```sh
./scripts/check-structure.sh
# Optional: check one application or another services tree.
./scripts/check-structure.sh services/my-application
# Verify the integration with temporary passing and failing Java fixtures.
python3 scripts/test-pmd.py
```

The runner finds `**/src/main/java/**/*.java`, including nested modules. It skips
`target/`, `build/`, and `.git/` trees, and does not scan tests or other languages.
Keep generated code in build output directories. Applications with nonstandard
source layouts must extend source discovery before relying on this check.
With no production Java files, it records an explicit `SKIP` and exits successfully;
this is not a claim that an application's design has been verified.

Results print to the console and `build/reports/pmd/structure.txt`.
The raw XML report, including suppressed findings, is retained alongside it as
`structure.xml` and uploaded by CI. Set `PMD_REPORT_FILE` to choose another text
report path. Exit status `0` means no unapproved findings (or an explicit empty-tree
skip), `4` means unapproved violations or inline-suppressed findings, and `5`
means a parsing, analysis, or exception-audit error. Other nonzero statuses also
fail the command. Processing errors always fail, even when findings are approved.
The GitHub Actions workflow verifies the runner and then checks applications on
pull requests and pushes to `main`; the `pre-commit` hook runs the same check locally
(DEC-009). Findings and analysis errors fail the job.

The focused rules can run without compiling applications. If PMD warns about
unresolved types, provide compiled classes and dependencies through
`PMD_AUX_CLASSPATH` (the platform-separated classpath passed to `--aux-classpath`).
Missing type information can reduce analysis accuracy. The parser uses the
pinned release's default Java language version; configure per-application language
versions when different versions or preview features are introduced.

## Scoped exceptions

`@SuppressWarnings("PMD")`, rule-specific PMD annotations, and `NOPMD` comments
cannot hide an actual finding: suppressed findings are reported and rejected.
PMD's suppressed XML does not include rule/line scope, so matching an approval
by message or filename would be too broad. Remove inline suppression and use a
visible exception for the normal finding instead. Suppressions that currently
hide no findings are not source-linted; any later suppressed finding will fail.

[exceptions.json](exceptions.json) is initially empty. After the user approves a
scoped exception through the existing decision process, add an entry containing:

| Field | Required scope |
|---|---|
| `file` | Exact repository-relative Java path under `services/` |
| `rule` | One configured PMD rule, not a wildcard |
| `beginLine`, `endLine` | Exact finding range from the raw XML |
| `sha256` | SHA-256 of the approved source file's bytes |
| `decision` | A `knowledge/decisions/DEC-NNN-*.md` record with `- Status: decided` |
| `expires` | ISO date; approval expires at the start of that date |

Put the identical JSON object in a fenced `pmd-exception` block under the decision
record's `How` section. Preserve its required eight sections and record the user's
answer, rationale, scope, conditions, and review trigger. The auditor requires the
exact scope block and decided status, rejects expired or changed-file approvals,
and never treats an example in a code block as a decided status. An approved
finding remains visible as `APPROVED <decision>` in the text report; other rules
or line ranges still fail. Changing a file requires revisiting its recorded scope,
not automatically refreshing the hash. Repository review is still responsible
for confirming that a decision faithfully records the user's actual approval.

## Maintenance

Update the version and SHA-256 in `scripts/pmd.sh` together from the
[official PMD release](https://github.com/pmd/pmd/releases/tag/pmd_releases/7.30.0),
review rule changes, and run `python3 scripts/test-pmd.py` before adopting an
upgrade. That check exercises clean production code, source exclusions, all five
configured rules, parse failures, paths containing spaces, and empty services.

Rule behavior is documented in PMD's
[Java design reference](https://pmd.github.io/pmd/pmd_rules_java_design.html);
command options and exit statuses are in the
[CLI reference](https://pmd.github.io/pmd/pmd_userdocs_cli_reference.html).
