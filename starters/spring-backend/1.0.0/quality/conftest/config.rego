# Spring configuration of services (application*.yml, .yaml and .properties under
# src/main/resources, each YAML document separately; scripts/check-policies.sh):
# only migrations change a schema; Hibernate and JPA may at most validate it
# (knowledge/decisions/DEC-004 Q3, STC-029). Circular bean references stay rejected (DEC-006 Q4).
package kbi.config

import rego.v1

# Normalized setting name suffix -> allowed values. Keys match in dotted or nested form and with
# Spring's relaxed binding (ddl-auto, ddl_auto, ddlAuto).
schema_settings := {
	"jpa.hibernate.ddlauto": {"validate", "none"},
	"hibernate.hbm2ddl.auto": {"validate", "none"},
	"persistence.schemageneration.database.action": {"none"},
}

normalized(path) := lower(replace(replace(concat(".", [sprintf("%v", [p]) | some p in path]), "-", ""), "_", ""))

deny contains message if {
	walk(input, [path, value])
	not is_object(value)
	not is_array(value)
	key := normalized(path)
	some suffix, allowed in schema_settings
	endswith(key, suffix)
	setting := lower(trim_space(sprintf("%v", [value])))
	not setting in allowed
	message := sprintf("%s = %v: only migrations change the schema; allowed values are %s (DEC-004, STC-029)", [concat(".", [sprintf("%v", [p]) | some p in path]), value, concat(", ", sort(allowed))])
}

# ARCH-CYCLE-004: Spring Boot rejects circular bean references by default; a service must not re-enable them.
deny contains message if {
	walk(input, [path, value])
	not is_object(value)
	not is_array(value)
	endswith(normalized(path), "spring.main.allowcircularreferences")
	lower(trim_space(sprintf("%v", [value]))) == "true"
	message := sprintf("%s = %v: circular bean references must stay disabled; break the cycle instead (DEC-006, ARCH-CYCLE-004)", [concat(".", [sprintf("%v", [p]) | some p in path]), value])
}
