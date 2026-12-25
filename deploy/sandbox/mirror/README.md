# Library mirror of the sandbox

The only source of libraries of a build in the sandbox (PRD-009 FR-002): a Reposilite proxy of Maven
Central that serves the groups listed under `allowedGroups` in [shared.json](shared.json) and nothing
else. Every entry ends with a dot, so it covers that group and its subgroups only.

To approve a library, add its group, and the groups of the libraries it needs, in a pull request. Do
not approve a namespace that anyone may publish under, such as `io.github.` or `com.github.`, as a
whole: name the owner.

After the change, rebuild and restart the mirror (`docker compose -f deploy/local/compose.yaml up -d
--build sandbox-mirror`).
