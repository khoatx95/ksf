package kbi.services_test

import rego.v1

import data.kbi.services

with_dependencies(dependencies) := with_service({"maven": object.union(service.maven, {"poms": {"pom.xml": object.union(service.maven.poms["pom.xml"], {"dependencies": dependencies})}})})

test_approved_groups_pass if {
	count(services.deny) == 0 with input as with_dependencies(["org.springframework.boot:spring-boot-starter-webmvc", "com.github.ben-manes.caffeine:caffeine"])
}

test_unapproved_group_is_denied if {
	services.deny["services/orders: pom.xml depends on com.google.guava:guava, whose group com.google.guava is not approved; add the group to config/conftest/policy/dependencies.rego first (DEC-013 K23 Q2)"] with input as with_dependencies(["com.google.guava:guava"])
}

test_relational_database_needs_flyway if {
	services.deny["services/orders: uses a relational database (org.springframework.boot:spring-boot-starter-data-jpa) and must migrate its schema with org.springframework.boot:spring-boot-starter-flyway (DEC-013 K23 Q1)"] with input as with_dependencies(["org.springframework.boot:spring-boot-starter-data-jpa"])
}

test_relational_database_with_flyway_passes if {
	count(services.deny) == 0 with input as with_dependencies(["org.springframework.boot:spring-boot-starter-data-jpa", "org.springframework.boot:spring-boot-starter-flyway", "org.postgresql:postgresql"])
}

test_liquibase_is_denied if {
	services.deny["services/orders: org.springframework.boot:spring-boot-starter-liquibase: schema migrations use Flyway, not Liquibase (DEC-013 K23 Q1, STC-002)"] with input as with_dependencies(["org.springframework.boot:spring-boot-starter-liquibase"])
	services.deny["services/orders: org.liquibase:liquibase-core: schema migrations use Flyway, not Liquibase (DEC-013 K23 Q1, STC-002)"] with input as with_dependencies(["org.liquibase:liquibase-core"])
}
