"""Writes the software bill of materials of the image: python3 sbom.py <folder of packages> <file>."""
import json
import sys
from importlib.metadata import distributions
from pathlib import Path


def main(folder, file):
    components = []
    for package in sorted(distributions(path=[folder]), key=lambda each: each.metadata["Name"].lower()):
        name = package.metadata["Name"].lower().replace("_", "-").replace(".", "-")
        components.append({"type": "library", "name": name, "version": package.version,
                           "bom-ref": f"pkg:pypi/{name}@{package.version}",
                           "purl": f"pkg:pypi/{name}@{package.version}"})
    if not components:
        raise SystemExit(f"{folder} has no packages")
    Path(file).parent.mkdir(parents=True, exist_ok=True)
    Path(file).write_text(json.dumps({
        "bomFormat": "CycloneDX", "specVersion": "1.6", "version": 1,
        "metadata": {"component": {"type": "application", "name": "etl-dbt", "bom-ref": "etl-dbt"}},
        "components": components}, indent=1), encoding="utf-8")


if __name__ == "__main__":
    main(*sys.argv[1:])
