package kbi.dockerfile_test

import rego.v1

import data.kbi.dockerfile

pinned := "eclipse-temurin:21-jdk@sha256:aaaa"

runtime := "gcr.io/distroless/java21-debian13:nonroot@sha256:bbbb"

valid := [
	{"Cmd": "from", "Stage": 0, "JSON": false, "Value": [pinned, "AS", "build"]},
	{"Cmd": "run", "Stage": 0, "JSON": false, "Value": ["./mvnw package"]},
	{"Cmd": "from", "Stage": 1, "JSON": false, "Value": [runtime]},
	{"Cmd": "copy", "Stage": 1, "JSON": false, "Value": ["--from=build", "/app", "/app"]},
	{"Cmd": "user", "Stage": 1, "JSON": false, "Value": ["65532:65532"]},
	{"Cmd": "entrypoint", "Stage": 1, "JSON": true, "Value": ["java", "-jar", "app.jar"]},
]

replace(index, instruction) := array.concat(array.concat(array.slice(valid, 0, index), [instruction]), array.slice(valid, index + 1, count(valid)))

test_valid_dockerfile_passes if {
	count(dockerfile.deny) == 0 with input as valid
}

test_parser_wrapping_is_accepted if {
	count(dockerfile.deny) == 0 with input as [valid]
}

test_unpinned_base_is_denied if {
	dockerfile.deny["FROM eclipse-temurin:21-jdk: pin the base image by digest (image@sha256:...) (DEC-013 K24)"] with input as replace(0, {"Cmd": "from", "Stage": 0, "JSON": false, "Value": ["eclipse-temurin:21-jdk", "AS", "build"]})
}

test_stage_reference_needs_no_digest if {
	count(dockerfile.deny) == 0 with input as replace(2, {"Cmd": "from", "Stage": 1, "JSON": false, "Value": ["build"]})
}

test_missing_user_is_denied if {
	dockerfile.deny["the final stage must set USER to a non-root user (DEC-013 K24)"] with input as array.concat(array.slice(valid, 0, 4), [valid[5]])
}

test_root_user_is_denied if {
	dockerfile.deny["USER root: the final stage must run as a non-root user (DEC-013 K24)"] with input as replace(4, {"Cmd": "user", "Stage": 1, "JSON": false, "Value": ["root"]})
	dockerfile.deny["USER 0:0: the final stage must run as a non-root user (DEC-013 K24)"] with input as replace(4, {"Cmd": "user", "Stage": 1, "JSON": false, "Value": ["0:0"]})
}

test_shell_form_entrypoint_is_denied if {
	dockerfile.deny["the final stage must set ENTRYPOINT in exec form, a JSON array (DEC-013 K24)"] with input as replace(5, {"Cmd": "entrypoint", "Stage": 1, "JSON": false, "Value": ["java -jar app.jar"]})
}

test_add_is_denied if {
	dockerfile.deny["ADD fetches URLs and unpacks archives; use COPY (DEC-013 K24)"] with input as replace(3, {"Cmd": "add", "Stage": 1, "JSON": false, "Value": ["https://example.com/app.jar", "/app/"]})
}

test_secret_in_env_is_denied if {
	dockerfile.deny["ENV DB_PASSWORD: pass secrets at run time, never in the image (DEC-013 K24)"] with input as replace(3, {"Cmd": "env", "Stage": 1, "JSON": false, "Value": ["DB_PASSWORD=changeit"]})
}
