package kbi.services_test

import rego.v1

import data.kbi.services

integration_catalog := {
	"capabilities": ["api-contract", "connection-pool", "messaging", "relational-database", "rest-api"],
	"rules": {
		"START-001": {"conditional": false, "category": "IT-01"},
		"API-008": {"conditional": true, "category": "IT-02"},
		"TX-001": {"conditional": false, "category": "IT-04"},
		"DB-001": {"conditional": false, "category": "IT-03"},
		"AUTHN-02": {"conditional": false, "category": "SEC-04"},
		"AUTHZ-02": {"conditional": false, "category": "SEC-05"},
		"ARCH-SEC-07": {"conditional": false, "category": "SEC-12"},
	},
	"transactionRules": ["TX-001"],
	"tokenRules": ["AUTHN-02"],
}

with_integration(changes) := object.union(with_service(changes), {"integrationCatalog": integration_catalog})

with_failsafe(failsafe) := with_integration({"maven": {
	"root": object.union(service.maven.root, {"failsafe": failsafe}),
	"poms": {"pom.xml": object.union(service.maven.root, {"failsafe": failsafe})},
}})

source_file(changes) := object.union({
	"path": "src/test/java/com/example/orders/adapter/in/web/OrderIT.java", "integration": true,
	"tags": [], "transactionalTests": [], "mockedOwnTypes": [], "unpinnedImages": [], "sleeps": 0,
	"tokenShortcuts": [],
}, changes)

test_compliant_integration_tests_pass if {
	count(services.deny) == 0 with input as with_integration({"testCode": [source_file({
		"tags": ["START-001", "TX-001", "AUTHN-02", "ARCH-SEC-07", "slow"],
		"transactionalTests": [{"test": "com.example.orders.OrderIT.reads", "tags": ["DB-001"]}],
	})]})
}

test_java_service_needs_integration_declaration if {
	services.deny["services/orders: Java application must have integration-tests.json: integration test capabilities and evidence (knowledge/standards/15-integration-tests.md, DEC-007)"] with input as with_integration({"files": ["README.md", "architecture.json", "mvnw", "pom.xml", "sonar.json", "test-quality.json"]})
}

test_declaration_problems_are_denied if {
	services.deny["services/orders: integration-tests.json notApplicable cannot exempt TX-001: it applies always; waive it with a decided record instead (DEC-007)"] with input as with_integration({"integrationTests": {"problems": ["notApplicable cannot exempt TX-001: it applies always; waive it with a decided record instead"]}})
}

test_detected_capability_must_be_declared if {
	services.deny["services/orders: integration-tests.json must declare capability messaging, shown by dependency org.springframework.kafka:spring-kafka, adapter.out.messaging (DEC-007 Q2)"] with input as with_integration({"integrationTests": {"detected": {"messaging": ["dependency org.springframework.kafka:spring-kafka", "adapter.out.messaging"]}}})
}

test_failsafe_must_be_declared if {
	services.deny["services/orders: pom.xml does not declare maven-failsafe-plugin in build/plugins (DEC-007 Q5)"] with input as with_failsafe({"declared": false, "goals": [], "bootParent": true, "skips": []})
}

test_failsafe_goals_without_boot_parent if {
	services.deny["services/orders: pom.xml needs maven-failsafe-plugin executions with the integration-test and verify goals (DEC-007 Q5)"] with input as with_failsafe({"declared": true, "goals": ["integration-test"], "bootParent": false, "skips": []})
}

test_failsafe_goals_declared_without_boot_parent_pass if {
	count(services.deny) == 0 with input as with_failsafe({"declared": true, "goals": ["integration-test", "verify"], "bootParent": false, "skips": []})
}

test_failsafe_must_not_skip if {
	services.deny["services/orders: pom.xml must not skip integration tests or ignore their failures: skipITs=true, property maven.test.failure.ignore=true (DEC-007 Q5)"] with input as with_failsafe({"declared": true, "goals": [], "bootParent": true, "skips": ["skipITs=true", "property maven.test.failure.ignore=true"]})
}

test_unknown_rule_tag_is_denied if {
	services.deny["services/orders: src/test/java/com/example/orders/adapter/in/web/OrderIT.java tags unknown integration or security rule API-999 (knowledge/standards/15-integration-tests.md, 16-security-gates.md)"] with input as with_integration({"testCode": [source_file({"tags": ["API-999"]})]})
}

test_rule_tag_outside_integration_test_is_denied if {
	services.deny["services/orders: src/test/java/com/example/orders/OrderTest.java tags integration rule DB-001 outside an *IT class; Failsafe runs only *IT classes (DEC-007 Q3)"] with input as with_integration({"testCode": [source_file({"path": "src/test/java/com/example/orders/OrderTest.java", "integration": false, "tags": ["DB-001"]})]})
}

test_commit_rule_in_test_transaction_is_denied if {
	services.deny["services/orders: com.example.orders.OrderIT.commits verifies TX-001 inside a test-managed transaction, which rolls back instead of committing; use @Transactional(propagation = NOT_SUPPORTED) and check commits independently (DEC-007 Q5)"] with input as with_integration({"testCode": [source_file({"tags": ["TX-001"], "transactionalTests": [{"test": "com.example.orders.OrderIT.commits", "tags": ["TX-001"]}]})]})
}

test_mocked_own_bean_in_integration_test_is_denied if {
	services.deny["services/orders: src/test/java/com/example/orders/adapter/in/web/OrderIT.java replaces the service's own bean com.example.orders.application.port.out.PaymentPort with a mock; integration tests use real components and stub external systems at the boundary (DEC-007 Q6)"] with input as with_integration({"testCode": [source_file({"mockedOwnTypes": ["com.example.orders.application.port.out.PaymentPort"]})]})
}

test_unit_tests_may_mock_and_sleep if {
	count(services.deny) == 0 with input as with_integration({"testCode": [source_file({
		"path": "src/test/java/com/example/orders/OrderTest.java", "integration": false,
		"mockedOwnTypes": ["com.example.orders.application.port.out.PaymentPort"], "sleeps": 1,
	})]})
}

test_unpinned_image_is_denied if {
	services.deny["services/orders: src/test/java/com/example/orders/adapter/in/web/OrderIT.java uses container image \"postgres:latest\" without a pinned version; name an explicit tag or digest (DEC-007 Q5)"] with input as with_integration({"testCode": [source_file({"unpinnedImages": ["postgres:latest"]})]})
}

test_sleep_in_integration_test_is_denied if {
	services.deny["services/orders: src/test/java/com/example/orders/adapter/in/web/OrderIT.java calls Thread.sleep; wait for asynchronous results with Awaitility and a bound (DEC-007 Q5)"] with input as with_integration({"testCode": [source_file({"sleeps": 2})]})
}

test_unknown_security_rule_tag_is_denied if {
	services.deny["services/orders: src/test/java/com/example/orders/adapter/in/web/OrderIT.java tags unknown integration or security rule AUTHN-99 (knowledge/standards/15-integration-tests.md, 16-security-gates.md)"] with input as with_integration({"testCode": [source_file({"tags": ["AUTHN-99"]})]})
}

test_token_rule_with_shortcut_is_denied if {
	services.deny["services/orders: src/test/java/com/example/orders/adapter/in/web/OrderIT.java verifies token validation rule AUTHN-02 but uses @WithMockUser, jwt(), which skip token decoding; send real signed tokens and keep shortcut-based tests in other classes (DEC-008 Q3)"] with input as with_integration({"testCode": [source_file({"tags": ["AUTHN-02"], "tokenShortcuts": ["@WithMockUser", "jwt()"]})]})
}

test_shortcuts_allowed_for_other_rules if {
	count(services.deny) == 0 with input as with_integration({"testCode": [source_file({"tags": ["AUTHZ-02"], "tokenShortcuts": ["jwt()"]})]})
}
