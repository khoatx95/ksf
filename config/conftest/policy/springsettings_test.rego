package kbi.springsettings_test

import rego.v1

import data.kbi.springsettings

path := "/repo/services/orders/src/main/resources/application.yaml"

compliant := {
	"management": {"endpoints": {"web": {"exposure": {"include": "health"}}}, "endpoint": {"health": {"probes": {"enabled": true}}}},
	"logging": {"structured": {"format": {"console": "ecs"}}},
	"server": {"shutdown": "graceful"},
	"spring": {"lifecycle": {"timeout-per-shutdown-phase": "20s"}},
}

test_compliant_yaml_passes if {
	count(springsettings.deny) == 0 with input as [{"path": path, "contents": compliant}]
}

test_settings_across_documents_and_list_values_pass if {
	documents := [
		{"management": {"endpoints": {"web": {"exposure": {"include": ["health"]}}}}},
		{"management.endpoint.health.probes.enabled": "true", "logging": {"structured": {"format": {"console": "ecs"}}}},
		{"server.shutdown": "graceful", "spring.lifecycle.timeout-per-shutdown-phase": "15s"},
	]
	count(springsettings.deny) == 0 with input as [{"path": path, "contents": documents}]
}

test_properties_file_passes if {
	properties := {
		"management.endpoints.web.exposure.include": "health",
		"management.endpoint.health.probes.enabled": "true",
		"logging.structured.format.console": "ecs",
		"server.shutdown": "graceful",
		"spring.lifecycle.timeout-per-shutdown-phase": "20s",
	}
	count(springsettings.deny) == 0 with input as [{"path": "/repo/services/orders/src/main/resources/application.properties", "contents": properties}]
}

test_exposing_more_endpoints_fails if {
	contents := object.union(compliant, {"management": {"endpoints": {"web": {"exposure": {"include": ["health", "env"]}}}, "endpoint": {"health": {"probes": {"enabled": true}}}}})
	some message in springsettings.deny with input as [{"path": path, "contents": contents}]
	contains(message, "management.endpoints.web.exposure.include to health")
}

test_missing_settings_fail if {
	denials := springsettings.deny with input as [{"path": path, "contents": {"spring": {"application": {"name": "orders"}}}}]
	count(denials) == 5
}

test_profile_documents_do_not_count if {
	documents := [{"spring": {"application": {"name": "orders"}}}, object.union(compliant, {"spring": {"config": {"activate": {"on-profile": "local"}}}})]
	some message in springsettings.deny with input as [{"path": path, "contents": documents}]
	contains(message, "logging.structured.format.console to ecs")
}

test_plain_logs_fail if {
	contents := object.union(compliant, {"logging": {"structured": {"format": {"console": "logstash"}}}})
	some message in springsettings.deny with input as [{"path": path, "contents": contents}]
	contains(message, "Elastic Common Schema")
}

test_shutdown_must_be_graceful_and_short if {
	immediate := object.union(compliant, {"server": {"shutdown": "immediate"}})
	some message in springsettings.deny with input as [{"path": path, "contents": immediate}]
	contains(message, "server.shutdown to graceful")
	long := object.union(compliant, {"spring": {"lifecycle": {"timeout-per-shutdown-phase": "45s"}}})
	some other in springsettings.deny with input as [{"path": path, "contents": long}]
	contains(other, "at most 20s")
}

mail_pom := {"path": "/repo/services/orders/pom.xml", "contents": {"project": {"dependencies": {"dependency": [{"groupId": "org.springframework.boot", "artifactId": "spring-boot-starter-mail"}]}}}}

mail_timeouts := {"spring": {"mail": {"properties": {"mail.smtp.connectiontimeout": 5000, "mail.smtp.timeout": 10000, "mail.smtp.writetimeout": 10000}}}}

test_mail_services_need_smtp_timeouts if {
	count(springsettings.deny) == 0 with input as [{"path": path, "contents": object.union(compliant, mail_timeouts)}, mail_pom]
	count(springsettings.deny) == 0 with input as [{"path": path, "contents": compliant}, object.union(mail_pom, {"contents": {"project": {"dependencies": {"dependency": {"artifactId": "spring-boot-starter-web"}}}}})]
	denials := springsettings.deny with input as [{"path": path, "contents": compliant}, mail_pom]
	count(denials) == 3
	slow := object.union(compliant, {"spring": {"mail": {"properties": {"mail.smtp.connectiontimeout": 5000, "mail.smtp.timeout": 60000, "mail.smtp.writetimeout": 10000}}}})
	some message in springsettings.deny with input as [{"path": path, "contents": slow}, mail_pom]
	contains(message, "spring.mail.properties.mail.smtp.timeout to at most 10000 milliseconds")
}
