#!/bin/sh
# Locked by the factory. The checks that need Docker or the network, run by the pull request
# workflow on Linux x86-64. Every check runs; the script fails if any of them does.
set -eu
cd "$(dirname "$0")/.."

tools="$(mktemp -d)"
trap 'rm -rf "$tools"' EXIT

# fetch NAME URL SHA256: a pinned release, verified before it runs.
fetch() {
  curl -fsSL -o "$tools/$1.tar.gz" "$2"
  echo "$3  $tools/$1.tar.gz" | sha256sum -c - >/dev/null
  tar -xzf "$tools/$1.tar.gz" -C "$tools" "$1"
}
fetch gitleaks https://github.com/gitleaks/gitleaks/releases/download/v8.30.1/gitleaks_8.30.1_linux_x64.tar.gz \
  551f6fc83ea457d62a0d98237cbad105af8d557003051f41f3e7ca7b3f2470eb
fetch trivy https://github.com/aquasecurity/trivy/releases/download/v0.77.0/trivy_0.77.0_Linux-64bit.tar.gz \
  c9504e6ff8184b91e8e7266c84ad8538f76347f1e5488e07cb083855883cd9a6
fetch conftest https://github.com/open-policy-agent/conftest/releases/download/v0.71.1/conftest_0.71.1_Linux_x86_64.tar.gz \
  c3f6b2a753bd56e377a1e51a95ae3e057f926f2e9139f7d5b5dfbbaf810f7985

status=0
run() {
  echo "== $1"
  shift
  "$@" || { echo "FAILED"; status=1; }
}

run "Secrets in the history" "$tools/gitleaks" git . --config quality/gitleaks.toml --redact --no-banner

run "Security rules" docker run --rm --network none -v "$PWD:/src:ro" \
  semgrep/semgrep:1.187.0@sha256:0c8dfa7aa1ca8c50233ec9110e8cd88d139dedd603d56507493f74c6f4b3e062 \
  semgrep scan --config /src/quality/semgrep --error --disable-nosem --no-git-ignore --metrics=off /src/src

# A CRITICAL vulnerability fails, and a HIGH one that has a fixed version.
run "Critical vulnerabilities of the libraries" "$tools/trivy" fs --scanners vuln --severity CRITICAL \
  --skip-dirs target --exit-code 1 --quiet .
run "Fixable vulnerabilities of the libraries" "$tools/trivy" fs --scanners vuln --severity HIGH,CRITICAL \
  --ignore-unfixed --skip-dirs target --exit-code 1 --quiet .
"$tools/trivy" fs --scanners license --skip-dirs target --format json --output "$tools/licenses.json" --quiet .
run "Licenses of the libraries" python3 quality/license_gate.py "$tools/licenses.json"

run "Dockerfile policy" "$tools/conftest" test Dockerfile --parser dockerfile --policy quality/conftest \
  --namespace kbi.dockerfile --no-color
run "Configuration policy" "$tools/conftest" test src/main/resources/application.yaml --policy quality/conftest \
  --namespace kbi.config --no-color
run "Required settings" "$tools/conftest" test --combine "$PWD/src/main/resources/application.yaml" "$PWD/pom.xml" \
  --policy quality/conftest --namespace kbi.springsettings --no-color

run "Image build" docker build --tag app:ci .
run "Vulnerabilities of the image" "$tools/trivy" image --scanners vuln --pkg-types os --severity HIGH,CRITICAL \
  --ignore-unfixed --exit-code 1 --quiet app:ci

exit "$status"
