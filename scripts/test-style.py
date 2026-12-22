#!/usr/bin/env python3
"""Verify scripts/check-style.sh against temporary sources (paths with spaces on purpose):
explicit skip, clean code, a Checkstyle naming violation, an unformatted file, test sources in
scope, build output out of scope, and the DEC-013 K10 exception for *IT integration test classes."""
import os
from pathlib import Path
import subprocess
import tempfile

REPO = Path(__file__).resolve().parents[1]

CLEAN = """package com.example.app;

/** Prices orders. */
public final class Pricing {
  private final int unitPrice;

  /** Creates pricing with a fixed unit price. */
  public Pricing(int unitPrice) {
    this.unitPrice = unitPrice;
  }

  /** Returns the total for a quantity. */
  public int total(int quantity) {
    return quantity * unitPrice;
  }
}
"""


def write(root, path, content):
    target = root / path
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(content, encoding="utf-8")


def check(root, expected_status, expected=()):
    result = subprocess.run([str(REPO / "scripts/check-style.sh"), str(root)], cwd=root, text=True,
                            capture_output=True, env={**os.environ, "STYLE_REPORT_DIR": str(root / "report")})
    if result.returncode != expected_status:
        raise AssertionError(f"Expected {expected_status}, got {result.returncode}\n{result.stdout}{result.stderr}")
    for text in expected:
        if text not in result.stdout:
            raise AssertionError(f"Missing '{text}' in:\n{result.stdout}")
    return result.stdout


with tempfile.TemporaryDirectory(prefix="kbi style ") as temporary:
    base = Path(temporary)

    empty = base / "empty"
    empty.mkdir()
    if "SKIP:" not in check(empty, 0):
        raise AssertionError("An empty services tree must report an explicit skip")

    clean = base / "clean"
    write(clean, "app/src/main/java/com/example/app/Pricing.java", CLEAN)
    write(clean, "app/src/test/java/com/example/app/PricingTest.java",
          "package com.example.app;\n\nclass PricingTest {}\n")
    write(clean, "app/target/generated-sources/Bad.java", "class  bad {}")
    check(clean, 0)

    naming = base / "naming"
    write(naming, "app/src/main/java/com/example/app/Pricing.java",
          CLEAN.replace("unitPrice", "Unit_Price"))
    check(naming, 1, ("Checkstyle GoogleNonConstantFieldName", "Checkstyle ParameterName"))

    unformatted = base / "unformatted"
    write(unformatted, "app/src/test/java/com/example/app/PricingTest.java",
          "package com.example.app;\nclass PricingTest {  }\n")
    check(unformatted, 1, ("google-java-format:",))

    it_class = "package com.example.app;\n\nclass {name} {{}}\n"
    integration = base / "integration"
    write(integration, "app/src/test/java/com/example/app/PricingIT.java", it_class.format(name="PricingIT"))
    write(integration, "app/src/test/java/com/example/app/Pricing2IT.java", it_class.format(name="Pricing2IT"))
    check(integration, 0)

    abbreviated = base / "abbreviated"
    write(abbreviated, "app/src/test/java/com/example/app/PricingAPIIT.java",
          it_class.format(name="PricingAPIIT"))
    check(abbreviated, 1, ("Checkstyle AbbreviationAsWordInName",))

    production = base / "production"
    write(production, "app/src/main/java/com/example/app/PricingIT.java",
          "package com.example.app;\n\n/** Prices. */\npublic class PricingIT {}\n")
    check(production, 1, ("Checkstyle AbbreviationAsWordInName",))

    unit = base / "unit"
    write(unit, "app/src/test/java/com/example/app/PricingTest.java",
          "package com.example.app;\n\nclass PricingTest {\n  void readsXMLIT() {}\n}\n")
    check(unit, 1, ("Checkstyle AbbreviationAsWordInName",))

print("Style checks passed: explicit skip, clean production and test code, Checkstyle naming finding, "
      "formatter finding in test sources, build output out of scope, *IT test classes accepted (DEC-013 K10), "
      "and abbreviations in *IT names, production *IT classes and other names still rejected.")
