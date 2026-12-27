# Local deployment (deploy/local/compose.yaml; DEC-013 K24 Q2, SEC-15, STD-REL-10, STD-OBS-07). Every
# service:
# - runs an image pinned by digest, or one the delivery script sets by digest (${VARIABLE});
# - declares a health check and memory and CPU limits;
# - has a read-only root file system, no extra privileges, all capabilities dropped, no
#   privileged mode and no host network;
# - mounts only named volumes: host directory mounts slow Docker Desktop down for good; the one
#   exception is the engine's socket, which sandbox-runner and no other service mounts (DEC-023);
# - publishes ports on 127.0.0.1 only;
# - takes secrets from variables, never as literals;
# - names its environment variables <SERVICE>_<NAME> in upper snake case, or with the prefix of the
#   framework or image that defines them (STD-CFG-03, DEC-013 K28 Q4);
# - gives itself at least 30 seconds to stop, more than the 20-second shutdown phase that
#   springsettings.rego allows a service (STD-REL-07, STC-015, DEC-013 K28 Q2).
# A database belongs to one service (DEC-013 K9, ARCH-011, ARCH-DB-008, STD-ARCH-06): the database
# <owner>-db joins only the internal network <owner>-data, which only <owner> joins besides it, and no
# other service names <owner>-db in its environment. Containers <owner>-<module> of the owner's own image
# count as the owner (DEC-032 Q1).
package kbi.compose

import rego.v1

# Names that end in a secret word; APP_TOKEN_ISSUER is not a secret, APP_TOKEN_PRIVATE_KEY is.
secret_name := `(?i)(password|passwd|secret|credentials?|_keys?|_token|apikey)$`

variable := `^\$\{[A-Z0-9_]+(:[?-][^}]*)?\}$`

# Variables that a framework or an image defines keep their names (DEC-013 K28 Q4).
framework_prefixes := ["SPRING_", "MANAGEMENT_", "OTEL_", "POSTGRES_", "LLDAP_", "MB_", "MAX_SESSION_AGE", "JAVA_TOOL_OPTIONS"]

# Docker's default of 10 seconds would cut the application's shutdown phase short.
minimum_stop_grace := time.parse_duration_ns("30s")

deny contains message if {
	some name, service in input.services
	not contains(service.image, "@sha256:")
	not regex.match(variable, service.image)
	message := sprintf("%s: pin the image by digest, or let the delivery script set it by digest (DEC-013 K24)", [name])
}

deny contains message if {
	some name, service in input.services
	not service.healthcheck.test
	message := sprintf("%s: declare a healthcheck (STD-OBS-07)", [name])
}

deny contains message if {
	some name, service in input.services
	some limit in ["memory", "cpus"]
	not service.deploy.resources.limits[limit]
	message := sprintf("%s: set deploy.resources.limits.%s (STD-REL-10)", [name, limit])
}

deny contains message if {
	some name, service in input.services
	not service.read_only == true
	message := sprintf("%s: set read_only: true; give writable paths a tmpfs or a named volume (SEC-15)", [name])
}

deny contains message if {
	some name, service in input.services
	not "no-new-privileges:true" in object.get(service, "security_opt", [])
	message := sprintf("%s: add security_opt no-new-privileges:true (SEC-15)", [name])
}

deny contains message if {
	some name, service in input.services
	not "ALL" in object.get(service, "cap_drop", [])
	message := sprintf("%s: drop all capabilities (cap_drop: [ALL]) (SEC-15)", [name])
}

deny contains message if {
	some name, service in input.services
	service.privileged == true
	message := sprintf("%s: must not run privileged (SEC-15)", [name])
}

deny contains message if {
	some name, service in input.services
	service.network_mode == "host"
	message := sprintf("%s: must not use the host network (SEC-15)", [name])
}

host_path(source) if regex.match(`^[/.~]`, source)

# The sandbox runner makes containers, so it needs the engine (PRD-009 FR-007).
engine_socket(name, volume) if {
	name == "sandbox-runner"
	volume == "/var/run/docker.sock:/var/run/docker.sock"
}

deny contains message if {
	some name, service in input.services
	some volume in object.get(service, "volumes", [])
	is_string(volume)
	host_path(split(volume, ":")[0])
	not engine_socket(name, volume)
	message := sprintf("%s: %s mounts a host directory; use a named volume (DEC-013 K24)", [name, volume])
}

deny contains message if {
	some name, service in input.services
	some volume in object.get(service, "volumes", [])
	is_object(volume)
	volume.type == "bind"
	message := sprintf("%s: bind mount of %s; use a named volume (DEC-013 K24)", [name, volume.source])
}

deny contains message if {
	some name, service in input.services
	some port in object.get(service, "ports", [])
	is_string(port)
	not startswith(port, "127.0.0.1:")
	message := sprintf("%s: publish port %s on 127.0.0.1 only (SEC-15)", [name, port])
}

deny contains message if {
	some name, service in input.services
	some port in object.get(service, "ports", [])
	is_object(port)
	not port.host_ip == "127.0.0.1"
	message := sprintf("%s: publish port %v on host_ip 127.0.0.1 only (SEC-15)", [name, port.published])
}

environment(service) := service.environment if is_object(service.environment)

environment(service) := {key: value |
	some entry in service.environment
	parts := split(entry, "=")
	key := parts[0]
	value := concat("=", array.slice(parts, 1, count(parts)))
} if is_array(service.environment)

deny contains message if {
	some name, service in input.services
	some key, value in environment(service)
	regex.match(secret_name, key)
	not regex.match(variable, sprintf("%v", [value]))
	message := sprintf("%s: %s must come from a variable, not a literal (DEC-013 K24)", [name, key])
}

service_prefix(name) := sprintf("%s_", [upper(replace(name, "-", "_"))])

conventional(name, key) if startswith(key, service_prefix(name))

conventional(name, key) if {
	some owner, _ in input.services
	member(owner, name)
	startswith(key, service_prefix(owner))
}

# A service can run several containers of its image, each with other modules on: <owner>-<module>
# (DEC-032 Q1). They are the owner as far as its settings and its database go.
member(owner, name) if name == owner

member(owner, name) if {
	startswith(name, sprintf("%s-", [owner]))
	regex.match(variable, input.services[name].image)
	input.services[name].image == input.services[owner].image
}

conventional(_, key) if {
	some prefix in framework_prefixes
	startswith(key, prefix)
}

deny contains message if {
	some name, service in input.services
	some key, _ in environment(service)
	not regex.match(`^[A-Z][A-Z0-9_]*$`, key)
	message := sprintf("%s: %s must be upper snake case (STD-CFG-03)", [name, key])
}

deny contains message if {
	some name, service in input.services
	some key, _ in environment(service)
	regex.match(`^[A-Z][A-Z0-9_]*$`, key)
	not conventional(name, key)
	message := sprintf("%s: %s must be named %s<NAME> or start with a framework prefix (%s) (STD-CFG-03)", [name, key, service_prefix(name), concat(", ", framework_prefixes)])
}

deny contains message if {
	some name, service in input.services
	not service.stop_grace_period
	message := sprintf("%s: set stop_grace_period to at least 30s (STD-REL-07)", [name])
}

deny contains message if {
	some name, service in input.services
	time.parse_duration_ns(service.stop_grace_period) < minimum_stop_grace
	message := sprintf("%s: stop_grace_period %s is shorter than 30s (STD-REL-07)", [name, service.stop_grace_period])
}

networks(service) := service.networks if is_array(service.networks)

networks(service) := object.keys(service.networks) if is_object(service.networks)

networks(service) := [] if not service.networks

database_owner(name) := trim_suffix(name, "-db") if endswith(name, "-db")

data_network(owner) := sprintf("%s-data", [owner])

deny contains message if {
	some name, service in input.services
	owner := database_owner(name)
	joined := {network | some network in networks(service)}
	joined != {data_network(owner)}
	message := sprintf("%s: join only the network %s, so that only %s reaches it (DEC-013 K9)", [name, data_network(owner), owner])
}

deny contains message if {
	some name, _ in input.services
	owner := database_owner(name)
	not input.networks[data_network(owner)].internal == true
	message := sprintf("%s: declare the network %s with internal: true (DEC-013 K9)", [name, data_network(owner)])
}

deny contains message if {
	some database, _ in input.services
	owner := database_owner(database)
	some name, service in input.services
	name != database
	not member(owner, name)
	data_network(owner) in networks(service)
	message := sprintf("%s: must not join %s, the network of %s's database (DEC-013 K9)", [name, data_network(owner), owner])
}

deny contains message if {
	some database, _ in input.services
	owner := database_owner(database)
	some name, service in input.services
	not member(owner, name)
	some key, value in environment(service)
	regex.match(sprintf(`(^|[/@])%s(:|/|$)`, [database]), sprintf("%v", [value]))
	message := sprintf("%s: %s names %s, which belongs to %s (DEC-013 K9)", [name, key, database, owner])
}
