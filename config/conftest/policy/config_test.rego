package kbi.config_test

import rego.v1

import data.kbi.config

test_validate_and_none_pass if {
	count(config.deny) == 0 with input as {"spring": {"jpa": {"hibernate": {"ddl-auto": "validate"}, "properties": {"hibernate.hbm2ddl.auto": "none"}}}}
}

test_unrelated_settings_pass if {
	count(config.deny) == 0 with input as {"spring": {"application": {"name": "orders"}, "jpa": {"open-in-view": false}}}
}

test_nested_update_is_denied if {
	config.deny["spring.jpa.hibernate.ddl-auto = update: only migrations change the schema; allowed values are none, validate (DEC-004, STC-029)"] with input as {"spring": {"jpa": {"hibernate": {"ddl-auto": "update"}}}}
}

test_dotted_properties_key_is_denied if {
	config.deny["spring.jpa.hibernate.ddl-auto = create: only migrations change the schema; allowed values are none, validate (DEC-004, STC-029)"] with input as {"spring.jpa.hibernate.ddl-auto": "create"}
}

test_relaxed_binding_is_denied if {
	config.deny["spring.jpa.hibernate.ddlAuto = create-drop: only migrations change the schema; allowed values are none, validate (DEC-004, STC-029)"] with input as {"spring": {"jpa": {"hibernate": {"ddlAuto": "create-drop"}}}}
	config.deny["spring.jpa.hibernate.ddl_auto = UPDATE: only migrations change the schema; allowed values are none, validate (DEC-004, STC-029)"] with input as {"spring": {"jpa.hibernate.ddl_auto": "UPDATE"}}
}

test_hibernate_property_is_denied if {
	config.deny["spring.jpa.properties.hibernate.hbm2ddl.auto = update: only migrations change the schema; allowed values are none, validate (DEC-004, STC-029)"] with input as {"spring.jpa.properties.hibernate.hbm2ddl.auto": "update"}
}

test_jpa_schema_generation_is_denied if {
	config.deny["spring.jpa.properties.jakarta.persistence.schema-generation.database.action = create: only migrations change the schema; allowed values are none (DEC-004, STC-029)"] with input as {"spring": {"jpa": {"properties": {"jakarta.persistence.schema-generation.database.action": "create"}}}}
}

test_placeholder_is_denied if {
	config.deny["spring.jpa.hibernate.ddl-auto = ${DDL_AUTO:update}: only migrations change the schema; allowed values are none, validate (DEC-004, STC-029)"] with input as {"spring.jpa.hibernate.ddl-auto": "${DDL_AUTO:update}"}
}

test_circular_references_are_denied if {
	config.deny["spring.main.allow-circular-references = true: circular bean references must stay disabled; break the cycle instead (DEC-006, ARCH-CYCLE-004)"] with input as {"spring": {"main": {"allow-circular-references": true}}}
	config.deny["spring.main.allowCircularReferences = TRUE: circular bean references must stay disabled; break the cycle instead (DEC-006, ARCH-CYCLE-004)"] with input as {"spring.main.allowCircularReferences": "TRUE"}
}

test_circular_references_disabled_pass if {
	count(config.deny) == 0 with input as {"spring": {"main": {"allow-circular-references": false}}}
}
