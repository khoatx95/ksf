# Java style: Checkstyle and google-java-format

`./scripts/check-style.sh [services-directory]` checks application Java under
`services/` against Google Java Style, which the
[coding standards](../../knowledge/standards/01-coding-standards.md) select. It covers
production and test sources in `src/main/java` and `src/test/java`; build output is
excluded. It runs two tools:

1. **Checkstyle 14.5.0** with [google_checks.xml](google_checks.xml). This is the
   ruleset shipped in the pinned jar; only a header comment is added. It checks
   naming, Javadoc on public API, imports, ordering and other conventions. The
   runner sets `org.checkstyle.google.severity=error`, so every finding fails. The
   ruleset itself defaults to warnings.
2. **google-java-format 2.0.0** in `--dry-run --set-exit-if-changed` mode. This is
   the formatter that Spotless applies. A file it would reformat fails.

Reports go to `build/reports/style/`: `style.txt`, plus `checkstyle.xml` for tools.

```sh
./scripts/check-style.sh
python3 scripts/test-style.py   # passing and failing fixtures
```

Formatting fixes are mechanical. Applications can apply them in their own build with
Spotless, using the same formatter version, for example in Maven:

```xml
<plugin>
  <groupId>com.diffplug.spotless</groupId>
  <artifactId>spotless-maven-plugin</artifactId>
  <version>3.12.0</version>
  <configuration><java><googleJavaFormat><version>2.0.0</version></googleJavaFormat></java></configuration>
</plugin>
```

Limits:

- Style checks establish consistency, not correctness.
- Do not disable a check or edit `google_checks.xml` to make code pass. Use the
  [decision workflow](../../knowledge/decisions/README.md) for a scoped exception.
- [suppressions.xml](suppressions.xml) holds the approved exceptions; `check-style.sh` loads
  it. Its only entry is from [DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K10:
  `AbbreviationAsWordInName` does not apply to integration test classes named `*IT` under
  `src/test/java`.
