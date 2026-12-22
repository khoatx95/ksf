#!/usr/bin/env python3
"""Self-test of scripts/check-c4.py: a complete, valid model passes; a missing service, a broken
relationship and a missing workspace fail. Needs Docker, as the check does."""
import importlib.util
from pathlib import Path
import shutil
import sys
import tempfile

REPO = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("check_c4", REPO / "scripts/check-c4.py")
check = importlib.util.module_from_spec(spec)
spec.loader.exec_module(check)

failures = []


def expect(condition, message):
    if not condition:
        failures.append(message)


REPOSITORY_DSL = (REPO / check.WORKSPACE).read_text(encoding="utf-8")
expect({"kafka", "registry"} <= check.containers(REPOSITORY_DSL), "the workspace declares the shared infrastructure")
# The repository's model with a fixture service, its database and their relationships.
DSL = REPOSITORY_DSL.replace(
    "            kafka = container",
    '            orders = container "Orders" "A fixture service." "Java 21, Spring Boot" "Service"\n'
    '            ordersDb = container "Orders database" "Its data." "PostgreSQL 17" "Database"\n'
    "            kafka = container", 1).replace(
    "        developer -> registry",
    '        orders -> ordersDb "Reads and writes" "JDBC"\n        orders -> kafka "Publishes events" "Kafka"\n'
    "        developer -> registry", 1)
expect({"orders", "ordersDb"} <= check.containers(DSL), "the fixture service is a container")
expect(check.containers("// web = container \"Web\"\n/* api = container \"API\" */\nx = container \"X\"") == {"x"},
       "commented-out containers do not count")

with tempfile.TemporaryDirectory() as directory:
    root = Path(directory)
    (root / check.WORKSPACE).parent.mkdir(parents=True)
    (root / check.WORKSPACE).write_text(DSL, encoding="utf-8")
    for name in ("orders",):
        (root / "services" / name).mkdir(parents=True)
        (root / "services" / name / "pom.xml").write_text("<project/>", encoding="utf-8")
    (root / "services" / "notes").mkdir()  # no Maven build: not an application
    expect(check.main(["check-c4.py", str(root)]) == 0, "the model with the fixture service passes")

    (root / "services" / "billing").mkdir()
    (root / "services" / "billing" / "pom.xml").write_text("<project/>", encoding="utf-8")
    expect(check.missing(root, DSL) == ["billing"], "a service without a container is reported")
    expect(check.main(["check-c4.py", str(root)]) == 1, "a service without a container fails")
    shutil.rmtree(root / "services" / "billing")

    (root / check.WORKSPACE).write_text(DSL.replace("orders -> kafka ", "orders -> billing "), encoding="utf-8")
    expect(check.main(["check-c4.py", str(root)]) == 1, "a relationship to an unknown element fails")

    (root / check.WORKSPACE).write_text(REPOSITORY_DSL, encoding="utf-8")
    shutil.rmtree(root / "services" / "orders")
    expect(check.main(["check-c4.py", str(root)]) == 0, "the repository's model passes without services")

    (root / check.WORKSPACE).unlink()
    expect(check.main(["check-c4.py", str(root)]) == 1, "a missing workspace fails")

for failure in failures:
    print(f"FAIL {failure}")
if failures:
    sys.exit(1)
print("C4 checks passed: a complete, valid model; a service without a container, a relationship to an unknown "
      "element and a missing workspace fail.")
