# Known-vulnerable dependencies and licenses: Trivy

`./scripts/check-dependencies.sh [services-directory]` scans the dependency
manifests under `services/` with Trivy 0.77.0: `pom.xml`, Gradle build and lock files,
and npm, Go and pip lock files. It runs the vulnerability and license scanners, writes
`build/reports/dependencies/trivy.json` and prints a table.

**Gates**
([DEC-002](../../knowledge/decisions/DEC-002-vulnerability-and-api-compatibility-gates.md),
thresholds from [DEC-008](../../knowledge/decisions/DEC-008-security-quality-gates.md)),
applied by `scripts/dependency-gate.py`:

- A CRITICAL vulnerability fails the check with or without a fix, and a HIGH one when a
  fixed version exists (`BLOCKING`, DEC-008 Q6,
  [DEC-013](../../knowledge/decisions/DEC-013-kept-factory-rules.md#rules-kept-from-deleted-records) K33 Q3). An exception in
  `exceptions.json` must expire within 90 days.
- A package fails when every license it offers is in Trivy's `forbidden` category (for
  example AGPL-3.0) or is strong copyleft, GPL without the Classpath exception (DEC-008 Q7,
  DEC-013 K33 Q4). A package that also offers another license passes: Trivy lists a
  dual-licensed package once per license, as with Logback (EPL or LGPL-2.1) and the Jakarta
  APIs (EPL-2.0 or GPL-2.0 with the Classpath exception).
- All other findings are reported and do not fail: HIGH without a fix, MEDIUM and lower,
  LGPL, GPL with the Classpath exception, `reciprocal` (EPL, MPL) and unknown licenses.
- Scan errors fail.

```sh
./scripts/check-dependencies.sh
python3 scripts/test-dependencies.py   # gate cases; log4j-core 2.14.1 (CVE-2021-44228) and an AGPL dependency fail
```

## Accepting a finding temporarily

Upgrading the dependency is the normal fix. If a blocking finding must be accepted
for a time, the user approves it through the
[decision process](../../knowledge/decisions/README.md). Then:

1. Add an entry to [exceptions.json](exceptions.json):

   | Field | Value |
   |---|---|
   | `target` | Manifest path as Trivy reports it, relative to `services/` (for example `orders/pom.xml`) |
   | `package` | Trivy's package name (for example `org.apache.logging.log4j:log4j-core`) |
   | `installedVersion` | The exact installed version |
   | `vulnerability` | The vulnerability ID |
   | `decision` | A `knowledge/decisions/DEC-NNN-*.md` record with `- Status: decided` |
   | `expires` | ISO date; the acceptance ends at the start of that date |

2. Put the identical JSON object in a fenced `trivy-exception` block in that
   decision record.

A blocking license is accepted the same way, with an entry in
[license-exceptions.json](license-exceptions.json) (`target`, `package`, `license`,
`decision`, `expires`) and the identical object in a fenced `trivy-license-exception`
block. A package with several forbidden licenses needs an entry for each.

The gate rejects malformed, expired, undecided or unrecorded entries. An accepted
finding stays visible as `APPROVED <decision>`. An entry that matches no finding is
reported as `UNUSED`; remove it.

## Limits

- The vulnerability database is downloaded to `.cache/trivy` and changes daily. The
  same dependencies can produce new findings tomorrow; the report records the
  database version used.
- Resolving Maven dependencies needs network access to Maven Central.
- A clean scan means "no known vulnerability in the database", not "safe".
- `scripts/check-image.py` scans the Python packages of an image, with their licenses, when a
  `requirements.txt` is beside its Dockerfile (PRD-022).
- Licenses come from the Maven metadata Trivy reads. A package that lists several
  licenses is treated as offering a choice between them.
