package kbi.services_test

import rego.v1

import data.kbi.services

complete := ["README.md", "architecture.json", "integration-tests.json", "mvnw", "pom.xml", "sonar.json", "test-quality.json"]

enforcer := {
	"groupId": "org.apache.maven.plugins", "version": "3.7.0", "goals": ["enforce"], "phases": ["validate"],
	"externalRules": ["${maven.multiModuleProjectDirectory}/../../config/maven/enforcer-rules.xml"],
	"skip": false, "failDisabled": false,
}

plugin_arg := "-Xplugin:ErrorProne -Xep:NullAway:ERROR -XepOpt:NullAway:OnlyNullMarked=true -XepOpt:NullAway:JSpecifyMode=true"

# Spring Boot's parent supplies the integration-test and verify goals (DEC-007 Q5).
failsafe := {"declared": true, "goals": [], "bootParent": true, "skips": []}

compiler := {
	"processorPaths": ["com.google.errorprone:error_prone_core:2.53.0", "com.uber.nullaway:nullaway:0.14.4"],
	"compilerArgs": ["-XDcompilePolicy=simple", "--should-stop=ifError=FLOW", "-XDaddTypeAnnotationsToSymbol=true", "-Werror", plugin_arg],
}

# A compliant Java service; other tests change one fact at a time.
service := {
	"name": "orders", "javaSources": true, "files": complete,
	"mavenWrapper": true, "gradleFiles": [],
	"architecture": {"communication": ["request-response"], "data": ["crud"], "patterns": []},
	"contracts": [{"path": "api/openapi.yaml", "kind": "openapi"}],
	"adapters": ["in.web", "out.persistence"],
	"maven": {
		"root": {"coordinates": "com.kbi:orders", "dependencies": [], "enforcer": enforcer, "compiler": compiler, "failsafe": failsafe},
		"poms": {"pom.xml": {"coordinates": "com.kbi:orders", "dependencies": [], "enforcer": enforcer, "compiler": compiler, "failsafe": failsafe}},
	},
	"jvmConfig": ["--add-exports", "jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED"],
	"packages": [{"path": "src/main/java/com/example/orders/domain", "package": "com.example.orders.domain", "nullMarked": true}],
	"testSources": [{"path": "src/test/java/com/example/orders/OrderTest.java", "name": "OrderTest", "abstract": false}],
	"patternDecisions": [],
	"integrationTests": {
		"present": true, "declared": ["rest-api", "relational-database", "api-contract", "connection-pool"], "problems": [],
		"detected": {"rest-api": ["communication request-response", "adapter.in.web"], "api-contract": ["contracts under api/"]},
	},
	"testCode": [],
}

with_service(changes) := {"services": [object.union(service, changes)]}

test_complete_java_service_passes if {
	count(services.deny) == 0 with input as {"services": [service]}
}

test_missing_registration_is_denied if {
	services.deny["services/orders: Java application must have sonar.json: SonarQube registration (config/sonarqube/README.md)"] with input as with_service({"files": ["README.md", "architecture.json", "integration-tests.json", "mvnw", "pom.xml", "test-quality.json"]})
}

test_non_java_service_needs_no_java_registration if {
	count(services.deny) == 0 with input as {"services": [{"name": "docs-site", "javaSources": false, "files": [], "maven": {"root": null, "poms": {}}}]}
}

test_directory_name_must_be_kebab_case if {
	services.deny["services/Order_Service: application directory names are lowercase kebab-case"] with input as {"services": [{"name": "Order_Service", "javaSources": false, "files": [], "maven": {"root": null, "poms": {}}}]}
}
