# Standards verification registry

[registry.json](registry.json) maps every engineering standard in
`knowledge/standards/01-12` to the checks that enforce it, or to why it is not yet
verified. The model and change rules are in
[standards verification](../../knowledge/standards/14-standards-verification.md); the
checks adopted for it are decided in
[DEC-004](../../knowledge/decisions/DEC-004-standards-enforcement.md).

[integration-tests.json](integration-tests.json) holds the
[integration test catalog](../../knowledge/standards/15-integration-tests.md) of
[DEC-007](../../knowledge/decisions/DEC-007-integration-tests.md): the capability
vocabulary and how the inventory detects each capability, the categories each
capability requires, and every rule with its applicability (`conditional`, `requires`),
assurance and verifiers. Its schema is
[integration-tests-registry.schema.json](../schemas/integration-tests-registry.schema.json);
services declare themselves in `integration-tests.json`
([schema](../schemas/integration-tests.schema.json)).

[security-gates.json](security-gates.json) holds the
[security gate catalog](../../knowledge/standards/16-security-gates.md) of
[DEC-008](../../knowledge/decisions/DEC-008-security-quality-gates.md): the 20 gates with
their verifiers and states, the capabilities it adds to the integration test vocabulary
(`security`, `password-authentication`, `encryption`), the token validation rules, and the
78 rules. Test rules (`kind: test`) are checked by the integration evidence gate when a
capability requires them, and `sameAs` names an equivalent rule whose tagged tests also
count; static rules are Semgrep and ArchUnit rules. Its schema is
[security-gates-registry.schema.json](../schemas/security-gates-registry.schema.json).

```sh
python3 scripts/check-standards-registry.py   # coverage, rules, states, CI wiring; the integration and security catalogs
python3 scripts/test-standards-registry.py    # the validator detects each kind of drift
python3 scripts/follow-ups.py                 # regenerate the follow-up record after a change
python3 scripts/check-integration-tests.py    # required integration and security rules of every service against Failsafe reports
python3 scripts/test-integration-tests.py     # the evidence gate, including a real Spring Boot Failsafe build
```
