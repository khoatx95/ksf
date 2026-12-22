# Policies for applications under services/ (scripts/check-policies.sh builds the input).
# Source: services/AGENTS.md, DEC-001 and DEC-003. Each Java application documents itself and registers
# with the shared verifiers; a missing registration would silently exempt it from a check.
package kbi.services

import rego.v1

required_for_java := {
	"README.md": "the application README (base package, layout, build and test commands)",
	"pom.xml": "the Maven build (DEC-003)",
	"mvnw": "the Maven wrapper (DEC-003)",
	"architecture.json": "ArchUnit registration (config/archunit/README.md)",
	"sonar.json": "SonarQube registration (config/sonarqube/README.md)",
	"test-quality.json": "JaCoCo and PIT report registration (config/test-quality/README.md)",
	"integration-tests.json": "integration test capabilities and evidence (knowledge/standards/15-integration-tests.md, DEC-007)",
}

deny contains message if {
	some service in input.services
	service.javaSources
	some file, purpose in required_for_java
	not file in service.files
	message := sprintf("services/%s: Java application must have %s: %s", [service.name, file, purpose])
}

deny contains message if {
	some service in input.services
	not regex.match(`^[a-z][a-z0-9]*(-[a-z0-9]+)*$`, service.name)
	message := sprintf("services/%s: application directory names are lowercase kebab-case", [service.name])
}
