# Engineering pattern rules adopted in knowledge/decisions/DEC-005. Facts come from
# scripts/services-inventory.py; the pattern IDs and relationships from config/patterns/registry.json.
package kbi.services

import rego.v1

# Q4, Data Mapper: when a build runs MapStruct, unmapped target fields fail compilation.
mapstruct_processor := "org.mapstruct:mapstruct-processor"

mapstruct_argument := "-Amapstruct.unmappedTargetPolicy=ERROR"

compiler(pom) := pom.compiler if is_object(pom.compiler)
else := {}

compiler_arguments(pom) := object.get(compiler(pom), "compilerArgs", [])

uses_mapstruct(pom) if {
	some path in object.get(compiler(pom), "processorPaths", [])
	startswith(path, concat("", [mapstruct_processor, ":"]))
}

uses_mapstruct(pom) if mapstruct_processor in object.get(pom, "dependencies", [])

fails_unmapped_targets(service, pom) if mapstruct_argument in compiler_arguments(pom)

fails_unmapped_targets(service, _) if {
	is_object(service.maven.root)
	mapstruct_argument in compiler_arguments(service.maven.root)
}

deny contains message if {
	some service in input.services
	some path, pom in service.maven.poms
	uses_mapstruct(pom)
	not fails_unmapped_targets(service, pom)
	message := sprintf("services/%s: %s runs the MapStruct processor, so this pom or the root pom must pass %s to the compiler (Data Mapper, DEC-005 Q4)", [service.name, path, mapstruct_argument])
}

# Q5: declared patterns exist, and combinations that need a decision cite one.
declared_patterns(service) := object.get(declaration(service), "patterns", [])

citations(service) := object.get(declaration(service), "patternDecisions", [])

declares_side(service, side) if {
	some pattern in side.patterns
	pattern in declared_patterns(service)
}

# Relationships between two declared patterns that the catalog does not call complementary.
needs_decision(service) := {relationship |
	some relationship in object.get(input, ["patternCatalog", "relationships"], [])
	relationship.type != "complementary"
	declares_side(service, relationship.sides[0])
	declares_side(service, relationship.sides[1])
}

cites(service, id) if {
	some citation in citations(service)
	citation.relationship == id
}

deny contains message if {
	some service in input.services
	some pattern in declared_patterns(service)
	not pattern in object.get(input, ["patternCatalog", "patterns"], [])
	message := sprintf("services/%s: architecture.json declares the unknown pattern %s; use an id from config/patterns/registry.json (DEC-005)", [service.name, pattern])
}

deny contains message if {
	some service in input.services
	some relationship in needs_decision(service)
	not cites(service, relationship.id)
	message := sprintf("services/%s: the declared patterns %s / %s have the %s relationship %s; cite a decided record for it in architecture.json patternDecisions (knowledge/patterns/12-pattern-conflicts.md, DEC-005)", [service.name, relationship.sides[0].name, relationship.sides[1].name, relationship.type, relationship.id])
}

deny contains message if {
	some service in input.services
	some citation in citations(service)
	not citation.relationship in {relationship.id | some relationship in needs_decision(service)}
	message := sprintf("services/%s: patternDecisions cites %s, but the declared patterns do not combine as that relationship describes (DEC-005)", [service.name, citation.relationship])
}

deny contains message if {
	some service in input.services
	some fact in service.patternDecisions
	fact.problem != null
	message := sprintf("services/%s: patternDecisions for %s does not approve it: %s (DEC-005)", [service.name, fact.relationship, fact.problem])
}

event_sourcing := "distributed-transaction/event-sourcing"

deny contains message if {
	some service in input.services
	declares(service, "data", "event-sourcing")
	not event_sourcing in declared_patterns(service)
	message := sprintf("services/%s: data declares event-sourcing, so patterns must include %s (DEC-005)", [service.name, event_sourcing])
}

deny contains message if {
	some service in input.services
	event_sourcing in declared_patterns(service)
	not declares(service, "data", "event-sourcing")
	message := sprintf("services/%s: patterns include %s, so data must include event-sourcing (DEC-005)", [service.name, event_sourcing])
}
