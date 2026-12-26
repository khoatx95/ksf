#!/usr/bin/env bash
# Policy and schema verification (config/conftest/README.md):
#   1. Conftest (Rego) policies over an inventory of services/ (scripts/services-inventory.py,
#      config/conftest/policy): registration, Maven build, Enforcer and NullAway, declared architecture,
#      @NullMarked packages, test class names, MapStruct policy and declared patterns (DEC-005);
#      integration test declarations, Failsafe and integration test code (DEC-007), and token
#      validation tests that use real signed tokens (DEC-008);
#      Spring configuration: no Hibernate schema changes or circular bean references (DEC-006).
#   2. Service Dockerfiles and the local deployment's Compose files (DEC-013 K24).
#   3. JSON Schema validation of verification configuration (config/schemas).
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
if [[ $# -gt 1 ]]; then
    echo "Usage: $0 [services-directory]" >&2
    exit 2
fi
source_root="${1:-$repo_root/services}"
if [[ ! -d "$source_root" ]]; then
    echo "Services directory does not exist: $source_root" >&2
    exit 2
fi
source_root="$(cd "$source_root" && pwd)"
report_dir="${POLICY_REPORT_DIR:-$repo_root/build/reports/policy}"
mkdir -p "$report_dir"

# Inventory: one entry per application directory, with the facts the policies need.
inventory="$report_dir/services-inventory.json"
python3 "$repo_root/scripts/services-inventory.py" "$source_root" > "$inventory"

conftest="$(python3 "$repo_root/scripts/tools.py" path conftest)"
status=0
"$conftest" test "$inventory" --policy "$repo_root/config/conftest/policy" --namespace kbi.services \
    --namespace kbi.operations --no-color || status=1

# Spring configuration of production code: Conftest parses each YAML document and properties file.
spring_configs=()
while IFS= read -r config; do spring_configs+=("$config"); done \
    < <(find "$source_root" -type d \( -name target -o -name build -o -name node_modules -o -name .git \) -prune -o \
        -type f -path '*/src/main/resources/*' \
        \( -name 'application*.yml' -o -name 'application*.yaml' -o -name 'application*.properties' \) -print \
        | LC_ALL=C sort)
if [[ ${#spring_configs[@]} -gt 0 ]]; then
    "$conftest" test "${spring_configs[@]}" --policy "$repo_root/config/conftest/policy" --namespace kbi.config \
        --no-color || status=1
    # Required settings of each service's default configuration, across its files (DEC-013 K11 Q1, Q2),
    # with each service's pom.xml for settings that depend on a dependency (DEC-013 K4).
    spring_poms=()
    while IFS= read -r pom; do spring_poms+=("$pom"); done \
        < <(for config in "${spring_configs[@]}"; do
                module="${config%%/src/main/resources/*}"
                [[ -f "$module/pom.xml" ]] && echo "$module/pom.xml"
            done | LC_ALL=C sort -u)
    "$conftest" test --combine "${spring_configs[@]}" "${spring_poms[@]}" \
        --policy "$repo_root/config/conftest/policy" --namespace kbi.springsettings --no-color || status=1
fi

# Container images and the local deployment (DEC-013 K24): service Dockerfiles and the Compose files
# under deploy/.
dockerfiles=()
while IFS= read -r file; do dockerfiles+=("$file"); done \
    < <(find "$source_root" -mindepth 2 -maxdepth 3 -name Dockerfile -not -path "*/node_modules/*" | LC_ALL=C sort)
if [[ ${#dockerfiles[@]} -gt 0 ]]; then
    "$conftest" test "${dockerfiles[@]}" --parser dockerfile --policy "$repo_root/config/conftest/policy" \
        --namespace kbi.dockerfile --no-color || status=1
fi
compose_files=()
if [[ -d "$repo_root/deploy" ]]; then
    while IFS= read -r file; do compose_files+=("$file"); done \
        < <(find "$repo_root/deploy" -type f \( -name 'compose*.yaml' -o -name 'compose*.yml' \) | LC_ALL=C sort)
fi
if [[ ${#compose_files[@]} -gt 0 ]]; then
    "$conftest" test "${compose_files[@]}" --policy "$repo_root/config/conftest/policy" \
        --namespace kbi.compose --no-color || status=1
fi

check_jsonschema="$(python3 "$repo_root/scripts/tools.py" path check-jsonschema)"
quality_configs=()  # bash 3.2 (macOS) has no mapfile
while IFS= read -r config; do quality_configs+=("$config"); done \
    < <(find "$source_root" -mindepth 2 -maxdepth 2 -name test-quality.json | LC_ALL=C sort)
if [[ ${#quality_configs[@]} -gt 0 ]]; then
    "$check_jsonschema" --schemafile "$repo_root/config/schemas/test-quality.schema.json" "${quality_configs[@]}" || status=1
fi
integration_configs=()
while IFS= read -r config; do integration_configs+=("$config"); done \
    < <(find "$source_root" -mindepth 2 -maxdepth 2 -name integration-tests.json | LC_ALL=C sort)
if [[ ${#integration_configs[@]} -gt 0 ]]; then
    "$check_jsonschema" --schemafile "$repo_root/config/schemas/integration-tests.schema.json" "${integration_configs[@]}" || status=1
fi
architecture_configs=()
while IFS= read -r config; do architecture_configs+=("$config"); done \
    < <(find "$source_root" -mindepth 2 -maxdepth 2 -name architecture.json | LC_ALL=C sort)
if [[ ${#architecture_configs[@]} -gt 0 ]]; then
    "$check_jsonschema" --schemafile "$repo_root/config/schemas/architecture.schema.json" "${architecture_configs[@]}" || status=1
fi
"$check_jsonschema" --schemafile "$repo_root/config/schemas/principle-registry.schema.json" \
    "$repo_root/config/principles/registry.json" || status=1
"$check_jsonschema" --schemafile "$repo_root/config/schemas/architecture-registry.schema.json" \
    "$repo_root/config/architecture/registry.json" || status=1
"$check_jsonschema" --schemafile "$repo_root/config/schemas/architecture-tests.schema.json" \
    "$repo_root/config/architecture/tests.json" || status=1
"$check_jsonschema" --schemafile "$repo_root/config/schemas/standards-registry.schema.json" \
    "$repo_root/config/standards/registry.json" || status=1
"$check_jsonschema" --schemafile "$repo_root/config/schemas/pattern-registry.schema.json" \
    "$repo_root/config/patterns/registry.json" || status=1
"$check_jsonschema" --schemafile "$repo_root/config/schemas/integration-tests-registry.schema.json" \
    "$repo_root/config/standards/integration-tests.json" || status=1
"$check_jsonschema" --schemafile "$repo_root/config/schemas/security-gates-registry.schema.json" \
    "$repo_root/config/standards/security-gates.json" || status=1
"$check_jsonschema" --schemafile "$repo_root/config/schemas/asvs-matrix.schema.json" \
    "$repo_root/config/standards/asvs.json" || status=1
exit "$status"
