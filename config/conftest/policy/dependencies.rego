# Direct dependencies of Java services (knowledge/decisions/DEC-013 K23):
# - Q1: a service that uses a relational database migrates its schema with Flyway, never Liquibase;
# - Q2: every direct dependency belongs to an approved Maven group. Add a group here, reviewed like
#   code, before a service uses it. Transitive dependencies are checked by Trivy (vulnerabilities
#   and licenses), not by this list.
# Facts come from scripts/services-inventory.py.
package kbi.services

import rego.v1

allowed_groups := {
	"org.springframework.boot",
	"org.flywaydb",
	"org.postgresql",
	"org.jspecify",
	"com.bucket4j",
	"com.github.ben-manes.caffeine",
	# MapStruct for the Data Mapper pattern, which DEC-005 Q4 already governs.
	"org.mapstruct",
	# Micrometer and OpenTelemetry for metrics and traces (DEC-013 K26 Q3).
	"io.micrometer",
	"io.opentelemetry",
	# Test only. REST Assured runs the end-to-end tests (DEC-013 K25).
	"io.rest-assured",
	"org.testcontainers",
	"org.awaitility",
	"com.icegreen",
	"com.atlassian.oai",
	# Test only. WireMock stubs other services in integration tests.
	"org.wiremock",
	# Resilience4j's circuit breaker on calls to other services (DEC-013 K7).
	"io.github.resilience4j",
	# json-schema-validator checks event payloads against their AsyncAPI schema (DEC-011 Q1).
	"com.networknt",
	# spring-security-crypto's DelegatingPasswordEncoder and Argon2id, which needs Bouncy Castle:
	# BCrypt cannot hash passwords longer than 72 bytes.
	"org.springframework.security",
	"org.bouncycastle",
	# Kafka Streams, the stream processor of etl (PRD-019, DEC-033).
	"org.apache.kafka",
	# Kafka Connect's plugins for change data capture and Kinesis, their JSON and the worker's log
	# (PRD-020, DEC-033).
	"io.debezium",
	"org.apache.camel.kafkaconnector",
	"com.fasterxml.jackson.core",
	"org.apache.logging.log4j",
	# DuckDB and Spark, the engines of the lakehouse, with Hadoop's file system for S3 (PRD-021, DEC-033).
	"org.duckdb",
	"org.apache.spark",
	"org.apache.hadoop",
	# Test only. Delta Lake's own library reads the tables that the service writes; JUnit and AssertJ
	# test the build of Spark, which has no Spring Boot starter for them.
	"io.delta",
	"org.junit.jupiter",
	"org.assertj",
	# GraphQL Java, for the GraphQL half of the data API of etl (PRD-024, DEC-033).
	"com.graphql-java",
	# Eclipse Paho, the MQTT 5 client of etl's event ingestion (PRD-018, DEC-033).
	"org.eclipse.paho",
	# The AWS SDK's S3 client, for object storage through the S3 API (DEC-017).
	"software.amazon.awssdk",
	# Spring AI's MCP server (DEC-020).
	"org.springframework.ai",
	# The ANTLR runtime of the PostgreSQL parser, and Jackson's YAML format (DEC-025 005-1, 005-2).
	"org.antlr",
	"tools.jackson.dataformat",
	# WebAuthn4J verifies passkeys (DEC-025 006-1).
	"com.webauthn4j",
	# The sandbox runner's Docker Engine transport, the tar archives that the engine takes and gives,
	# and the annotations that transport is compiled against (DEC-025 009-9).
	"com.github.docker-java",
	"org.apache.commons",
	"org.immutables",
	# The annotations that the PostgreSQL driver is compiled against (PRD-022, DEC-033).
	"org.checkerframework",
}

relational_dependencies := {
	"org.springframework.boot:spring-boot-starter-data-jpa",
	"org.springframework.boot:spring-boot-starter-data-jdbc",
	"org.springframework.boot:spring-boot-starter-jdbc",
	"org.postgresql:postgresql",
	"com.mysql:mysql-connector-j",
	"org.mariadb.jdbc:mariadb-java-client",
}

flyway := "org.springframework.boot:spring-boot-starter-flyway"

service_dependencies(service) := {dependency |
	some _, pom in service.maven.poms
	some dependency in object.get(pom, "dependencies", [])
}

group(dependency) := split(dependency, ":")[0]

deny contains message if {
	some service in input.services
	service.javaSources
	some path, pom in service.maven.poms
	some dependency in object.get(pom, "dependencies", [])
	not group(dependency) in allowed_groups
	message := sprintf("services/%s: %s depends on %s, whose group %s is not approved; add the group to config/conftest/policy/dependencies.rego first (DEC-013 K23 Q2)", [service.name, path, dependency, group(dependency)])
}

deny contains message if {
	some service in input.services
	dependencies := service_dependencies(service)
	some database in dependencies & relational_dependencies
	not flyway in dependencies
	message := sprintf("services/%s: uses a relational database (%s) and must migrate its schema with %s (DEC-013 K23 Q1)", [service.name, database, flyway])
}

deny contains message if {
	some service in input.services
	some dependency in service_dependencies(service)
	group(dependency) == "org.liquibase"
	message := sprintf("services/%s: %s: schema migrations use Flyway, not Liquibase (DEC-013 K23 Q1, STC-002)", [service.name, dependency])
}

deny contains message if {
	some service in input.services
	"org.springframework.boot:spring-boot-starter-liquibase" in service_dependencies(service)
	message := sprintf("services/%s: org.springframework.boot:spring-boot-starter-liquibase: schema migrations use Flyway, not Liquibase (DEC-013 K23 Q1, STC-002)", [service.name])
}
