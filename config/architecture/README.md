# Architecture fitness-function registry

[registry.json](registry.json) maps every architectural constraint in
`knowledge/architecture/01-04` to an executable fitness function or a documented manual
review, with its verification level and state. The model and change rules are in
[architecture verification](../../knowledge/architecture/05-architecture-verification.md);
the adopted checks are decided in
[DEC-003](../../knowledge/decisions/DEC-003-architecture-fitness-functions.md).

```sh
python3 scripts/check-architecture-registry.py   # coverage, sources, rules, CI wiring
python3 scripts/test-architecture-registry.py    # the validator detects each kind of drift
```
