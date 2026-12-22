#!/usr/bin/env python3
"""Verify scripts/check-prd.py against the real repository, an empty fixture, and every failure mode:

- YAML frontmatter missing / JSON Schema violation (check-jsonschema)
- Conftest governance policies: duplicate PRD ID, H1 mismatch, section order, uncovered FR,
  dangling AC reference, unmeasurable NFR, security reviewer gate, placeholders, open questions
- DEC-014 capability & consistency policies: service flag/metric naming parity,
  BCrypt >72B contradiction, OpenAPI password length parity, audit retention feasibility,
  external side-effect 503 parity, state-machine dead-end & recovery checks, rate-limit scope
- Approved PRD immutability gate: modifying or deleting an approved PRD fails; promoting a draft
  or adding a new approved PRD passes; a hash-bound prd-amendment backed by a decided record passes
  only for that exact transition
- Markdown formatting (markdownlint-cli2)
- Prose precision: ambiguity words, weak modals, lowercase RFC 2119 modals, glossary terms (Vale)
- Spellchecking (cspell)
- Broken relative link (Lychee)
- Invalid Gherkin scenario (@cucumber/gherkin)
- Invalid Mermaid diagram (mermaid.parse)
- Invalid embedded OpenAPI contract (Spectral)
"""
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

REPO = Path(__file__).resolve().parents[1]
CHECK = REPO / "scripts/check-prd.py"
TEMPLATE = REPO / "docs/prd/TEMPLATE.md"


def run_check(root, *extra, env=None):
    merged_env = dict(os.environ)
    merged_env.pop("PRD_BASE_REF", None)
    merged_env.pop("PRD_BASE_DIR", None)
    if env:
        merged_env.update(env)
    result = subprocess.run([sys.executable, str(CHECK), "--root", str(root), *extra],
                            text=True, capture_output=True, env=merged_env)
    return result.returncode, result.stdout + result.stderr


def expect(condition, message):
    if not condition:
        raise AssertionError(message)


# 1. Real repository passes (including docs/prd/TEMPLATE.md).
code, out = run_check(REPO)
expect(code == 0, f"The real repository PRD check must pass:\n{out}")

VALID_OPENAPI = """openapi: 3.1.0
info:
  title: Orders API
  version: 1.0.0
  description: Order cancellation contract.
  contact:
    name: Orders Team
servers:
  - url: https://api.example.com/v1
tags:
  - name: orders
    description: Order lifecycle operations.
paths:
  /orders/{orderId}/cancel:
    post:
      operationId: cancelOrder
      tags:
        - orders
      summary: Cancel an unpaid order
      description: Cancels an unpaid order owned by the authenticated caller.
      x-idempotency: idempotency-key
      x-idempotency-reason: Retried cancellations must not emit duplicate cancellation side effects.
      parameters:
        - name: orderId
          in: path
          required: true
          description: Unique identifier of the order.
          schema:
            type: string
            format: uuid
        - name: Idempotency-Key
          in: header
          required: true
          description: Client-generated idempotency key.
          schema:
            type: string
            format: uuid
      responses:
        '200':
          description: Order cancelled
          content:
            application/json:
              schema:
                type: object
                properties:
                  cancelledAt:
                    type: string
                    format: date-time
        '403':
          description: Caller does not own the order
          content:
            application/problem+json:
              schema:
                type: object
"""

VALID_PRD = TEMPLATE.read_text(encoding="utf-8") \
    .replace("id: PRD-000", "id: PRD-001") \
    .replace("title: Template Feature Specification", "title: Order Cancellation Workflow") \
    .replace("# PRD-000: Template Feature Specification", "# PRD-001: Order Cancellation Workflow") \
    .replace("related_decisions:\n  - DEC-001", "contracts:\n  - services/orders/api/openapi.yaml\nrelated_decisions:\n  - DEC-001")

CAPABILITY_PRD = """---
id: PRD-002
title: User Registration Capability Fixture
service: demo
status: approved
owner: "@team-identity"
reviewers:
  - "@eng-lead"
  - "@security-lead"
approvers:
  - "@product-lead"
approved_at: "2026-12-17"
target_release: "1.0.0"
security_impact: true
data_classification: confidential
capabilities:
  - password-policy
  - email-verification
  - rate-limiting
  - audit-logging
password_policy:
  min_length: 12
  max_length: 128
  allow_truncation: false
  encoders:
    - argon2id
  blocklist: local-top-100k
rate_limit:
  requests_per_minute: 20
  key: client-ip
  scope: per-instance
  proxy_trust: private-network
audit:
  storage: database-and-ecs
  retention_days: 365
  store_rate_limited: false
external_side_effects:
  - name: verification-email
    protocol: smtp
    on_failure: accept-202-with-resend
state_machine:
  states:
    - name: PENDING_VERIFICATION
      terminal: false
    - name: ACTIVE
      terminal: true
  transitions:
    - from: PENDING_VERIFICATION
      event: verify_valid_token
      to: ACTIVE
    - from: PENDING_VERIFICATION
      event: resend_verification
      to: PENDING_VERIFICATION
      recovery: true
related_decisions:
  - DEC-001
---

# PRD-002: User Registration Capability Fixture

## Overview

Register a user with email and password.

## Problem Statement

Users need self-service registration with verifiable security controls.

## Goals

- Register accounts with verified email ownership.

## Non-Goals

- External federation.

## Functional Requirements

- **FR-001**: The service MUST hash passwords with Argon2id and require email verification.

## Non-Functional Requirements

- **NFR-001**: Registration latency at p95 MUST remain at or below 500ms.

## Acceptance Criteria

- **AC-001** (Refs: FR-001, NFR-001): Valid registration returns HTTP 202 within 500ms at p95.

```openapi
openapi: 3.1.0
info:
  title: Demo API
  version: 1.0.0
  description: Registration contract.
  contact:
    name: Demo Team
servers:
  - url: https://api.example.com
tags:
  - name: registrations
    description: Registration operations.
paths:
  /v1/users/registrations:
    post:
      operationId: registerUser
      tags:
        - registrations
      summary: Register a user
      description: Creates a pending user account.
      x-idempotency: idempotency-key
      x-idempotency-reason: Prevent duplicate accounts on retry.
      parameters:
        - name: Idempotency-Key
          in: header
          required: true
          description: Idempotency key.
          schema:
            type: string
            format: uuid
      requestBody:
        required: true
        content:
          application/json:
            schema:
              type: object
              required:
                - password
              properties:
                password:
                  type: string
                  format: password
                  minLength: 12
                  maxLength: 128
      responses:
        '202':
          description: Accepted
        '429':
          description: Rate limited
```

## Rollout and Metrics

Deploy behind `demo.features.registration-enabled` with feature-flag rollback and track
`kbi.demo.registrations.total`.

## Open Questions

None.
"""

with tempfile.TemporaryDirectory(prefix="kbi-prd-test-") as tmpdir:
    # 2. Empty repository passes cleanly.
    empty = Path(tmpdir) / "empty"
    empty.mkdir()
    code, out = run_check(empty)
    expect(code == 0 and "0 Markdown PRD files found" in out, f"Empty repo failed:\n{out}")

    # 3. Fixture repository with a valid PRD, decision record, and linked OpenAPI contract.
    fixture = Path(tmpdir) / "repo"
    (fixture / "knowledge/decisions").mkdir(parents=True)
    (fixture / "knowledge/decisions/README.md").write_text("# Decisions\n", encoding="utf-8")
    dec_path = fixture / "knowledge/decisions/DEC-001-placeholder.md"
    dec_path.write_text("# DEC-001: Placeholder\n\n## What\n\n- Status: decided\n", encoding="utf-8")
    (fixture / "services/orders/api").mkdir(parents=True)
    (fixture / "services/orders/api/openapi.yaml").write_text(VALID_OPENAPI, encoding="utf-8")
    (fixture / "docs/prd").mkdir(parents=True)
    prd_path = fixture / "docs/prd/PRD-001-order-cancellation.md"
    prd_path.write_text(VALID_PRD, encoding="utf-8")

    code, out = run_check(fixture)
    expect(code == 0, f"Compliant fixture PRD must pass:\n{out}")

    def case(label, target_path, mutate, expected_substring, env=None):
        original = target_path.read_text(encoding="utf-8")
        target_path.write_text(mutate(original), encoding="utf-8")
        try:
            rc, output = run_check(fixture, env=env)
        finally:
            target_path.write_text(original, encoding="utf-8")
        expect(rc == 1 and expected_substring in output,
               f"{label}: expected exit 1 containing {expected_substring!r}, got {rc}:\n{output}")

    # Frontmatter & schema checks.
    case("missing frontmatter", prd_path, lambda t: t.split("---\n", 2)[2], "missing YAML frontmatter")
    case("invalid frontmatter status", prd_path, lambda t: t.replace("status: approved", "status: shipped", 1),
         "Frontmatter schema violation")

    # Conftest governance, structure, traceability & lifecycle checks.
    dup_path = fixture / "docs/prd/PRD-001-duplicate.md"
    dup_path.write_text(VALID_PRD, encoding="utf-8")
    rc, output = run_check(fixture)
    dup_path.unlink()
    expect(rc == 1 and "Duplicate PRD id PRD-001" in output, f"duplicate PRD id:\n{output}")

    case("H1 mismatch", prd_path, lambda t: t.replace("# PRD-001: Order Cancellation Workflow", "# PRD-001: Wrong Heading", 1),
         "H1 heading must be")
    case("reordered sections", prd_path,
         lambda t: t.replace("## Goals", "## Swap").replace("## Non-Goals", "## Goals").replace("## Swap", "## Non-Goals"),
         "second-level sections must be")
    case("uncovered FR", prd_path,
         lambda t: t.replace("## Non-Functional Requirements",
                             "- **FR-003**: The service MUST emit a cancellation event.\n\n## Non-Functional Requirements"),
         "FR-003 is not referenced by any Acceptance Criterion")
    case("dangling AC ref", prd_path, lambda t: t.replace("Refs: FR-001", "Refs: FR-001, FR-999"),
         "references unknown requirement FR-999")
    case("unmeasurable NFR", prd_path,
         lambda t: t.replace("at or below 200ms under 250 requests per second", "within expected bounds"),
         "measurable numeric target")
    case("security reviewer gate", prd_path,
         lambda t: t.replace("security_impact: false", "security_impact: true").replace("  - \"@security-lead\"\n", ""),
         "requires a security reviewer")
    case("placeholder in approved PRD", prd_path,
         lambda t: t.replace("audit log completeness.", "audit log completeness and TBD alert thresholds."),
         "forbids unresolved placeholders")
    case("unresolved open question in approved PRD", prd_path,
         lambda t: t.replace("## Open Questions\n\nNone.", "## Open Questions\n\n- Which retention window applies?"),
         "forbids unresolved Open Questions")
    case("feature flag service mismatch", prd_path,
         lambda t: t.replace("orders.features.cancellation-enabled", "billing.features.cancellation-enabled"),
         "matching service 'orders'")
    case("metric service mismatch", prd_path,
         lambda t: t.replace("kbi.orders.cancellations.total", "kbi.billing.cancellations.total"),
         "matching service 'orders'")

    # DEC-014 capability & cross-consistency checks.
    cap_path = fixture / "docs/prd/PRD-002-capability.md"
    cap_path.write_text(CAPABILITY_PRD, encoding="utf-8")
    code, out = run_check(fixture)
    expect(code == 0, f"Compliant capability PRD must pass:\n{out}")

    case("BCrypt >72 bytes without truncation", cap_path,
         lambda t: t.replace("    - argon2id", "    - argon2id\n    - bcrypt"),
         "BCrypt rejects passwords longer than 72 bytes")
    case("OpenAPI password maxLength mismatch", cap_path,
         lambda t: t.replace("maxLength: 128", "maxLength: 64"),
         "OpenAPI password maxLength (64) differs")
    case("ecs-only audit without log platform", cap_path,
         lambda t: t.replace("storage: database-and-ecs", "storage: ecs-only"),
         "audit.storage='ecs-only'")
    case("compensate-503 without OpenAPI 503", cap_path,
         lambda t: t.replace("on_failure: accept-202-with-resend", "on_failure: compensate-503"),
         "does not declare a 503 response")
    case("dead-end non-terminal state", cap_path,
         lambda t: t.replace("    - name: ACTIVE\n      terminal: true",
                             "    - name: EXPIRED\n      terminal: false\n    - name: ACTIVE\n      terminal: true"),
         "non-terminal state 'EXPIRED'")
    case("missing recovery transition", cap_path,
         lambda t: t.replace("      recovery: true\n", ""),
         "recovery/resend transition")
    case("OpenAPI 429 without rate_limit", cap_path,
         lambda t: t.replace(
             "rate_limit:\n  requests_per_minute: 20\n  key: client-ip\n  scope: per-instance\n  proxy_trust: private-network\n",
             ""),
         "frontmatter.rate_limit")
    cap_path.unlink()

    # Approved PRD immutability gate (via PRD_BASE_DIR).
    base_dir = Path(tmpdir) / "base"
    (base_dir / "docs/prd").mkdir(parents=True)
    shutil.copy(prd_path, base_dir / "docs/prd" / prd_path.name)
    base_env = {"PRD_BASE_DIR": str(base_dir)}

    code, out = run_check(fixture, env=base_env)
    expect(code == 0, f"Unchanged approved PRD must pass immutability gate:\n{out}")

    # Modifying an approved PRD fails.
    case("modified approved PRD", prd_path,
         lambda t: t.replace("Track `kbi.orders.cancellations.total`", "Monitor `kbi.orders.cancellations.total`"),
         "approved PRD is immutable and cannot be modified", env=base_env)

    # Deleting an approved PRD fails.
    backup_prd = prd_path.read_text(encoding="utf-8")
    prd_path.unlink()
    rc, output = run_check(fixture, env=base_env)
    prd_path.write_text(backup_prd, encoding="utf-8")
    expect(rc == 1 and "approved PRD is immutable and cannot be deleted or renamed" in output,
           f"deleted approved PRD must fail:\n{output}")

    # Promoting a draft PRD to approved passes.
    draft_base = base_dir / "docs/prd/PRD-003-draft.md"
    draft_base.write_text(CAPABILITY_PRD.replace("PRD-002", "PRD-003").replace("status: approved", "status: draft"),
                          encoding="utf-8")
    draft_cur = fixture / "docs/prd/PRD-003-draft.md"
    draft_cur.write_text(CAPABILITY_PRD.replace("PRD-002", "PRD-003"), encoding="utf-8")
    rc, output = run_check(fixture, env=base_env)
    expect(rc == 0, f"Promoting draft PRD to approved must pass:\n{output}")
    draft_base.unlink()
    draft_cur.unlink()

    # Hash-bound amendment backed by a decided record passes ONLY for the exact transition.
    amended_text = backup_prd.replace("Track `kbi.orders.cancellations.total`", "Monitor `kbi.orders.cancellations.total`")
    amendment = {
        "document": "docs/prd/PRD-001-order-cancellation.md",
        "baseSha256": hashlib.sha256(backup_prd.encode("utf-8")).hexdigest(),
        "sha256": hashlib.sha256(amended_text.encode("utf-8")).hexdigest(),
        "decision": "knowledge/decisions/DEC-001-placeholder.md",
    }
    (fixture / "config/prd").mkdir(parents=True)
    (fixture / "config/prd/amendments.json").write_text(json.dumps([amendment], indent=2) + "\n", encoding="utf-8")
    orig_dec = dec_path.read_text(encoding="utf-8")
    dec_path.write_text(orig_dec + "\n```prd-amendment\n" + json.dumps(amendment, indent=2) + "\n```\n", encoding="utf-8")
    prd_path.write_text(amended_text, encoding="utf-8")
    rc, output = run_check(fixture, env=base_env)
    expect(rc == 0, f"Authorized hash-bound prd-amendment must pass:\n{output}")

    # Any extra byte change breaks the hash-bound amendment.
    prd_path.write_text(amended_text + "\n", encoding="utf-8")
    rc, output = run_check(fixture, env=base_env)
    expect(rc == 1 and "approved PRD is immutable and cannot be modified" in output,
           f"Extra byte change after hash-bound amendment must fail:\n{output}")

    # Clean up amendment fixture.
    prd_path.write_text(backup_prd, encoding="utf-8")
    dec_path.write_text(orig_dec, encoding="utf-8")
    (fixture / "config/prd/amendments.json").unlink()

    # Markdown formatting (markdownlint-cli2).
    case("markdownlint heading jump", prd_path,
         lambda t: t.replace("## Overview\n", "## Overview\n\n#### Skipped Level\n"),
         "markdownlint-cli2 violations")

    # Prose quality (Vale).
    case("Vale ambiguity word", prd_path,
         lambda t: t.replace("an audit entry is persisted.", "an audit entry is persisted in a fast way."),
         "PRD.Ambiguity")
    case("Vale weak modal", prd_path,
         lambda t: t.replace("and record an audit entry.", "and might record an audit entry."),
         "PRD.WeakModals")
    case("Vale lowercase RFC 2119", prd_path,
         lambda t: t.replace("The service MUST validate", "The service must validate"),
         "PRD.RFC2119")
    case("Vale glossary drift", prd_path,
         lambda t: t.replace("against the caller identity", "against the end-user identity"),
         "PRD.Glossary")

    # Spellcheck (cspell).
    case("cspell misspelling", prd_path,
         lambda t: t.replace("cancellation request", "cancelaation request"),
         "cspell spelling violations")

    # Link check (Lychee).
    case("Lychee broken relative link", prd_path,
         lambda t: t.replace("../../knowledge/decisions/README.md", "../../knowledge/decisions/NO-SUCH-FILE.md"),
         "Lychee link violations")

    # Embedded Gherkin & Mermaid checks.
    case("invalid Gherkin block", prd_path,
         lambda t: t.replace("Feature: Order cancellation", "NotAKeyword: broken"),
         "gherkin block #1")
    case("invalid Mermaid block", prd_path,
         lambda t: t.replace("flowchart LR\n  User[\"User\"] --> API[\"Order API\"]",
                             "flowchart LR\n  User --> --> BROKEN [[["),
         "mermaid block #1")

    # Embedded OpenAPI Spectral check.
    case("invalid embedded OpenAPI block", prd_path,
         lambda t: t + "\n```openapi\nopenapi: 3.1.0\ninfo:\n  title: Broken\npaths: {}\n```\n",
         "Spectral contract violations")

print("PRD verification self-tests passed: repository, empty fixture, compliant fixture, frontmatter schema, "
      "Conftest governance/traceability/lifecycle/security/capability policies, approved PRD immutability & "
      "hash-bound amendments, markdownlint-cli2, Vale (ambiguity, weak modals, RFC 2119, glossary), cspell, "
      "Lychee, Gherkin, Mermaid, and Spectral.")
