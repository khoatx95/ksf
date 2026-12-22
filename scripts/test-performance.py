#!/usr/bin/env python3
"""Verify scripts/check-performance.sh with network-free k6 scripts: explicit skip, thresholds
met, thresholds breached, and a script without thresholds rejected."""
import os
from pathlib import Path
import subprocess
import tempfile

REPO = Path(__file__).resolve().parents[1]
SCRIPT = """import {{ Trend }} from 'k6/metrics';
const latency = new Trend('simulated_latency', true);
export const options = {{ iterations: 5, vus: 1{thresholds} }};
export default function () {{ latency.add({value}); }}
"""


def write(root, name, value, thresholds=", thresholds: { simulated_latency: ['p(95)<100'] }"):
    path = root / "services/orders/performance" / name
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(SCRIPT.format(value=value, thresholds=thresholds), encoding="utf-8")


def check(root, expected_status, expected):
    result = subprocess.run([str(REPO / "scripts/check-performance.sh"), str(root / "services")], text=True,
                            capture_output=True, env={**os.environ, "PERFORMANCE_REPORT_DIR": str(root / "report")})
    if result.returncode != expected_status or expected not in result.stdout:
        raise AssertionError(f"Expected {expected_status} and '{expected}', got {result.returncode}\n"
                             f"{result.stdout}{result.stderr}")


with tempfile.TemporaryDirectory(prefix="kbi performance ") as temporary:
    base = Path(temporary)
    (base / "empty/services").mkdir(parents=True)
    check(base / "empty", 0, "SKIP:")
    write(base / "fast", "latency.js", 20)
    check(base / "fast", 0, "PASS orders/performance/latency.js")
    write(base / "slow", "latency.js", 250)
    check(base / "slow", 1, "FAIL orders/performance/latency.js: thresholds breached")
    write(base / "unchecked", "latency.js", 20, thresholds="")
    check(base / "unchecked", 2, "no k6 thresholds")

print("Performance checks passed: explicit skip, thresholds met, thresholds breached, and a script "
      "without thresholds rejected.")
