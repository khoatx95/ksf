# Governance, structure, traceability, capability, and lifecycle policies for Markdown PRDs
# (scripts/check-prd.py builds the inventory JSON and runs Conftest in namespace kbi.prd).
package kbi.prd

import rego.v1

required_sections := [
	"Overview",
	"Problem Statement",
	"Goals",
	"Non-Goals",
	"Functional Requirements",
	"Non-Functional Requirements",
	"Acceptance Criteria",
	"Rollout and Metrics",
	"Open Questions",
]

# Unique PRD ID across the repository.
deny contains message if {
	some i, j
	i < j
	input.prds[i].frontmatter.id == input.prds[j].frontmatter.id
	message := sprintf("Duplicate PRD id %s in %s and %s", [
		input.prds[i].frontmatter.id,
		input.prds[i].path,
		input.prds[j].path,
	])
}

# PRD-NNN filenames must match the frontmatter id.
deny contains message if {
	some prd in input.prds
	startswith(prd.filename, "PRD-")
	expected_prefix := sprintf("%s", [prd.frontmatter.id])
	not startswith(prd.filename, sprintf("%s-", [expected_prefix]))
	prd.filename != sprintf("%s.md", [expected_prefix])
	message := sprintf("%s: filename must start with %s- (or be %s.md) to match frontmatter id", [
		prd.path,
		expected_prefix,
		expected_prefix,
	])
}

# H1 heading must match '# <id>: <title>'.
deny contains message if {
	some prd in input.prds
	expected := sprintf("%s: %s", [prd.frontmatter.id, prd.frontmatter.title])
	prd.h1 != expected
	message := sprintf("%s: H1 heading must be '# %s'; found '%s'", [prd.path, expected, prd.h1])
}

# Required second-level sections in exact canonical order.
deny contains message if {
	some prd in input.prds
	prd.sections != required_sections
	message := sprintf("%s: second-level sections must be %s in order; found %s", [
		prd.path,
		concat(", ", required_sections),
		concat(", ", prd.sections),
	])
}

# Every PRD must define at least one functional requirement and one acceptance criterion.
deny contains message if {
	some prd in input.prds
	count(prd.functionalRequirements) == 0
	message := sprintf("%s: Functional Requirements must define at least one FR-### requirement", [prd.path])
}

deny contains message if {
	some prd in input.prds
	count(prd.acceptanceCriteria) == 0
	message := sprintf("%s: Acceptance Criteria must define at least one AC-### criterion", [prd.path])
}

# No duplicate FR, NFR, or AC IDs within a PRD.
deny contains message if {
	some prd in input.prds
	some dup in prd.duplicateIds
	message := sprintf("%s: duplicate requirement or criterion identifier %s", [prd.path, dup])
}

# Every FR-### must be covered by at least one AC-###.
covered_refs(prd) := {ref |
	some ac in prd.acceptanceCriteria
	some ref in ac.refs
}

deny contains message if {
	some prd in input.prds
	covered := covered_refs(prd)
	some fr in prd.functionalRequirements
	not fr.id in covered
	message := sprintf("%s: %s is not referenced by any Acceptance Criterion (AC-###)", [prd.path, fr.id])
}

# Every AC-### must reference at least one FR-### or NFR-###, and every reference must exist.
defined_reqs(prd) := {r.id | some r in prd.functionalRequirements} | {r.id | some r in prd.nonFunctionalRequirements}

deny contains message if {
	some prd in input.prds
	some ac in prd.acceptanceCriteria
	count(ac.refs) == 0
	message := sprintf("%s: %s must reference at least one FR-### or NFR-### requirement", [prd.path, ac.id])
}

deny contains message if {
	some prd in input.prds
	defined := defined_reqs(prd)
	some ac in prd.acceptanceCriteria
	some ref in ac.refs
	not ref in defined
	message := sprintf("%s: %s references unknown requirement %s", [prd.path, ac.id, ref])
}

# Every NFR-### must include a measurable numeric threshold or quantity (ignoring tokens like p95 alone).
deny contains message if {
	some prd in input.prds
	some nfr in prd.nonFunctionalRequirements
	not regex.match(`(?:^|[^a-zA-Z0-9])[0-9]`, nfr.text)
	message := sprintf("%s: %s must include a measurable numeric target (e.g., latency, percentage, count)", [prd.path, nfr.id])
}

# Lifecycle gates for in-review and approved PRDs.
is_gated(status) if {
	status in {"in-review", "approved"}
}

deny contains message if {
	some prd in input.prds
	is_gated(prd.frontmatter.status)
	count(object.get(prd.frontmatter, "reviewers", [])) == 0
	message := sprintf("%s: status '%s' requires at least one reviewer in frontmatter.reviewers", [
		prd.path,
		prd.frontmatter.status,
	])
}

deny contains message if {
	some prd in input.prds
	is_gated(prd.frontmatter.status)
	not object.get(prd.frontmatter, "target_release", "") != ""
	message := sprintf("%s: status '%s' requires frontmatter.target_release", [
		prd.path,
		prd.frontmatter.status,
	])
}

deny contains message if {
	some prd in input.prds
	is_gated(prd.frontmatter.status)
	count(prd.placeholders) > 0
	message := sprintf("%s: status '%s' forbids unresolved placeholders (%s)", [
		prd.path,
		prd.frontmatter.status,
		concat(", ", prd.placeholders),
	])
}

deny contains message if {
	some prd in input.prds
	is_gated(prd.frontmatter.status)
	not regex.match(`(?i)\b(rollback|roll back|feature flag|canary|kill switch)\b`, prd.rolloutSection)
	message := sprintf("%s: status '%s' requires Rollout and Metrics to document a rollback, canary, or feature-flag safeguard", [
		prd.path,
		prd.frontmatter.status,
	])
}

# Approved PRDs require approvers, approved_at, and zero open questions.
deny contains message if {
	some prd in input.prds
	prd.frontmatter.status == "approved"
	count(object.get(prd.frontmatter, "approvers", [])) == 0
	message := sprintf("%s: status 'approved' requires at least one approver in frontmatter.approvers", [prd.path])
}

deny contains message if {
	some prd in input.prds
	prd.frontmatter.status == "approved"
	not object.get(prd.frontmatter, "approved_at", "") != ""
	message := sprintf("%s: status 'approved' requires frontmatter.approved_at", [prd.path])
}

deny contains message if {
	some prd in input.prds
	prd.frontmatter.status == "approved"
	count(prd.unresolvedQuestions) > 0
	message := sprintf("%s: status 'approved' forbids unresolved Open Questions (%d remaining)", [
		prd.path,
		count(prd.unresolvedQuestions),
	])
}

# Security / sensitive-data review gate.
needs_security_review(fm) if {
	fm.security_impact == true
}

needs_security_review(fm) if {
	fm.data_classification in {"confidential", "restricted"}
}

has_security_reviewer(reviewers) if {
	some r in reviewers
	regex.match(`(?i)(security|appsec|secops|infosec)`, r)
}

deny contains message if {
	some prd in input.prds
	is_gated(prd.frontmatter.status)
	needs_security_review(prd.frontmatter)
	not has_security_reviewer(object.get(prd.frontmatter, "reviewers", []))
	message := sprintf("%s: security_impact or %s data requires a security reviewer in frontmatter.reviewers", [
		prd.path,
		prd.frontmatter.data_classification,
	])
}

# Related decisions and contract paths must exist in the repository.
deny contains message if {
	some prd in input.prds
	some dec in object.get(prd.frontmatter, "related_decisions", [])
	not dec in input.existingDecisions
	message := sprintf("%s: related decision %s does not exist under knowledge/decisions/", [prd.path, dec])
}

deny contains message if {
	some prd in input.prds
	some missing in prd.missingContracts
	message := sprintf("%s: linked contract %s does not exist in the repository", [prd.path, missing])
}

# --- DEC-014 capability & cross-consistency rules ---

has_capability(prd, cap) if {
	some c in object.get(prd.frontmatter, "capabilities", [])
	c == cap
}

# 1. Service naming parity (DEC-013 K11 Q13d, K26 Q3): feature flags and kbi.* metrics
# in Rollout and Metrics, plus linked service contracts, must match frontmatter.service.
deny contains message if {
	some prd in input.prds
	service := prd.frontmatter.service
	some flag in object.get(prd, "featureFlags", [])
	not startswith(flag, sprintf("%s.features.", [service]))
	message := sprintf("%s: feature flag '%s' must use '<service>.features.*' prefix matching service '%s' (DEC-013 K11 Q13d)", [
		prd.path,
		flag,
		service,
	])
}

deny contains message if {
	some prd in input.prds
	service := prd.frontmatter.service
	some metric in object.get(prd, "metrics", [])
	not startswith(metric, sprintf("kbi.%s.", [service]))
	message := sprintf("%s: metric '%s' must use 'kbi.<service>.*' prefix matching service '%s' (DEC-013 K26 Q3)", [
		prd.path,
		metric,
		service,
	])
}

deny contains message if {
	some prd in input.prds
	service := prd.frontmatter.service
	some contract in object.get(prd.frontmatter, "contracts", [])
	startswith(contract, "services/")
	parts := split(contract, "/")
	count(parts) >= 2
	parts[1] != service
	message := sprintf("%s: linked contract '%s' belongs to service '%s', not frontmatter.service '%s'", [
		prd.path,
		contract,
		parts[1],
		service,
	])
}

# 2. Password policy & OpenAPI parity (BCrypt 72-byte limit vs max_length without truncation).
needs_password_policy(prd) if {
	has_capability(prd, "password-policy")
}

needs_password_policy(prd) if {
	object.get(object.get(prd, "openapi", {}), "hasPasswordField", false) == true
}

deny contains message if {
	some prd in input.prds
	is_gated(prd.frontmatter.status)
	needs_password_policy(prd)
	not prd.frontmatter.password_policy
	message := sprintf("%s: password-policy capability or OpenAPI password field requires frontmatter.password_policy", [prd.path])
}

deny contains message if {
	some prd in input.prds
	policy := prd.frontmatter.password_policy
	policy.max_length > 72
	policy.allow_truncation == false
	"bcrypt" in policy.encoders
	message := sprintf("%s: password_policy allows bcrypt with max_length=%d and allow_truncation=false, but BCrypt rejects passwords longer than 72 bytes; use argon2id", [
		prd.path,
		policy.max_length,
	])
}

deny contains message if {
	some prd in input.prds
	policy := prd.frontmatter.password_policy
	oa := object.get(prd, "openapi", {})
	oa.passwordMinLength != null
	oa.passwordMinLength != policy.min_length
	message := sprintf("%s: OpenAPI password minLength (%d) differs from frontmatter.password_policy.min_length (%d)", [
		prd.path,
		oa.passwordMinLength,
		policy.min_length,
	])
}

deny contains message if {
	some prd in input.prds
	policy := prd.frontmatter.password_policy
	oa := object.get(prd, "openapi", {})
	oa.passwordMaxLength != null
	oa.passwordMaxLength != policy.max_length
	message := sprintf("%s: OpenAPI password maxLength (%d) differs from frontmatter.password_policy.max_length (%d)", [
		prd.path,
		oa.passwordMaxLength,
		policy.max_length,
	])
}

# 3. Audit retention feasibility: ecs-only cannot guarantee retention_days > 0 when no
# log retention platform exists in deploy/local/compose.yaml.
deny contains message if {
	some prd in input.prds
	is_gated(prd.frontmatter.status)
	has_capability(prd, "audit-logging")
	not prd.frontmatter.audit
	message := sprintf("%s: audit-logging capability requires frontmatter.audit (storage, retention_days, store_rate_limited)", [prd.path])
}

deny contains message if {
	some prd in input.prds
	audit := prd.frontmatter.audit
	audit.storage == "ecs-only"
	audit.retention_days > 0
	not object.get(input, "hasLogPlatform", false)
	message := sprintf("%s: audit.storage='ecs-only' cannot satisfy retention_days=%d without a log platform in deploy/local/compose.yaml; use database-and-ecs or log-platform", [
		prd.path,
		audit.retention_days,
	])
}

# 4. External side-effect failure handling & state-machine completeness.
has_smtp_effect(prd) if {
	some effect in object.get(prd.frontmatter, "external_side_effects", [])
	effect.protocol == "smtp"
}

deny contains message if {
	some prd in input.prds
	is_gated(prd.frontmatter.status)
	has_capability(prd, "email-verification")
	not has_smtp_effect(prd)
	message := sprintf("%s: email-verification capability requires an smtp entry in frontmatter.external_side_effects with explicit on_failure handling", [prd.path])
}

deny contains message if {
	some prd in input.prds
	some effect in object.get(prd.frontmatter, "external_side_effects", [])
	effect.on_failure == "compensate-503"
	oa := object.get(prd, "openapi", {})
	count(object.get(oa, "statusCodes", [])) > 0
	not "503" in oa.statusCodes
	message := sprintf("%s: external_side_effects '%s' declares on_failure='compensate-503' but OpenAPI does not declare a 503 response", [
		prd.path,
		effect.name,
	])
}

deny contains message if {
	some prd in input.prds
	some effect in object.get(prd.frontmatter, "external_side_effects", [])
	effect.on_failure == "accept-202-with-followup"
	not object.get(effect, "followup", "") != ""
	message := sprintf("%s: external_side_effects '%s' with on_failure='accept-202-with-followup' must name a tracked followup", [
		prd.path,
		effect.name,
	])
}

deny contains message if {
	some prd in input.prds
	is_gated(prd.frontmatter.status)
	has_capability(prd, "email-verification")
	not prd.frontmatter.state_machine
	message := sprintf("%s: email-verification capability requires frontmatter.state_machine", [prd.path])
}

state_names(sm) := {s.name | some s in sm.states}

deny contains message if {
	some prd in input.prds
	sm := prd.frontmatter.state_machine
	names := state_names(sm)
	some tr in sm.transitions
	not tr.from in names
	message := sprintf("%s: state_machine transition references unknown 'from' state '%s'", [prd.path, tr.from])
}

deny contains message if {
	some prd in input.prds
	sm := prd.frontmatter.state_machine
	names := state_names(sm)
	some tr in sm.transitions
	not tr.to in names
	message := sprintf("%s: state_machine transition references unknown 'to' state '%s'", [prd.path, tr.to])
}

has_outgoing(sm, state_name) if {
	some tr in sm.transitions
	tr.from == state_name
}

deny contains message if {
	some prd in input.prds
	sm := prd.frontmatter.state_machine
	some st in sm.states
	st.terminal == false
	not has_outgoing(sm, st.name)
	message := sprintf("%s: non-terminal state '%s' in state_machine has no outgoing transition (dead-end state)", [prd.path, st.name])
}

has_recovery_transition(sm) if {
	some tr in sm.transitions
	tr.recovery == true
}

has_followup_smtp(prd) if {
	some effect in object.get(prd.frontmatter, "external_side_effects", [])
	effect.protocol == "smtp"
	effect.on_failure == "accept-202-with-followup"
	object.get(effect, "followup", "") != ""
}

deny contains message if {
	some prd in input.prds
	is_gated(prd.frontmatter.status)
	has_capability(prd, "email-verification")
	sm := prd.frontmatter.state_machine
	not has_recovery_transition(sm)
	not has_followup_smtp(prd)
	message := sprintf("%s: email-verification state_machine must declare a recovery/resend transition (recovery: true) or record a tracked accept-202-with-followup on smtp side effects", [prd.path])
}

# 5. Rate-limit scope & proxy trust.
needs_rate_limit(prd) if {
	has_capability(prd, "rate-limiting")
}

needs_rate_limit(prd) if {
	"429" in object.get(object.get(prd, "openapi", {}), "statusCodes", [])
}

deny contains message if {
	some prd in input.prds
	is_gated(prd.frontmatter.status)
	needs_rate_limit(prd)
	not prd.frontmatter.rate_limit
	message := sprintf("%s: rate-limiting capability or OpenAPI 429 response requires frontmatter.rate_limit (requests_per_minute, key, scope, proxy_trust)", [prd.path])
}
