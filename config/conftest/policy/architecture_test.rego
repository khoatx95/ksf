package kbi.services_test

import rego.v1

import data.kbi.services

test_request_response_requires_openapi if {
	services.deny["services/orders: communication declares request-response, so an OpenAPI contract is required under api/ (DEC-003)"] with input as with_service({"contracts": []})
}

test_event_driven_requires_asyncapi if {
	services.deny["services/orders: communication declares event-driven, so an AsyncAPI contract is required under api/ (DEC-003)"] with input as with_service({"architecture": {"communication": ["request-response", "event-driven"], "data": ["crud"]}})
}

test_undeclared_contract_is_denied if {
	services.deny["services/orders: an AsyncAPI contract under api/ requires \"event-driven\" in architecture.json communication (DEC-003)"] with input as with_service({"contracts": [{"path": "api/openapi.yaml", "kind": "openapi"}, {"path": "api/events.yaml", "kind": "asyncapi"}]})
}

test_messaging_adapter_requires_event_driven if {
	services.deny["services/orders: adapter.out.messaging requires \"event-driven\" in architecture.json communication (DEC-003)"] with input as with_service({"adapters": ["in.web", "out.messaging"]})
}

test_web_adapter_requires_request_response if {
	services.deny["services/orders: adapter.in.web requires \"request-response\" in architecture.json communication (DEC-003)"] with input as with_service({"architecture": {"communication": [], "data": ["crud"]}, "contracts": []})
}

test_persistence_adapter_requires_data_architecture if {
	services.deny["services/orders: adapter.out.persistence requires the owned data architecture (crud or event-sourcing) in architecture.json data (DEC-003)"] with input as with_service({"architecture": {"communication": ["request-response"], "data": []}})
}

test_client_only_service_needs_no_contract if {
	count(services.deny) == 0 with input as with_service({"architecture": {"communication": [], "data": []}, "contracts": [], "adapters": ["out.client"]})
}

test_event_driven_service_with_both_contracts_passes if {
	count(services.deny) == 0 with input as object.union(with_service({
		"architecture": {"communication": ["request-response", "event-driven"], "data": ["event-sourcing"], "patterns": ["distributed-transaction/event-sourcing"]},
		"contracts": [{"path": "api/openapi.yaml", "kind": "openapi"}, {"path": "api/events.yaml", "kind": "asyncapi"}],
		"adapters": ["in.web", "in.messaging", "out.messaging", "out.persistence"],
	}), {"patternCatalog": {"patterns": ["distributed-transaction/event-sourcing"], "relationships": []}})
}
