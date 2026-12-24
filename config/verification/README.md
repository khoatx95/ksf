# Verification mode

[mode.json](mode.json) says how the verification runners treat a failed check
([DEC-012](../../knowledge/decisions/DEC-012-verification-warning-mode.md)):

| Mode | `commit-msg` hook and `scripts/verify-local.py` | CI workflows | Local delivery (`scripts/deliver-local.py`) |
|---|---|---|---|
| `block` (current) | A bad commit message stops the commit; a run by hand fails, and its slow tier waits for the fast one | A failed step fails the workflow | A failed image check, deployed test or signature check stops the delivery |
| `warn` | A bad commit message only warns; a run by hand runs every selected check and reports failures as warnings | Steps pass and annotate the failure as a warning | The delivery goes on; an unhealthy deployment is still rolled back |

The check scripts themselves always exit non-zero on a finding, in both modes. Registry entries
keep their states: `enforced` means the check runs and is evaluated; while the mode is `warn`, its
gate only warns (DEC-012 Q3). While the mode is `warn` the staged secret scan warns too (DEC-012 Q1):
do not commit secrets because nothing stops it. The mode was `block` again from 2026-12-24 (DEC-012,
third amendment).

No history of results is kept (DEC-012, amended 2026-12-16): a warning appears in the hook's or
runner's output, as a GitHub Actions annotation and in the delivery output, and nowhere else.

## Switching back

Set `"mode": "block"` in [mode.json](mode.json) with a decision that supersedes DEC-012, and fix
or decide every open warning first: blocking resumes on the next commit.

## Verification

```sh
python3 scripts/test-verification-mode.py      # the mode, results and the CI wrapper
python3 scripts/test-hooks.py                   # the hooks in both modes
python3 scripts/test-deliver-local.py           # delivery in both modes
python3 scripts/test-restore-drill.py           # the restore drill delivery runs
```
