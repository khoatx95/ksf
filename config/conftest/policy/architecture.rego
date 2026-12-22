# The architecture a Java service declares in architecture.json agrees with its code and contracts
# (knowledge/decisions/DEC-003 Q2). Facts come from scripts/services-inventory.py.
package kbi.services

import rego.v1

# Communication style -> the contract kind it requires under api/.
contract_for := {"request-response": "openapi", "event-driven": "asyncapi"}

contract_name := {"openapi": "OpenAPI", "asyncapi": "AsyncAPI"}

# Adapter group -> the communication style it implies.
style_for_adapter := {"in.web": "request-response", "in.messaging": "event-driven", "out.messaging": "event-driven"}

declaration(service) := service.architecture if is_object(service.architecture)
else := {}

declares(service, key, value) if value in object.get(declaration(service), key, [])

has_contract(service, kind) if {
	some contract in service.contracts
	contract.kind == kind
}

deny contains message if {
	some service in input.services
	service.javaSources
	some style, kind in contract_for
	declares(service, "communication", style)
	not has_contract(service, kind)
	message := sprintf("services/%s: communication declares %s, so an %s contract is required under api/ (DEC-003)", [service.name, style, contract_name[kind]])
}

deny contains message if {
	some service in input.services
	service.javaSources
	some style, kind in contract_for
	has_contract(service, kind)
	not declares(service, "communication", style)
	message := sprintf("services/%s: an %s contract under api/ requires \"%s\" in architecture.json communication (DEC-003)", [service.name, contract_name[kind], style])
}

deny contains message if {
	some service in input.services
	service.javaSources
	some group in service.adapters
	style := style_for_adapter[group]
	not declares(service, "communication", style)
	message := sprintf("services/%s: adapter.%s requires \"%s\" in architecture.json communication (DEC-003)", [service.name, group, style])
}

deny contains message if {
	some service in input.services
	service.javaSources
	"out.persistence" in service.adapters
	count(object.get(declaration(service), "data", [])) == 0
	message := sprintf("services/%s: adapter.out.persistence requires the owned data architecture (crud or event-sourcing) in architecture.json data (DEC-003)", [service.name])
}
