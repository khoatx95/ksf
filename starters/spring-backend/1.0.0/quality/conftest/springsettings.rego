# Required Spring settings of each service's default configuration (scripts/check-policies.sh runs
# Conftest with --combine over every src/main/resources/application.{yml,yaml,properties}; documents
# that activate a profile are ignored):
# - only the health endpoint is exposed, with liveness and readiness probes (DEC-013 K11 Q1);
# - console logs are structured in Elastic Common Schema (DEC-013 K11 Q2);
# - shutdown is graceful, with a phase of at most 20 seconds, inside the 30 seconds that
#   compose.rego gives a container to stop (STD-REL-07, STC-015, DEC-013 K28 Q2);
# - a service that depends on spring-boot-starter-mail (its pom.xml is in the combined input) sets
#   SMTP connect, read and write timeouts of at most 5, 10 and 10 seconds (STD-REL-01, DEC-013 K4).
package kbi.springsettings

import rego.v1

normalized(path) := lower(replace(replace(concat(".", [sprintf("%v", [p]) | some p in path]), "-", ""), "_", ""))

service_of(path) := name if {
	groups := regex.find_all_string_submatch_n(`([^/]+)/src/main/resources/application\.(ya?ml|properties)$`, path, 1)
	count(groups) == 1
	name := groups[0][1]
}

documents(contents) := contents if is_array(contents)

documents(contents) := [contents] if not is_array(contents)

activates_profile(document) if {
	walk(document, [path, _])
	normalized(path) == "spring.config.activate.onprofile"
}

# service name -> values of a normalized setting in the default documents
values[service][key] contains text if {
	some file in input
	service := service_of(file.path)
	some document in documents(file.contents)
	is_object(document)
	not activates_profile(document)
	walk(document, [path, value])
	not is_object(value)
	not is_array(value)
	raw := normalized(path)
	key := regex.replace(raw, `\.[0-9]+$`, "")
	text := lower(trim_space(sprintf("%v", [value])))
}

services contains service if {
	some file in input
	service := service_of(file.path)
}

required := {
	"management.endpoints.web.exposure.include": {"health"},
	"management.endpoint.health.probes.enabled": {"true"},
	"logging.structured.format.console": {"ecs"},
	"server.shutdown": {"graceful"},
}

reasons := {
	"management.endpoints.web.exposure.include": "expose only the health endpoint (DEC-013 K11 Q1)",
	"management.endpoint.health.probes.enabled": "enable the liveness and readiness probes (DEC-013 K11 Q1)",
	"logging.structured.format.console": "write console logs in Elastic Common Schema (DEC-013 K11 Q2)",
	"server.shutdown": "let requests in flight finish before stopping (STD-REL-07)",
}

deny contains message if {
	some service in services
	some key, allowed in required
	found := object.get(object.get(values, service, {}), key, set())
	not valid(found, allowed)
	message := sprintf("services/%s: default configuration must set %s to %s: %s", [service, key, concat(", ", sort(allowed)), reasons[key]])
}

valid(found, allowed) if {
	count(found) > 0
	count(found - allowed) == 0
}

shutdown_phase := "spring.lifecycle.timeoutpershutdownphase"

maximum_shutdown_phase := time.parse_duration_ns("20s")

short_enough(found) if {
	count(found) == 1
	some text in found
	time.parse_duration_ns(text) <= maximum_shutdown_phase
}

deny contains message if {
	some service in services
	found := object.get(object.get(values, service, {}), shutdown_phase, set())
	not short_enough(found)
	message := sprintf("services/%s: default configuration must set spring.lifecycle.timeout-per-shutdown-phase to a duration of at most 20s, within the container's 30s stop grace period (STD-REL-07)", [service])
}

pom_service(path) := name if {
	groups := regex.find_all_string_submatch_n(`([^/]+)/pom\.xml$`, path, 1)
	count(groups) == 1
	name := groups[0][1]
}

as_list(value) := value if is_array(value)

as_list(value) := [value] if is_object(value)

mail_services contains service if {
	some file in input
	service := pom_service(file.path)
	some dependency in as_list(object.get(object.get(file.contents.project, "dependencies", {}), "dependency", []))
	dependency.artifactId == "spring-boot-starter-mail"
}

# Jakarta Mail timeouts in milliseconds, and the most each may be (DEC-013 K4).
mail_timeouts := {
	"spring.mail.properties.mail.smtp.connectiontimeout": 5000,
	"spring.mail.properties.mail.smtp.timeout": 10000,
	"spring.mail.properties.mail.smtp.writetimeout": 10000,
}

bounded(found, maximum) if {
	count(found) == 1
	some text in found
	regex.match(`^[0-9]+$`, text)
	to_number(text) > 0
	to_number(text) <= maximum
}

deny contains message if {
	some service in mail_services
	some key, maximum in mail_timeouts
	found := object.get(object.get(values, service, {}), key, set())
	not bounded(found, maximum)
	message := sprintf("services/%s: sends mail, so the default configuration must set %s to at most %d milliseconds: Jakarta Mail waits forever otherwise (STD-REL-01, DEC-013 K4)", [service, key, maximum])
}
