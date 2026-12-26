#!/usr/bin/env python3
"""Verify scripts/check-api.sh and the compatibility gate (scripts/api-compatibility.py; DEC-002, DEC-003).

Spectral: a valid contract, Spectral's built-in rules and the repository's RFC 9457 rule failing.
Compatibility, with a base directory and with a Git base ref:
- no changes and compatible changes pass; a new document (a new major version) passes;
- an incompatible change fails, a removed or renamed contract fails, also when no contract remains;
- a missing Git base ref is an error, not an empty base.
AsyncAPI 3.0 (DEC-003): Spectral errors fail; @asyncapi/diff breaking changes (a channel address)
fail; descriptions and a new document version are compatible; changing a document from OpenAPI to AsyncAPI is breaking.
Payload schemas (DEC-011 Q2): narrowing what a received message accepts and widening what a sent
message produces fail, the opposite changes pass, and a changed pattern or an unknown keyword
fails in both directions.
Approvals use a temporary policy repository, so no real approval or decision is created:
a decided record with matching hashes passes and stays visible; pending, out-of-scope,
mismatched-hash or malformed approvals do not.
"""
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

REPO = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO / "scripts"))
spec = importlib.util.spec_from_file_location("api_compatibility", REPO / "scripts/api-compatibility.py")
gate = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gate)

VALID = """openapi: 3.0.3
info:
  title: Orders
  version: 1.0.0
  description: Order API.
  contact: {name: Orders team, email: orders@example.com}
servers: [{url: 'https://api.example.com'}]
tags: [{name: orders, description: Orders}]
paths:
  /orders/{id}:
    get:
      operationId: getOrder
      description: Returns one order.
      tags: [orders]
      parameters: [{name: id, in: path, required: true, schema: {type: string}}]
      responses:
        '200':
          description: The order.
          content: {application/json: {schema: {type: object}}}
        '404':
          description: No such order.
          content: {application/problem+json: {schema: {type: object}}}
"""
BREAKING = VALID.replace("/orders/{id}", "/order/{id}")
COMPATIBLE = VALID + """  /health:
    get:
      operationId: health
      description: Liveness.
      tags: [orders]
      responses:
        '200':
          description: Alive.
          content: {application/json: {schema: {type: object}}}
"""
DOCUMENT = "orders/api/openapi.yaml"
EVENTS = """asyncapi: 3.0.0
info:
  title: Orders events
  version: 1.0.0
  description: Order events.
channels:
  orderPlaced:
    address: orders.order-placed.v1
    messages:
      OrderPlaced: {$ref: '#/components/messages/OrderPlaced'}
operations:
  publishOrderPlaced:
    action: send
    description: Publishes placed orders.
    channel: {$ref: '#/channels/orderPlaced'}
    messages: [{$ref: '#/channels/orderPlaced/messages/OrderPlaced'}]
components:
  messages:
    OrderPlaced:
      name: com.kbi.orders.order-placed.v1
      contentType: application/json
      payload: {$ref: '#/components/schemas/Order'}
  schemas:
    Order:
      type: object
      required: [orderId]
      properties:
        orderId: {type: string}
        total: {type: number}
"""
GRAPH = """type Query { orders(limit: Int = 20): [Order!]! }
type Order { id: ID! total: Int city: String }
"""
RECEIVED = EVENTS.replace("action: send", "action: receive").replace("Publishes placed", "Receives placed")


def write(root, path, content):
    target = root / path
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(content, encoding="utf-8")


def check(root, expected_status, expected=(), base=None, ref=None):
    (root / "services").mkdir(parents=True, exist_ok=True)
    env = {**os.environ, "API_REPORT_DIR": str(root / "report")}
    env.pop("API_BASE_DIR", None)
    env.pop("API_BASE_REF", None)
    if base is not None:
        (root / base).mkdir(parents=True, exist_ok=True)
        env["API_BASE_DIR"] = str(root / base)
    if ref is not None:
        env["API_BASE_REF"] = ref
    result = subprocess.run([str(REPO / "scripts/check-api.sh"), str(root / "services")], text=True,
                            capture_output=True, env=env)
    output = result.stdout + result.stderr
    if result.returncode != expected_status:
        raise AssertionError(f"Expected {expected_status}, got {result.returncode}\n{output}")
    for text in expected:
        if text not in output:
            raise AssertionError(f"Missing '{text}' in:\n{output}")


def approval_cases(base):
    policy, services, report = base / "policy", base / "approval/services", base / "approval/report"
    write(services, DOCUMENT, BREAKING)
    report.mkdir(parents=True)
    base_contracts = {DOCUMENT: VALID.encode()}
    entry = {"document": DOCUMENT, "baseSha256": hashlib.sha256(VALID.encode()).hexdigest(),
             "sha256": hashlib.sha256(BREAKING.encode()).hexdigest(),
             "decision": "knowledge/decisions/DEC-999-test.md"}

    def run(entries, status="decided", scope=None, documents=(DOCUMENT,), expected=0, texts=()):
        write(policy, "config/spectral/breaking-changes.json", json.dumps(entries))
        block = json.dumps(scope if scope is not None else (entries[0] if entries else {}))
        write(policy, entry["decision"], f"# Test-only decision\n- Status: {status}\n```api-breaking-change\n{block}\n```\n")
        try:
            approved = gate.approvals(policy)
        except gate.GateError as error:
            actual, lines = 2, [str(error)]
        else:
            actual, lines = gate.compare(services.resolve(), report, [services / d for d in documents],
                                         base_contracts, approved)
        output = "\n".join(lines)
        if actual != expected or any(text not in output for text in texts):
            raise AssertionError(f"Expected {expected} with {texts}, got {actual}:\n{output}")

    run([], expected=1, texts=("BREAKING incompatible change",))
    run([entry], texts=("APPROVED knowledge/decisions/DEC-999-test.md incompatible change",))
    run([entry], status="pending", expected=2, texts=("not decided",))
    run([entry], scope={**entry, "document": "other/api/openapi.yaml"}, expected=2, texts=("scope is absent",))
    run([{**entry, "sha256": hashlib.sha256(b"other").hexdigest()}], expected=1, texts=("BREAKING", "UNUSED approval"))
    run([{**entry, "sha256": "not-a-hash"}], expected=2, texts=("SHA-256 hex",))
    run([{**entry, "sha256": None}], documents=(), texts=("APPROVED knowledge/decisions/DEC-999-test.md contract removed",))
    run([entry], documents=(), expected=1, texts=("BREAKING contract removed", "UNUSED approval"))


def git(root, *args):
    subprocess.run(["git", "-C", str(root), "-c", "user.name=test", "-c", "user.email=test@example.com", *args],
                   check=True, capture_output=True)


with tempfile.TemporaryDirectory(prefix="kbi api ") as temporary:
    base = Path(temporary)
    check(base / "empty", 0, ("SKIP:",), base="base")
    check(base / "noref", 2, ("Base ref origin/main not found",))

    valid = base / "valid"
    write(valid, "services/" + DOCUMENT, VALID)
    write(valid, "services/orders/api/notes.yaml", "title: not an OpenAPI document\n")
    write(valid, "base/" + DOCUMENT, VALID)
    check(valid, 0, ("api/openapi.yaml: no changes",), base="base")

    problem = base / "problem"
    write(problem, "services/" + DOCUMENT, VALID.replace("application/problem+json", "application/json"))
    check(problem, 1, ("kbi-problem-details",), base="base")

    # DEC-013 K11 Q10, Q11, Q13a: timestamps, pagination and idempotency declarations.
    collection = VALID.replace("""  /orders/{id}:""", """  /orders:
    get:
      operationId: listOrders
      description: Lists orders.
      tags: [orders]
      parameters:
        - {name: limit, in: query, schema: {type: integer, maximum: 100}}
        - {name: cursor, in: query, schema: {type: string}}
      responses:
        '200':
          description: A page of orders.
          content:
            application/json:
              schema:
                type: object
                properties:
                  items: {type: array, items: {type: object, properties: {placedAt: {type: string, format: date-time}}}}
    post:
      operationId: placeOrder
      description: Places an order.
      tags: [orders]
      x-idempotency: idempotency-key
      x-idempotency-reason: Clients retry on timeouts.
      parameters: [{name: Idempotency-Key, in: header, required: true, schema: {type: string}}]
      responses:
        '201':
          description: Placed.
          content: {application/json: {schema: {type: object}}}
  /orders/{id}:""")
    conventions = base / "conventions"
    write(conventions, "services/" + DOCUMENT, collection)
    check(conventions, 0, ("api/openapi.yaml: new (not in the base)",), base="base")
    violations = base / "violations"
    write(violations, "services/" + DOCUMENT, collection
          .replace("{type: string, format: date-time}", "{type: string}")
          .replace("        - {name: cursor, in: query, schema: {type: string}}\n", "")
          .replace("      x-idempotency: idempotency-key\n", ""))
    check(violations, 1, ("kbi-timestamp-format", "kbi-pagination", "`cursor`", "kbi-idempotency"), base="base")
    offset = base / "offset"
    write(offset, "services/" + DOCUMENT, collection
          .replace("        - {name: cursor, in: query, schema: {type: string}}\n", "")
          .replace("      operationId: listOrders\n", "      operationId: listOrders\n      x-pagination: offset\n")
          .replace("maximum: 100", "maximum: 500"))
    check(offset, 1, ("x-pagination-reason", "`offset` query parameter", "maximum of at most 100"), base="base")

    builtin = base / "builtin"
    write(builtin, "services/" + DOCUMENT, VALID.replace("operationId: getOrder\n", ""))
    write(builtin, "services/orders/api/second.yaml", VALID.replace("Orders", "Second"))
    check(builtin, 1, ("operation-operationId",), base="base")

    compatible = base / "compatible"
    write(compatible, "base/" + DOCUMENT, VALID)
    write(compatible, "services/" + DOCUMENT, COMPATIBLE)
    check(compatible, 0, ("api/openapi.yaml: compatible changes",), base="base")

    breaking = base / "breaking"
    write(breaking, "base/" + DOCUMENT, VALID)
    write(breaking, "services/" + DOCUMENT, BREAKING)
    write(breaking, "services/orders/api/new.yaml", VALID.replace("Orders", "New"))
    check(breaking, 1, ("api/openapi.yaml: BREAKING incompatible change", "api/new.yaml: new (not in the base)"),
          base="base")

    major = base / "major"
    write(major, "base/" + DOCUMENT, VALID)
    write(major, "services/" + DOCUMENT, VALID)
    write(major, "services/orders/api/openapi-v2.yaml", BREAKING.replace("version: 1.0.0", "version: 2.0.0"))
    check(major, 0, ("api/openapi-v2.yaml: new (not in the base)", "api/openapi.yaml: no changes"), base="base")

    renamed = base / "renamed"
    write(renamed, "base/" + DOCUMENT, VALID)
    write(renamed, "services/orders/api/openapi-v2.yaml", BREAKING)
    check(renamed, 1, ("api/openapi.yaml: BREAKING contract removed",), base="base")

    # A client that reads the field would miss it (PRD-024 AC-005).
    fields = base / "fields"
    with_fields = VALID.replace("content: {application/json: {schema: {type: object}}}",
                                "content: {application/json: {schema: {type: object, required: [id, city], "
                                "properties: {id: {type: string}, city: {type: string}}}}}")
    write(fields, "base/" + DOCUMENT, with_fields)
    write(fields, "services/" + DOCUMENT, with_fields.replace("[id, city]", "[id]").replace(", city: {type: string}", ""))
    check(fields, 1, ("api/openapi.yaml: BREAKING incompatible change",), base="base")

    graph = base / "graph"
    for service in ("orders", "billing", "shipping", "audit"):
        write(graph, f"base/{service}/api/schema.graphqls", GRAPH)
    write(graph, "services/orders/api/schema.graphqls", GRAPH.replace(" city: String", ""))
    write(graph, "services/billing/api/schema.graphqls", "# The same.\n" + GRAPH)
    write(graph, "services/shipping/api/schema.graphqls", GRAPH.replace("city: String", "city: String zip: String"))
    write(graph, "services/intake/api/schema.graphqls", GRAPH)
    check(graph, 1, ("orders/api/schema.graphqls: BREAKING incompatible change",
                     "billing/api/schema.graphqls: no changes", "shipping/api/schema.graphqls: compatible changes",
                     "intake/api/schema.graphqls: new", "audit/api/schema.graphqls: BREAKING contract removed"),
          base="base")

    removed = base / "removed"
    write(removed, "base/" + DOCUMENT, VALID)
    check(removed, 1, ("api/openapi.yaml: BREAKING contract removed",), base="base")

    events = base / "events"
    for service in ("orders", "billing", "shipping", "audit"):
        write(events, f"base/{service}/api/events.yaml", EVENTS)
    write(events, "services/orders/api/events.yaml", EVENTS)
    # A described channel and a new document version are compatible (the version is no contract).
    write(events, "services/billing/api/events.yaml",
          EVENTS.replace("  orderPlaced:\n    address:", "  orderPlaced:\n    description: Placed orders.\n    address:")
          .replace("version: 1.0.0", "version: 1.1.0"))
    write(events, "services/shipping/api/events.yaml",
          EVENTS + "        currency: {type: string}\n")
    write(events, "services/audit/api/events.yaml", EVENTS)
    write(events, "services/audit/api/events-v2.yaml",
          EVENTS.replace("orders.order-placed.v1", "orders.order-placed.v2"))
    write(events, "base/intake/api/events.yaml", RECEIVED)
    write(events, "services/intake/api/events.yaml", RECEIVED.replace("required: [orderId]", "required: []"))
    check(events, 0, ("orders/api/events.yaml: no changes", "billing/api/events.yaml: compatible changes",
                      "shipping/api/events.yaml: payload compatible", "properties/currency type added (send)",
                      "intake/api/events.yaml: payload compatible", "orderId no longer required (receive)",
                      "audit/api/events-v2.yaml: new (not in the base)"), base="base")

    # Payload schema changes, by direction (DEC-011 Q2).
    payload = base / "event-payload"
    changed = {
        "shipping": (EVENTS, EVENTS.replace("        total: {type: number}\n", "")),
        "intake": (RECEIVED, RECEIVED.replace("required: [orderId]", "required: [orderId, total]")),
        "returns": (RECEIVED, RECEIVED.replace("orderId: {type: string}", "orderId: {type: string, maxLength: 8}")),
        "billing": (EVENTS, EVENTS.replace("orderId: {type: string}", "orderId: {type: string, pattern: '^O'}")),
        "audit": (EVENTS, EVENTS.replace("total: {type: number}", "total: {type: number, multipleOf: 2}")),
    }
    for service, (before, after) in changed.items():
        write(payload, f"base/{service}/api/events.yaml", before)
        write(payload, f"services/{service}/api/events.yaml", after)
    check(payload, 1, ("shipping/api/events.yaml: payload BREAKING", "properties/total type removed (send)",
                       "intake/api/events.yaml: payload BREAKING", "properties/total now required (receive)",
                       "returns/api/events.yaml: payload BREAKING", "orderId maxLength none -> 8 (receive)",
                       "billing/api/events.yaml: payload BREAKING", "orderId pattern changed",
                       "audit/api/events.yaml: payload BREAKING", "total multipleOf changed"), base="base")

    event_breaking = base / "event-breaking"
    write(event_breaking, "base/orders/api/events.yaml", EVENTS)
    write(event_breaking, "services/orders/api/events.yaml", EVENTS.replace("orders.order-placed.v1", "orders.order-created.v1"))
    write(event_breaking, "base/billing/api/contract.yaml", VALID)
    write(event_breaking, "services/billing/api/contract.yaml", EVENTS)
    check(event_breaking, 1, ("orders/api/events.yaml: BREAKING incompatible change",
                              "billing/api/contract.yaml: BREAKING contract kind changed from openapi to asyncapi"),
          base="base")

    # Channel and event naming (STD-MSG-04, STD-MSG-05, DEC-010 Q4).
    event_naming = base / "event-naming"
    write(event_naming, "services/orders/api/events.yaml",
          EVENTS.replace("orders.order-placed.v1", "orders.placed")
          .replace("com.kbi.orders.order-placed.v1", "OrderPlaced"))
    check(event_naming, 1, ("kbi-channel-naming", "kbi-event-naming"), base="base")

    event_invalid = base / "event-invalid"
    write(event_invalid, "services/orders/api/events.yaml", EVENTS.replace("action: send", "action: publish"))
    check(event_invalid, 1, ("asyncapi-3-document-resolved",), base="base")

    repository = base / "repository"
    write(repository, "services/" + DOCUMENT, VALID)
    write(repository, "services/orders/target/api/openapi.yaml", VALID)
    git(repository, "init", "--quiet")
    git(repository, "add", ".")
    git(repository, "commit", "--quiet", "-m", "base")
    check(repository, 0, ("api/openapi.yaml: no changes",), ref="HEAD")
    write(repository, "services/" + DOCUMENT, BREAKING)
    check(repository, 1, ("api/openapi.yaml: BREAKING incompatible change",), ref="HEAD")
    check(repository, 2, ("Base ref missing-branch not found",), ref="missing-branch")

    approval_cases(base)

print("API checks passed: explicit skip, valid contract, RFC 9457 and Spectral rule failures, compatible and "
      "new-major-version changes passing, channel and event naming, incompatible changes and removed or renamed contracts failing (directory "
      "and Git base), a missing base ref rejected, exact decided approvals (visible, unused reported), and AsyncAPI "
      "validation, breaking changes, kind changes and payload changes classified by direction.")
