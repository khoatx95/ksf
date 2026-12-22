package kbi.operations_test

import rego.v1

import data.kbi.operations

bom := {"groupId": "org.springframework.boot", "artifactId": "spring-boot-starter-parent", "version": "4.2.0"}

service(overrides) := object.union({
	"name": "orders",
	"javaSources": true,
	"maven": {"root": {
		"parent": bom,
		"runtimeDependencies": ["org.springframework.boot:spring-boot-starter-actuator"],
	}},
	"springConfigFiles": ["src/main/resources/application.yaml", "src/main/resources/application-local.yaml"],
}, overrides)

test_compliant_service_passes if {
	count(operations.deny) == 0 with input as {"approvedBom": bom, "services": [service({})]}
}

test_other_parent_version_fails if {
	other := object.union(bom, {"version": "4.1.3"})
	some message in operations.deny with input as {"approvedBom": bom, "services": [service({"maven": {"root": {
		"parent": other, "runtimeDependencies": ["org.springframework.boot:spring-boot-starter-actuator"],
	}}})]}
	contains(message, "the approved BOM")
}

test_missing_parent_fails if {
	orphan := {
		"name": "orders", "javaSources": true, "springConfigFiles": ["src/main/resources/application.yaml"],
		"maven": {"root": {"runtimeDependencies": ["org.springframework.boot:spring-boot-starter-actuator"]}},
	}
	some message in operations.deny with input as {"approvedBom": bom, "services": [orphan]}
	contains(message, "parent must be org.springframework.boot:spring-boot-starter-parent:4.2.0")
}

test_missing_actuator_fails if {
	some message in operations.deny with input as {"approvedBom": bom, "services": [service({"maven": {"root": {
		"parent": bom, "runtimeDependencies": [],
	}}})]}
	contains(message, "spring-boot-starter-actuator")
}

test_missing_default_configuration_fails if {
	some message in operations.deny with input as {"approvedBom": bom, "services": [service({
		"springConfigFiles": ["src/main/resources/application-local.yaml"],
	})]}
	contains(message, "needs src/main/resources/application.yaml")
}

test_other_profile_files_fail if {
	some message in operations.deny with input as {"approvedBom": bom, "services": [service({
		"springConfigFiles": ["src/main/resources/application.yaml", "src/main/resources/application-prod.properties"],
	})]}
	contains(message, "application-prod.properties: only application-local profile files are allowed")
}

test_non_java_service_is_exempt if {
	count(operations.deny) == 0 with input as {"approvedBom": bom, "services": [{"name": "docs", "javaSources": false}]}
}
