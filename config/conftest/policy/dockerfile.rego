# Service Dockerfiles (DEC-013 K24 Q1, SEC-14, STD-DEP-03), parsed by Conftest's dockerfile parser:
# - every base image is pinned by digest (a later stage may name an earlier one);
# - the final stage runs as a non-root user and starts in exec form;
# - no ADD (it downloads URLs and unpacks archives; use COPY);
# - no secret in ENV or ARG, where it would stay in the image history.
package kbi.dockerfile

import rego.v1

instructions := input if not is_array(input[0])

instructions := input[0] if is_array(input[0])

# Names that end in a secret word, as in compose.rego.
secret_name := `(?i)(password|passwd|secret|credentials?|_keys?|_token|apikey)$`

stage_names contains lower(instruction.Value[2]) if {
	some instruction in instructions
	instruction.Cmd == "from"
	count(instruction.Value) == 3
	lower(instruction.Value[1]) == "as"
}

final_stage := max({instruction.Stage | some instruction in instructions})

deny contains message if {
	some instruction in instructions
	instruction.Cmd == "from"
	image := instruction.Value[0]
	not lower(image) in stage_names
	image != "scratch"
	not contains(image, "@sha256:")
	message := sprintf("FROM %s: pin the base image by digest (image@sha256:...) (DEC-013 K24)", [image])
}

deny contains "the final stage must set USER to a non-root user (DEC-013 K24)" if {
	count(final_users) == 0
}

final_users := [user |
	some instruction in instructions
	instruction.Stage == final_stage
	instruction.Cmd == "user"
	user := instruction.Value[0]
]

deny contains message if {
	user := final_users[count(final_users) - 1]
	regex.match(`^(root|0)(:.*)?$`, user)
	message := sprintf("USER %s: the final stage must run as a non-root user (DEC-013 K24)", [user])
}

deny contains "the final stage must set ENTRYPOINT in exec form, a JSON array (DEC-013 K24)" if {
	not exec_entrypoint
}

exec_entrypoint if {
	some instruction in instructions
	instruction.Stage == final_stage
	instruction.Cmd == "entrypoint"
	instruction.JSON
}

deny contains "ADD fetches URLs and unpacks archives; use COPY (DEC-013 K24)" if {
	some instruction in instructions
	instruction.Cmd == "add"
}

deny contains message if {
	some instruction in instructions
	instruction.Cmd in {"env", "arg"}
	some value in instruction.Value
	name := split(value, "=")[0]
	regex.match(secret_name, name)
	message := sprintf("%s %s: pass secrets at run time, never in the image (DEC-013 K24)", [upper(instruction.Cmd), name])
}
