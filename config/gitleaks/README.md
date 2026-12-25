# Secrets in Git history: Gitleaks

`./scripts/check-secrets.sh [repository]` scans the history of the checked-out
branch with Gitleaks 8.30.1 and its default rules ([gitleaks.toml](gitleaks.toml)).
Any finding fails. Secret values are redacted in the output and in the report
(`build/reports/secrets/gitleaks.json`). CI checks out the full history
(`fetch-depth: 0`).

```sh
./scripts/check-secrets.sh
python3 scripts/test-secrets.py   # a clean history; a secret committed and later deleted; redaction
```

Scope and limits:

- **History, not the working tree.** Untracked local files, such as a developer's
  gitignored credentials, are not scanned. To stop a secret before it is committed,
  run `scripts/check-secrets.sh --staged`
  before committing; no hook does it here ([DEC-009](../../knowledge/decisions/DEC-009-local-verification-hooks.md)).
- **Deleted secrets still count.** Removing a secret in a later commit does not
  remove it from history. Rotate the secret, then rewrite history if it must go.
- **Approved exceptions are single findings.** [.gitleaksignore](.gitleaksignore) lists
  fingerprints (commit, file, rule and line), each with a decided record; nothing else
  is allowlisted. The one entry is
  [DEC-028](../../knowledge/decisions/DEC-028-factory-secret-scan-false-positive.md).
