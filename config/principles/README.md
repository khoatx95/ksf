# Principle registry

[registry.json](registry.json) maps every principle in `knowledge/principles/01-11` to
its verifiers, enforcement state, and unverified scope. The model, states and change
rules are described in
[principle verification](../../knowledge/principles/13-principle-verification.md).

```sh
python3 scripts/check-principles.py   # validate coverage, references and CI wiring
python3 scripts/test-principles.py    # verify the validator detects each kind of drift
```
