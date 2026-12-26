#!/usr/bin/env python3
"""Self-test of scripts/check-slo.py: the repository's SLOs pass; a missing specification, rules
edited by hand, an invalid specification and an alert test that no longer holds fail."""
import importlib.util
from pathlib import Path
import sys
import tempfile

REPO = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("check_slo", REPO / "scripts/check-slo.py")
check = importlib.util.module_from_spec(spec)
spec.loader.exec_module(check)

failures = []


def expect(condition, message):
    if not condition:
        failures.append(message)


# A fixture service's SLO: availability over 30 days, and a test that a fast burn pages and opens a ticket.
SLO = """version: "prometheus/v1"
service: "orders"
labels:
  owner: "kbi"
slos:
  - name: "requests-availability"
    objective: 99.5
    description: "99.5% of API requests are answered without a server error (5xx)."
    sli:
      events:
        error_query: (sum(rate(http_server_requests_seconds_count{job="kbi/orders",status=~"5.."}[{{.window}}])) or vector(0))
        total_query: sum(rate(http_server_requests_seconds_count{job="kbi/orders"}[{{.window}}]))
    alerting:
      name: OrdersHighErrorRate
      labels:
        category: "availability"
      annotations:
        summary: "Orders answers too many requests with a server error."
      page_alert:
        labels:
          severity: "page"
      ticket_alert:
        labels:
          severity: "ticket"
"""
ALERT = """          - exp_labels:
              alertname: OrdersHighErrorRate
              owner: kbi
              sloth_id: orders-requests-availability
              sloth_service: orders
              sloth_slo: requests-availability
              category: availability
              severity: {severity}
              sloth_severity: {severity}
            exp_annotations:
              summary: "Orders answers too many requests with a server error."
              title: "({severity}) orders requests-availability SLO error budget burn rate is too fast."
"""
TESTS = """rule_files:
  - slo-rules.yaml
evaluation_interval: 1m
tests:
  - interval: 1m
    input_series:
      - series: 'http_server_requests_seconds_count{job="kbi/orders",status="200"}'
        values: '0+540x300'
      - series: 'http_server_requests_seconds_count{job="kbi/orders",status="500"}'
        values: '0+60x300'
    alert_rule_test:
      - eval_time: 80m
        alertname: OrdersHighErrorRate
        exp_alerts:
""" + ALERT.format(severity="page") + ALERT.format(severity="ticket")

ALERTS = """groups:
  - name: orders-queue
    rules:
      - alert: OrdersWait
        expr: orders_waiting > 5
"""
ALERT_TESTS = """rule_files:
  - alert-rules.yaml
tests:
  - input_series:
      - series: orders_waiting
        values: '9 9'
    alert_rule_test:
      - eval_time: 1m
        alertname: OrdersWait
        exp_alerts:
          - exp_labels:
              alertname: OrdersWait
"""

expect(check.main(["check-slo.py"]) == 0, "the repository's SLOs pass")

with tempfile.TemporaryDirectory() as directory:
    root = Path(directory)
    service = root / "services" / "orders"
    service.mkdir(parents=True)
    (service / "pom.xml").write_text("<project/>", encoding="utf-8")
    (service / "slo.yaml").write_text(SLO, encoding="utf-8")
    (service / "slo-tests.yaml").write_text(TESTS, encoding="utf-8")
    (root / "services" / "notes").mkdir()  # no Maven build: not an application
    expect(check.main(["check-slo.py", "--generate", str(root)]) == 0, "generated rules pass their alert tests")
    expect(check.main(["check-slo.py", str(root)]) == 0, "a service's SLOs with their generated rules pass")

    (service / "alert-rules.yaml").write_text(ALERTS, encoding="utf-8")
    expect(check.main(["check-slo.py", str(root)]) == 1, "alerts of a service without tests fail")
    (service / "alert-tests.yaml").write_text(ALERT_TESTS, encoding="utf-8")
    expect(check.main(["check-slo.py", str(root)]) == 0, "alerts of a service with their tests pass")
    (service / "alert-rules.yaml").write_text(ALERTS.replace("> 5", "> 50"), encoding="utf-8")
    expect(check.main(["check-slo.py", str(root)]) == 1, "alerts of a service whose tests fail do not pass")
    (service / "alert-rules.yaml").unlink()
    (service / "alert-tests.yaml").unlink()

    rules = (service / "slo-rules.yaml").read_text(encoding="utf-8")
    (service / "slo-rules.yaml").write_text(rules.replace("14.4 * 0.005", "100 * 0.005"), encoding="utf-8")
    expect(check.main(["check-slo.py", str(root)]) == 1, "rules edited by hand fail")

    original = (service / "slo.yaml").read_text(encoding="utf-8")
    (service / "slo.yaml").write_text(original.replace("objective: 99.5", "objective: 90"), encoding="utf-8")
    expect(check.main(["check-slo.py", "--generate", str(root)]) == 1,
           "a changed objective regenerates its rules, whose alert tests then fail")
    expect("(1 * 0.1)" in (service / "slo-rules.yaml").read_text(encoding="utf-8"), "--generate rewrites the rules")

    (service / "slo.yaml").write_text(original.replace('version: "prometheus/v1"', 'version: "prometheus/v9"'),
                                      encoding="utf-8")
    expect(check.main(["check-slo.py", str(root)]) == 1, "an invalid specification fails")

    (service / "slo.yaml").unlink()
    expect(check.main(["check-slo.py", str(root)]) == 1, "a service without slo.yaml fails")

for failure in failures:
    print(f"FAIL {failure}")
if failures:
    sys.exit(1)
print("SLO checks passed: the repository's SLOs; rules edited by hand, a changed objective whose alert tests "
      "fail, an invalid specification, a missing specification and alerts without passing tests fail.")
