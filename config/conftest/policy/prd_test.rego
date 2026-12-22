package kbi.prd

import rego.v1

valid_prd := {
	"path": "docs/prd/PRD-001-order-cancellation.md",
	"filename": "PRD-001-order-cancellation.md",
	"h1": "PRD-001: Order Cancellation",
	"sections": [
		"Overview",
		"Problem Statement",
		"Goals",
		"Non-Goals",
		"Functional Requirements",
		"Non-Functional Requirements",
		"Acceptance Criteria",
		"Rollout and Metrics",
		"Open Questions",
	],
	"frontmatter": {
		"id": "PRD-001",
		"title": "Order Cancellation",
		"service": "orders",
		"status": "approved",
		"owner": "@team-orders",
		"reviewers": ["@eng-lead", "@security-lead"],
		"approvers": ["@product-lead"],
		"approved_at": "2026-12-16",
		"target_release": "1.2.0",
		"security_impact": true,
		"data_classification": "confidential",
		"capabilities": ["password-policy", "email-verification", "rate-limiting", "audit-logging"],
		"password_policy": {
			"min_length": 12,
			"max_length": 128,
			"allow_truncation": false,
			"encoders": ["argon2id"],
			"blocklist": "local-top-100k",
		},
		"rate_limit": {
			"requests_per_minute": 20,
			"key": "client-ip",
			"scope": "per-instance",
			"proxy_trust": "private-network",
		},
		"audit": {
			"storage": "database-and-ecs",
			"retention_days": 365,
			"store_rate_limited": false,
		},
		"external_side_effects": [
			{
				"name": "verification-email",
				"protocol": "smtp",
				"on_failure": "accept-202-with-resend",
			},
		],
		"state_machine": {
			"states": [
				{"name": "PENDING_VERIFICATION", "terminal": false},
				{"name": "ACTIVE", "terminal": true},
			],
			"transitions": [
				{"from": "PENDING_VERIFICATION", "event": "verify_valid_token", "to": "ACTIVE"},
				{"from": "PENDING_VERIFICATION", "event": "resend_verification", "to": "PENDING_VERIFICATION", "recovery": true},
			],
		},
		"contracts": ["services/orders/api/openapi.yaml"],
		"related_decisions": ["DEC-001"],
	},
	"functionalRequirements": [{"id": "FR-001", "text": "The system MUST cancel unpaid orders."}],
	"nonFunctionalRequirements": [{"id": "NFR-001", "text": "Cancellation latency p95 MUST be <= 200ms."}],
	"acceptanceCriteria": [{"id": "AC-001", "refs": ["FR-001", "NFR-001"], "text": "Unpaid order is cancelled."}],
	"duplicateIds": [],
	"placeholders": [],
	"rolloutSection": "Roll out behind orders.features.cancellation-enabled feature flag with instant rollback.",
	"featureFlags": ["orders.features.cancellation-enabled"],
	"metrics": ["kbi.orders.cancellations.total"],
	"openapi": {
		"statusCodes": ["202", "400", "422", "429"],
		"hasPasswordField": true,
		"passwordMinLength": 12,
		"passwordMaxLength": 128,
	},
	"unresolvedQuestions": [],
	"missingContracts": [],
}

valid_input := {
	"prds": [valid_prd],
	"existingDecisions": ["DEC-001"],
	"hasLogPlatform": false,
}

test_valid_prd_passes if {
	count(deny) == 0 with input as valid_input
}

test_duplicate_prd_id_denied if {
	second := object.union(valid_prd, {"path": "docs/prd/PRD-001-copy.md", "filename": "PRD-001-copy.md"})
	count(deny) > 0 with input as object.union(valid_input, {"prds": [valid_prd, second]})
}

test_uncovered_fr_denied if {
	prd := object.union(valid_prd, {
		"functionalRequirements": [
			{"id": "FR-001", "text": "Cancel unpaid orders."},
			{"id": "FR-002", "text": "Emit cancellation event."},
		],
	})
	some msg in deny with input as object.union(valid_input, {"prds": [prd]})
	contains(msg, "FR-002")
}

test_dangling_ac_ref_denied if {
	prd := object.union(valid_prd, {
		"acceptanceCriteria": [{"id": "AC-001", "refs": ["FR-001", "FR-999"], "text": "Broken ref."}],
	})
	some msg in deny with input as object.union(valid_input, {"prds": [prd]})
	contains(msg, "FR-999")
}

test_unmeasurable_nfr_denied if {
	prd := object.union(valid_prd, {
		"nonFunctionalRequirements": [{"id": "NFR-001", "text": "The endpoint at p95 MUST stay within bounds."}],
	})
	some msg in deny with input as object.union(valid_input, {"prds": [prd]})
	contains(msg, "measurable numeric target")
}

test_approved_without_security_reviewer_denied if {
	fm := object.union(valid_prd.frontmatter, {"reviewers": ["@eng-lead"]})
	prd := object.union(valid_prd, {"frontmatter": fm})
	some msg in deny with input as object.union(valid_input, {"prds": [prd]})
	contains(msg, "security reviewer")
}

test_approved_with_placeholder_denied if {
	prd := object.union(valid_prd, {"placeholders": ["TBD"]})
	some msg in deny with input as object.union(valid_input, {"prds": [prd]})
	contains(msg, "placeholders")
}

test_approved_with_open_question_denied if {
	prd := object.union(valid_prd, {"unresolvedQuestions": ["Which timezone?"]})
	some msg in deny with input as object.union(valid_input, {"prds": [prd]})
	contains(msg, "Open Questions")
}

test_missing_decision_denied if {
	some msg in deny with input as object.union(valid_input, {"existingDecisions": []})
	contains(msg, "DEC-001")
}

test_feature_flag_service_mismatch_denied if {
	prd := object.union(valid_prd, {"featureFlags": ["identity.features.cancellation-enabled"]})
	some msg in deny with input as object.union(valid_input, {"prds": [prd]})
	contains(msg, "matching service 'orders'")
}

test_metric_service_mismatch_denied if {
	prd := object.union(valid_prd, {"metrics": ["kbi.identity.cancellations.total"]})
	some msg in deny with input as object.union(valid_input, {"prds": [prd]})
	contains(msg, "matching service 'orders'")
}

test_bcrypt_over_72_without_truncation_denied if {
	fm := object.union(valid_prd.frontmatter, {
		"password_policy": {
			"min_length": 12,
			"max_length": 128,
			"allow_truncation": false,
			"encoders": ["argon2id", "bcrypt"],
			"blocklist": "local-top-100k",
		},
	})
	prd := object.union(valid_prd, {"frontmatter": fm})
	some msg in deny with input as object.union(valid_input, {"prds": [prd]})
	contains(msg, "BCrypt rejects passwords longer than 72 bytes")
}

test_openapi_password_length_mismatch_denied if {
	prd := object.union(valid_prd, {
		"openapi": object.union(valid_prd.openapi, {"passwordMaxLength": 64}),
	})
	some msg in deny with input as object.union(valid_input, {"prds": [prd]})
	contains(msg, "OpenAPI password maxLength (64) differs")
}

test_ecs_only_audit_without_log_platform_denied if {
	fm := object.union(valid_prd.frontmatter, {
		"audit": {"storage": "ecs-only", "retention_days": 365, "store_rate_limited": false},
	})
	prd := object.union(valid_prd, {"frontmatter": fm})
	some msg in deny with input as object.union(valid_input, {"prds": [prd]})
	contains(msg, "audit.storage='ecs-only'")
}

test_compensate_503_without_openapi_503_denied if {
	fm := object.union(valid_prd.frontmatter, {
		"external_side_effects": [{"name": "verification-email", "protocol": "smtp", "on_failure": "compensate-503"}],
	})
	prd := object.union(valid_prd, {"frontmatter": fm})
	some msg in deny with input as object.union(valid_input, {"prds": [prd]})
	contains(msg, "does not declare a 503 response")
}

test_dead_end_state_denied if {
	fm := object.union(valid_prd.frontmatter, {
		"state_machine": {
			"states": [
				{"name": "PENDING_VERIFICATION", "terminal": false},
				{"name": "EXPIRED", "terminal": false},
				{"name": "ACTIVE", "terminal": true},
			],
			"transitions": [
				{"from": "PENDING_VERIFICATION", "event": "verify_valid_token", "to": "ACTIVE"},
				{"from": "PENDING_VERIFICATION", "event": "token_expired", "to": "EXPIRED"},
				{"from": "PENDING_VERIFICATION", "event": "resend", "to": "PENDING_VERIFICATION", "recovery": true},
			],
		},
	})
	prd := object.union(valid_prd, {"frontmatter": fm})
	some msg in deny with input as object.union(valid_input, {"prds": [prd]})
	contains(msg, "non-terminal state 'EXPIRED'")
}

test_email_verification_without_recovery_or_followup_denied if {
	fm := object.union(valid_prd.frontmatter, {
		"state_machine": {
			"states": [
				{"name": "PENDING_VERIFICATION", "terminal": false},
				{"name": "ACTIVE", "terminal": true},
			],
			"transitions": [
				{"from": "PENDING_VERIFICATION", "event": "verify_valid_token", "to": "ACTIVE"},
			],
		},
	})
	prd := object.union(valid_prd, {"frontmatter": fm})
	some msg in deny with input as object.union(valid_input, {"prds": [prd]})
	contains(msg, "recovery/resend transition")
}

test_missing_rate_limit_when_429_declared_denied if {
	fm := object.remove(valid_prd.frontmatter, ["rate_limit"])
	prd := object.union(object.remove(valid_prd, ["frontmatter"]), {"frontmatter": fm})
	some msg in deny with input as object.union(valid_input, {"prds": [prd]})
	contains(msg, "frontmatter.rate_limit")
}
