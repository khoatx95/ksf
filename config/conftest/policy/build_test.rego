package kbi.services_test

import rego.v1

import data.kbi.services

with_enforcer(changes) := with_service({"maven": {"root": {"coordinates": "com.kbi:orders", "dependencies": [], "enforcer": object.union(enforcer, changes)}, "poms": {}}})

test_maven_wrapper_is_required if {
	services.deny["services/orders: Java application must have .mvn/wrapper/maven-wrapper.properties: the Maven wrapper (DEC-003)"] with input as with_service({"mavenWrapper": false})
}

test_mvnw_and_pom_are_required if {
	services.deny["services/orders: Java application must have mvnw: the Maven wrapper (DEC-003)"] with input as with_service({"files": ["README.md", "architecture.json", "pom.xml", "sonar.json", "test-quality.json"]})
}

test_gradle_is_denied if {
	services.deny["services/orders: core/build.gradle.kts: Java applications build with Maven; Gradle needs a new decision (DEC-003)"] with input as with_service({"gradleFiles": ["core/build.gradle.kts"]})
}

test_missing_enforcer_is_denied if {
	services.deny["services/orders: pom.xml does not declare maven-enforcer-plugin (config/maven/README.md, DEC-003)"] with input as with_service({"maven": {"root": {"coordinates": "com.kbi:orders", "dependencies": [], "enforcer": null}, "poms": {}}})
}

test_enforcer_version_is_pinned if {
	services.deny["services/orders: pom.xml must use maven-enforcer-plugin 3.7.0, not 3.6.1 (config/maven/README.md, DEC-003)"] with input as with_enforcer({"version": "3.6.1"})
}

test_enforce_goal_is_required if {
	services.deny["services/orders: pom.xml needs an execution with the enforce goal (config/maven/README.md, DEC-003)"] with input as with_enforcer({"goals": ["display-info"]})
}

test_enforce_runs_in_validate_phase if {
	services.deny["services/orders: pom.xml must run the enforce execution in the validate phase, so every build runs it (config/maven/README.md, DEC-003)"] with input as with_enforcer({"phases": ["none"]})
}

test_shared_rules_are_required if {
	services.deny["services/orders: pom.xml must load the shared rules with externalRules location ${maven.multiModuleProjectDirectory}/../../config/maven/enforcer-rules.xml (config/maven/README.md, DEC-003)"] with input as with_enforcer({"externalRules": ["enforcer-rules.xml"]})
}

test_skip_and_disabled_failure_are_denied if {
	services.deny["services/orders: pom.xml must not skip the Enforcer (config/maven/README.md, DEC-003)"] with input as with_enforcer({"skip": true})
	services.deny["services/orders: pom.xml must not disable Enforcer failures (config/maven/README.md, DEC-003)"] with input as with_enforcer({"failDisabled": true})
}

test_unparseable_pom_is_denied if {
	services.deny["services/orders: pom.xml cannot be parsed: pom.xml: syntax error"] with input as with_service({"maven": {"root": {"error": "pom.xml: syntax error"}, "poms": {"pom.xml": {"error": "pom.xml: syntax error"}}}})
}

test_dependency_on_another_service_is_denied if {
	billing := object.union(service, {"name": "billing", "maven": {"root": null, "poms": {"pom.xml": {"coordinates": "com.kbi:billing", "dependencies": []}}}})
	orders := object.union(service, {"maven": {"root": service.maven.root, "poms": {"core/pom.xml": {"coordinates": "com.kbi:orders-core", "dependencies": ["com.kbi:billing"]}}}})
	services.deny["services/orders: core/pom.xml depends on com.kbi:billing, an artifact of services/billing; use its published API or events (DEC-003)"] with input as {"services": [orders, billing]}
}

test_root_coordinates_follow_the_directory if {
	services.deny["services/orders: pom.xml coordinates must be com.kbi:orders, not com.example:shop-orders (STD-DEP-09, DEC-013 K30 Q1)"] with input as with_service({"maven": {"root": {"coordinates": "com.example:shop-orders", "dependencies": [], "enforcer": enforcer}, "poms": {}}})
}
