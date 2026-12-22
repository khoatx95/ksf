# Integration tests of Java services (knowledge/standards/15-integration-tests.md, DEC-007), checked
# from the services inventory (scripts/services-inventory.py):
# - Q2: integration-tests.json declares every capability the build, code and declarations show;
# - Q3: not-applicable entries only for conditional rules, waivers only through decided records;
#   rule tags name catalog rules and sit on *IT classes, which Failsafe runs;
# - Q5: Failsafe runs the integration-test and verify goals and nothing skips them or ignores their
#   failures; Testcontainers images are pinned; *IT classes wait with Awaitility, not Thread.sleep;
#   commit and rollback rules are not verified inside a test-managed transaction;
# - Q6: *IT classes do not replace beans of the service's own types with mocks or spies.
# Security rules (knowledge/standards/16-security-gates.md, DEC-008) share the tags and the checks;
# DEC-008 Q3 adds: classes that verify token validation rules use real signed tokens.
# The evidence gate (scripts/check-integration-tests.py) checks that required rules ran and passed.
package kbi.services

import rego.v1

catalog := object.get(input, "integrationCatalog", {"capabilities": [], "rules": {}, "transactionRules": [], "tokenRules": []})

# Integration rule IDs (START-001) and security rule IDs (AUTHN-01, ARCH-SEC-07).
rule_id := `^[A-Z]+(-[A-Z]+)*-[0-9]{2,3}$`

deny contains message if {
	some service in input.services
	some problem in object.get(service, ["integrationTests", "problems"], [])
	message := sprintf("services/%s: integration-tests.json %s (DEC-007)", [service.name, problem])
}

deny contains message if {
	some service in input.services
	service.javaSources
	service.integrationTests.present
	some capability, evidence in service.integrationTests.detected
	not capability in service.integrationTests.declared
	message := sprintf("services/%s: integration-tests.json must declare capability %s, shown by %s (DEC-007 Q2)", [service.name, capability, concat(", ", evidence)])
}

failsafe_problem(failsafe) := "does not declare maven-failsafe-plugin in build/plugins" if not failsafe.declared

else := "needs maven-failsafe-plugin executions with the integration-test and verify goals" if {
	not failsafe.bootParent
	some goal in ["integration-test", "verify"]
	not goal in failsafe.goals
}

else := sprintf("must not skip integration tests or ignore their failures: %s", [concat(", ", failsafe.skips)]) if {
	count(failsafe.skips) > 0
}

deny contains message if {
	some service in input.services
	service.javaSources
	root := service.maven.root
	root != null
	not root.error
	problem := failsafe_problem(root.failsafe)
	message := sprintf("services/%s: pom.xml %s (DEC-007 Q5)", [service.name, problem])
}

deny contains message if {
	some service in input.services
	some file in object.get(service, "testCode", [])
	some tag in file.tags
	regex.match(rule_id, tag)
	not catalog.rules[tag]
	message := sprintf("services/%s: %s tags unknown integration or security rule %s (knowledge/standards/15-integration-tests.md, 16-security-gates.md)", [service.name, file.path, tag])
}

deny contains message if {
	some service in input.services
	some file in object.get(service, "testCode", [])
	not file.integration
	some tag in file.tags
	catalog.rules[tag]
	message := sprintf("services/%s: %s tags integration rule %s outside an *IT class; Failsafe runs only *IT classes (DEC-007 Q3)", [service.name, file.path, tag])
}

deny contains message if {
	some service in input.services
	some file in object.get(service, "testCode", [])
	some test in file.transactionalTests
	some tag in test.tags
	tag in catalog.transactionRules
	message := sprintf("services/%s: %s verifies %s inside a test-managed transaction, which rolls back instead of committing; use @Transactional(propagation = NOT_SUPPORTED) and check commits independently (DEC-007 Q5)", [service.name, test.test, tag])
}

deny contains message if {
	some service in input.services
	some file in object.get(service, "testCode", [])
	file.integration
	some type in file.mockedOwnTypes
	message := sprintf("services/%s: %s replaces the service's own bean %s with a mock; integration tests use real components and stub external systems at the boundary (DEC-007 Q6)", [service.name, file.path, type])
}

deny contains message if {
	some service in input.services
	some file in object.get(service, "testCode", [])
	some image in file.unpinnedImages
	message := sprintf("services/%s: %s uses container image %q without a pinned version; name an explicit tag or digest (DEC-007 Q5)", [service.name, file.path, image])
}

deny contains message if {
	some service in input.services
	some file in object.get(service, "testCode", [])
	file.integration
	file.sleeps > 0
	message := sprintf("services/%s: %s calls Thread.sleep; wait for asynchronous results with Awaitility and a bound (DEC-007 Q5)", [service.name, file.path])
}

deny contains message if {
	some service in input.services
	some file in object.get(service, "testCode", [])
	file.integration
	some tag in file.tags
	tag in object.get(catalog, "tokenRules", [])
	count(object.get(file, "tokenShortcuts", [])) > 0
	message := sprintf("services/%s: %s verifies token validation rule %s but uses %s, which skip token decoding; send real signed tokens and keep shortcut-based tests in other classes (DEC-008 Q3)", [service.name, file.path, tag, concat(", ", file.tokenShortcuts)])
}
