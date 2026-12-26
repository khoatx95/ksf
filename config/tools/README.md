# Pinned verification tools

[tools.json](tools.json) pins every external verification tool. Get a tool with:

```sh
python3 scripts/tools.py path <tool>
```

This prints the path to the executable or jar, and installs the tool on first use.

| Tool | Version | Distribution | Checksum source |
|---|---|---|---|
| Checkstyle | 14.5.0 | `-all.jar` from GitHub releases | SHA-256 of the official download, recorded on 2026-12-02 (no published checksum) |
| google-java-format | 2.0.0 | `-all-deps.jar` from GitHub releases | SHA-256 of the official download, recorded on 2026-12-02 (no published checksum) |
| openapi-diff | 2.1.7 | `openapi-diff-cli-2.1.7-all.jar` from Maven Central | SHA-256 recorded on 2026-12-02; matches Maven Central's published SHA-1 |
| sonar-scanner | 8.0.1.6346 | `sonar-scanner-cli-8.0.1.6346.jar` from Maven Central, run with `java -jar` by `scripts/check-quality.py` | SHA-256 recorded on 2026-12-04; matches Maven Central's published SHA-256 and SHA-1; the same version the CI scan action pins |
| Gitleaks | 8.30.1 | Release archive for Linux or macOS, x86_64 or arm64 | `gitleaks_8.30.1_checksums.txt` |
| Trivy | 0.77.0 | Release archive for Linux or macOS, x86_64 or arm64 | `trivy_0.77.0_checksums.txt` |
| Conftest | 0.71.1 | Release archive for Linux or macOS, x86_64 or arm64 | `checksums.txt` |
| k6 | 2.4.0 | Release archive for Linux or macOS, x86_64 or arm64 | `k6-v2.4.0-checksums.txt` |
| Semgrep | 1.187.0 | Docker image, pinned by digest | Image index digest. Semgrep stopped publishing Intel macOS binaries with 1.183.0, so the image gives every platform the same binary |
| Spectral | 6.17.1 | npm, via [tools/spectral](../../tools/spectral/package.json) | `package-lock.json` integrity hashes (`npm ci`) |
| @asyncapi/diff | 0.6.1 (with js-yaml 5.5.0) | npm, via [tools/asyncapi-diff](../../tools/asyncapi-diff/package.json); `python3 scripts/tools.py path asyncapi-diff` prints its `diff.cjs` | `package-lock.json` integrity hashes (`npm ci`) |
| graphql | 17.1.0 | npm, via [tools/graphql-diff](../../tools/graphql-diff/package.json); `python3 scripts/tools.py path graphql-diff` prints its `diff.cjs` | `package-lock.json` integrity hashes (`npm ci`) |
| check-jsonschema | 0.40.0 | pip, into its own virtual environment ([tools/python](../../tools/python/check-jsonschema.txt)) | Top-level version pinned. Its transitive dependencies are resolved by pip and not hash-pinned |
| PMD | 7.30.0 | Installed by its own runner, `scripts/pmd.sh` | Pinned SHA-256 in that script |
| Cosign | 3.1.6 | Binary per platform from GitHub releases | `cosign_checksums.txt` of the release, recorded on 2026-12-05 |
| container-structure-test | 1.22.1 | Binary per platform from GitHub releases | `checksums.txt` of the release, recorded on 2026-12-05 |
| ZAP | stable, pinned by digest | Docker image `zaproxy/zap-stable` | Image index digest from Docker Hub, recorded on 2026-12-05 (no version label) |
| Sloth | 0.16.0 | Binary per platform from GitHub releases | `checksums.txt` of the release, recorded on 2026-12-06; generates SLO rules (DEC-013 K38 Q3) |
| promtool | 3.16.0 | From the Prometheus release archive per platform | `sha256sums.txt` of the release, recorded on 2026-12-06; checks and unit-tests SLO rules (DEC-013 K38 Q3) |
| Structurizr | 2026.10.26 | Docker image `structurizr/structurizr`, pinned by digest | Image index digest from Docker Hub, recorded on 2026-12-06; validates the C4 model (DEC-013 K8) |
| Schemathesis | 4.35.0 | Python package in its own venv (`tools/python/schemathesis.txt`) | pip from PyPI |
| Vale | 3.32.0 | Release archive for Linux or macOS, x86_64 or arm64 | `vale_3.32.0_checksums.txt`, recorded on 2026-12-16; prose ambiguity, RFC 2119 modal and glossary linting for Markdown PRDs |
| Lychee | 0.24.2 | Release archive for Linux or macOS, x86_64 or arm64 | Per-archive `.sha256` files of `lychee-v0.24.2`, recorded on 2026-12-16; link and anchor checking for Markdown PRDs |
| PRD Node toolchain | markdownlint-cli2 0.24.2, cspell 10.7.0, @cucumber/gherkin 43.1.1, mermaid 12.4.1, js-yaml 5.6.0 | npm, via [tools/prd](../../tools/prd/package.json); `python3 scripts/tools.py path prd-validate` / `markdownlint-cli2` / `cspell` | `package-lock.json` integrity hashes (`npm ci`) |

How downloads are handled:

- Every download is checked against its SHA-256 before it is unpacked. A mismatch
  aborts the install.
- Installs go to `.cache/tools/`, which Git ignores. Delete that directory to
  reinstall.
- The first use of each tool needs network access to GitHub, Maven Central, npm,
  PyPI or Docker Hub.
- Java tools need JDK 21. Spectral and @asyncapi/diff need Node.js 20 or later. Semgrep needs Docker.

To upgrade a tool:

1. Change its URLs and SHA-256 values in `tools.json`, taking them from the
   release's published checksum file where one exists.
2. Run the tool's self-test, `scripts/test-*.py`.
3. Update this table.
