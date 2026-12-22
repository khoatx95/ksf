# Test coverage and effectiveness: JaCoCo and PIT

`python3 scripts/check-test-quality.py [services-directory]` reads the JaCoCo and PIT
reports of every service that has `services/<name>/test-quality.json`. For each one
it prints line coverage, branch coverage and mutation score.

**Report-only by default** ([DEC-001](../../knowledge/decisions/DEC-001-principle-verification-tooling.md)).
A service profile may set thresholds in its own configuration, but only by citing the
decided record that set them:

```json
{
  "buildCommand": ["./mvnw", "--batch-mode", "verify", "org.pitest:pitest-maven:mutationCoverage"],
  "jacocoReports": ["target/site/jacoco/jacoco.xml"],
  "pitReports": ["target/pit-reports/mutations.xml"],
  "thresholds": {"lineCoverage": 0.8, "branchCoverage": 0.7, "mutationScore": 0.6},
  "thresholdsDecision": "knowledge/decisions/DEC-NNN-orders-test-thresholds.md"
}
```

The schema is [test-quality.schema.json](../schemas/test-quality.schema.json). The
check fails in these cases:

- a missing report, which means there is no evidence;
- invalid configuration;
- thresholds without a decided record;
- a decided threshold that is missed.

Coverage is taken from JaCoCo's report-level totals. The mutation score is
`detected / all mutations`, so `NO_COVERAGE` mutations count against it.

Add the plugins to the service build, with versions pinned as in DEC-001: JaCoCo
0.8.16 (`prepare-agent` and `report`) and PIT 1.30.2 (`pitest-maven`; add
`pitest-junit5-plugin` for JUnit 5).

```sh
python3 scripts/check-test-quality.py
python3 scripts/test-test-quality.py
```

Limits:

- Coverage does not show that tests assert anything.
- The mutation score is evidence for the selected mutators only.
