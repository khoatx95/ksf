# Operational baseline of Java services (scripts/check-policies.sh builds the input; DEC-013 K11):
# the approved BOM as parent (Q4), Actuator for health endpoints (Q1), a default Spring configuration
# file whose settings springsettings.rego checks, and no profile files except application-local (Q13c).
package kbi.operations

import rego.v1

actuator := "org.springframework.boot:spring-boot-starter-actuator"

default_config(path) if regex.match(`(^|/)src/main/resources/application\.(ya?ml|properties)$`, path)

profile_of(path) := profile if {
	groups := regex.find_all_string_submatch_n(`(^|/)src/main/resources/application-([^/.]+)\.(ya?ml|properties)$`, path, 1)
	count(groups) == 1
	profile := groups[0][2]
}

deny contains message if {
	some service in input.services
	service.javaSources
	root := service.maven.root
	is_object(root)
	bom := input.approvedBom
	parent := object.get(root, "parent", null)
	not same_parent(parent, bom)
	message := sprintf("services/%s: pom.xml parent must be %s:%s:%s, the approved BOM (config/maven/approved-bom.json, DEC-013 K11 Q4)", [service.name, bom.groupId, bom.artifactId, bom.version])
}

same_parent(parent, bom) if {
	is_object(parent)
	parent.groupId == bom.groupId
	parent.artifactId == bom.artifactId
	parent.version == bom.version
}

deny contains message if {
	some service in input.services
	service.javaSources
	root := service.maven.root
	is_object(root)
	not actuator in object.get(root, "runtimeDependencies", [])
	message := sprintf("services/%s: pom.xml needs %s for the liveness and readiness endpoints (DEC-013 K11 Q1)", [service.name, actuator])
}

deny contains message if {
	some service in input.services
	service.javaSources
	not has_default_config(service)
	message := sprintf("services/%s: needs src/main/resources/application.yaml (or .yml, .properties) with the management and logging settings (DEC-013 K11 Q1, Q2)", [service.name])
}

has_default_config(service) if {
	some path in object.get(service, "springConfigFiles", [])
	default_config(path)
}

deny contains message if {
	some service in input.services
	some path in object.get(service, "springConfigFiles", [])
	profile := profile_of(path)
	profile != "local"
	message := sprintf("services/%s: %s: only application-local profile files are allowed; environments differ through environment variables (DEC-013 K11 Q13c)", [service.name, path])
}
