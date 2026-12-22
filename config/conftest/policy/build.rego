# Java services build with the Maven wrapper and the shared Maven Enforcer rules, no service
# depends on another service's artifacts (knowledge/decisions/DEC-003 Q4), and each service's root
# pom is com.kbi:<directory name> (STD-DEP-09, DEC-013 K30 Q1): delivery derives the image kbi/<name>
# and the release tag <name>-v<version> from the same name.
# Facts come from scripts/services-inventory.py.
package kbi.services

import rego.v1

enforcer_version := "3.7.0"

enforcer_rules := "${maven.multiModuleProjectDirectory}/../../config/maven/enforcer-rules.xml"

deny contains message if {
	some service in input.services
	service.javaSources
	not service.mavenWrapper
	message := sprintf("services/%s: Java application must have .mvn/wrapper/maven-wrapper.properties: the Maven wrapper (DEC-003)", [service.name])
}

deny contains message if {
	some service in input.services
	service.javaSources
	some file in service.gradleFiles
	message := sprintf("services/%s: %s: Java applications build with Maven; Gradle needs a new decision (DEC-003)", [service.name, file])
}

deny contains message if {
	some service in input.services
	service.javaSources
	some path, pom in service.maven.poms
	pom.error
	message := sprintf("services/%s: %s cannot be parsed: %s", [service.name, path, pom.error])
}

enforcer_problem(enforcer) := "does not declare maven-enforcer-plugin" if enforcer == null
else := sprintf("must use maven-enforcer-plugin %s, not %v", [enforcer_version, enforcer.version]) if enforcer.version != enforcer_version
else := "needs an execution with the enforce goal" if not "enforce" in enforcer.goals
else := "must run the enforce execution in the validate phase, so every build runs it" if {
	some phase in enforcer.phases
	phase != "validate"
}
else := sprintf("must load the shared rules with externalRules location %s", [enforcer_rules]) if not enforcer_rules in enforcer.externalRules
else := "must not skip the Enforcer" if enforcer.skip
else := "must not disable Enforcer failures" if enforcer.failDisabled

deny contains message if {
	some service in input.services
	service.javaSources
	root := service.maven.root
	root != null
	not root.error
	problem := enforcer_problem(root.enforcer)
	message := sprintf("services/%s: pom.xml %s (config/maven/README.md, DEC-003)", [service.name, problem])
}

deny contains message if {
	some service in input.services
	some other in input.services
	other.name != service.name
	some path, pom in service.maven.poms
	some dependency in object.get(pom, "dependencies", [])
	some _, artifact in other.maven.poms
	dependency == artifact.coordinates
	message := sprintf("services/%s: %s depends on %s, an artifact of services/%s; use its published API or events (DEC-003)", [service.name, path, dependency, other.name])
}

artifact_group := "com.kbi"

deny contains message if {
	some service in input.services
	service.javaSources
	root := service.maven.root
	not root.error
	expected := sprintf("%s:%s", [artifact_group, service.name])
	root.coordinates != expected
	message := sprintf("services/%s: pom.xml coordinates must be %s, not %s (STD-DEP-09, DEC-013 K30 Q1)", [service.name, expected, root.coordinates])
}
