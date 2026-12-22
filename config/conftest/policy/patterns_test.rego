package kbi.services_test

import rego.v1

import data.kbi.services

# A subset of config/patterns/registry.json: one conditional, one complementary and one
# relationship whose second side is a requirement, not a cataloged pattern.
catalog := {
	"patterns": [
		"application/data-mapper", "distributed-transaction/event-sourcing",
		"distributed-transaction/transactional-outbox", "distributed-transaction/idempotent-consumer",
		"resilience/retry", "resilience/circuit-breaker",
	],
	"relationships": [
		{"id": "PAT-016", "type": "conditional", "sides": [
			{"name": "Retry", "patterns": ["resilience/retry"]},
			{"name": "Circuit Breaker", "patterns": ["resilience/circuit-breaker"]},
		]},
		{"id": "PAT-029", "type": "complementary", "sides": [
			{"name": "Transactional Outbox", "patterns": ["distributed-transaction/transactional-outbox"]},
			{"name": "Idempotent Consumer", "patterns": ["distributed-transaction/idempotent-consumer"]},
		]},
		{"id": "PAT-012", "type": "conflicting", "sides": [
			{"name": "Retry", "patterns": ["resilience/retry"]},
			{"name": "Fail Fast", "patterns": []},
		]},
	],
}

declaring(architecture, decisions) := object.union(with_service({"architecture": object.union(service.architecture, architecture), "patternDecisions": decisions}), {"patternCatalog": catalog})

with_pom(pom, root_compiler) := object.union(with_service({"maven": {
	"root": object.union(service.maven.root, {"compiler": root_compiler}),
	"poms": {"pom.xml": object.union(service.maven.root, {"compiler": root_compiler}), "mapping/pom.xml": pom},
}}), {"patternCatalog": catalog})

mapstruct_message := "services/orders: mapping/pom.xml runs the MapStruct processor, so this pom or the root pom must pass -Amapstruct.unmappedTargetPolicy=ERROR to the compiler (Data Mapper, DEC-005 Q4)"

test_mapstruct_processor_path_needs_error_policy if {
	services.deny[mapstruct_message] with input as with_pom({"coordinates": "com.example:mapping", "dependencies": [], "compiler": {"processorPaths": ["org.mapstruct:mapstruct-processor:1.6.3"], "compilerArgs": []}}, compiler)
}

test_mapstruct_dependency_needs_error_policy if {
	services.deny[mapstruct_message] with input as with_pom({"coordinates": "com.example:mapping", "dependencies": ["org.mapstruct:mapstruct-processor"], "compiler": null}, compiler)
}

test_mapstruct_error_policy_in_module_or_root_passes if {
	count(services.deny) == 0 with input as with_pom({"coordinates": "com.example:mapping", "dependencies": [], "compiler": {"processorPaths": ["org.mapstruct:mapstruct-processor:"], "compilerArgs": ["-Amapstruct.unmappedTargetPolicy=ERROR"]}}, compiler)
	count(services.deny) == 0 with input as with_pom({"coordinates": "com.example:mapping", "dependencies": ["org.mapstruct:mapstruct-processor"], "compiler": null}, object.union(compiler, {"compilerArgs": array.concat(compiler.compilerArgs, ["-Amapstruct.unmappedTargetPolicy=ERROR"])}))
}

test_unknown_pattern_is_denied if {
	services.deny["services/orders: architecture.json declares the unknown pattern resilience/retries; use an id from config/patterns/registry.json (DEC-005)"] with input as declaring({"patterns": ["resilience/retries"]}, [])
}

test_conditional_pair_needs_a_decision if {
	services.deny["services/orders: the declared patterns Retry / Circuit Breaker have the conditional relationship PAT-016; cite a decided record for it in architecture.json patternDecisions (knowledge/patterns/12-pattern-conflicts.md, DEC-005)"] with input as declaring({"patterns": ["resilience/retry", "resilience/circuit-breaker"]}, [])
}

citation := {"relationship": "PAT-016", "decision": "knowledge/decisions/DEC-999-retry-order.md"}

test_cited_decided_pair_passes if {
	count(services.deny) == 0 with input as declaring(
		{"patterns": ["resilience/retry", "resilience/circuit-breaker"], "patternDecisions": [citation]},
		[object.union(citation, {"problem": null})],
	)
}

test_citation_that_does_not_approve_is_denied if {
	services.deny["services/orders: patternDecisions for PAT-016 does not approve it: PAT-016 decision is not decided: knowledge/decisions/DEC-999-retry-order.md (DEC-005)"] with input as declaring(
		{"patterns": ["resilience/retry", "resilience/circuit-breaker"], "patternDecisions": [citation]},
		[object.union(citation, {"problem": "PAT-016 decision is not decided: knowledge/decisions/DEC-999-retry-order.md"})],
	)
}

test_stale_citation_is_denied if {
	services.deny["services/orders: patternDecisions cites PAT-016, but the declared patterns do not combine as that relationship describes (DEC-005)"] with input as declaring(
		{"patterns": ["resilience/retry"], "patternDecisions": [citation]},
		[object.union(citation, {"problem": null})],
	)
}

test_complementary_and_requirement_relationships_need_no_decision if {
	count(services.deny) == 0 with input as declaring({"patterns": [
		"distributed-transaction/transactional-outbox",
		"distributed-transaction/idempotent-consumer", "resilience/retry",
	]}, [])
}

test_event_sourcing_declarations_agree if {
	services.deny["services/orders: data declares event-sourcing, so patterns must include distributed-transaction/event-sourcing (DEC-005)"] with input as declaring({"data": ["event-sourcing"]}, [])
	services.deny["services/orders: patterns include distributed-transaction/event-sourcing, so data must include event-sourcing (DEC-005)"] with input as declaring({"patterns": ["distributed-transaction/event-sourcing"]}, [])
	count(services.deny) == 0 with input as declaring({"data": ["event-sourcing"], "patterns": ["distributed-transaction/event-sourcing"]}, [])
}
