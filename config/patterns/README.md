# Pattern verification registry

[registry.json](registry.json) maps every engineering pattern in
`knowledge/patterns/01-10` to the checks that verify it, or to why it is not yet
verified, and holds a copy of the relationships PAT-001 to PAT-052 from the
[pattern conflicts catalog](../../knowledge/patterns/12-pattern-conflicts.md). Services
declare the patterns they adopt by these IDs in `architecture.json`. The model and
change rules are in
[pattern verification](../../knowledge/patterns/13-pattern-verification.md); the checks
adopted for it are decided in
[DEC-005](../../knowledge/decisions/DEC-005-pattern-enforcement.md).

```sh
python3 scripts/check-pattern-registry.py   # coverage, relationships, rules, states, CI wiring
python3 scripts/test-pattern-registry.py    # the validator detects each kind of drift
python3 scripts/follow-ups.py               # regenerate the follow-up record after a change
```
