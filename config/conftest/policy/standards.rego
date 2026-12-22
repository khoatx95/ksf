# Coding and testing standards checked from the services inventory (scripts/services-inventory.py):
# - null safety: Error Prone and NullAway in every Java service build, and @NullMarked production
#   packages (knowledge/decisions/DEC-004 Q5, config/maven/README.md); Error Prone's default checks
#   stay on and every warning fails the build (DEC-013 K22);
# - test naming: test classes are *Test (Surefire), *IT (Failsafe) or *E2E (end-to-end tests run
#   against a deployed service by scripts/test-deployed.py) (DEC-004 Q2, DEC-013 K25).
package kbi.services

import rego.v1

error_prone := "com.google.errorprone:error_prone_core:2.53.0"

nullaway := "com.uber.nullaway:nullaway:0.14.4"

nullaway_options := ["-Xep:NullAway:ERROR", "-XepOpt:NullAway:OnlyNullMarked=true", "-XepOpt:NullAway:JSpecifyMode=true"]

# The export without which Error Prone cannot run inside the Maven JVM.
javac_export := "jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED"

error_prone_plugin_options(compiler) := split(arg, " ") if {
	some arg in compiler.compilerArgs
	startswith(arg, "-Xplugin:ErrorProne")
}

# Options that turn Error Prone's default checks off or stop them from failing the build (DEC-013 K22).
disabling_options := {"-XepDisableAllChecks", "-XepDisableAllWarnings", "-XepAllErrorsAsWarnings"}

null_safety_problem(compiler) := "does not configure maven-compiler-plugin" if compiler == null

else := sprintf("needs annotation processor path %s", [error_prone]) if not error_prone in compiler.processorPaths

else := sprintf("needs annotation processor path %s", [nullaway]) if not nullaway in compiler.processorPaths

else := "needs a compiler argument -Xplugin:ErrorProne ..." if not error_prone_plugin_options(compiler)

else := sprintf("must pass %s to -Xplugin:ErrorProne", [option]) if {
	some option in nullaway_options
	not option in error_prone_plugin_options(compiler)
}

else := sprintf("must not weaken NullAway with %s", [option]) if {
	some option in error_prone_plugin_options(compiler)
	regex.match(`^-Xep:NullAway:(OFF|WARN)$|^-XepExcludedPaths`, option)
}

else := sprintf("must not turn off Error Prone's checks with %s (DEC-013 K22)", [option]) if {
	some option in error_prone_plugin_options(compiler)
	option in disabling_options
}

else := "needs the compiler argument -Werror, so that every Error Prone finding fails the build (DEC-013 K22)" if {
	not "-Werror" in compiler.compilerArgs
}

deny contains message if {
	some service in input.services
	service.javaSources
	root := service.maven.root
	root != null
	not root.error
	problem := null_safety_problem(object.get(root, "compiler", null))
	message := sprintf("services/%s: pom.xml %s: Error Prone and NullAway (config/maven/README.md, DEC-004)", [service.name, problem])
}

deny contains message if {
	some service in input.services
	service.javaSources
	not javac_export in object.get(service, "jvmConfig", null)
	message := sprintf("services/%s: .mvn/jvm.config must contain --add-exports %s and the other exports Error Prone needs (config/maven/README.md, DEC-004)", [service.name, javac_export])
}

deny contains message if {
	some service in input.services
	some pkg in object.get(service, "packages", [])
	not pkg.nullMarked
	message := sprintf("services/%s: %s/package-info.java must annotate package %s with @NullMarked (DEC-004)", [service.name, pkg.path, pkg.package])
}

deny contains message if {
	some service in input.services
	some test in object.get(service, "testSources", [])
	not test.abstract
	not regex.match(`(Test|IT|E2E)$`, test.name)
	message := sprintf("services/%s: %s declares JUnit tests; name the class *Test (unit, Surefire), *IT (integration, Failsafe) or *E2E (end-to-end, DEC-013 K25) (DEC-004)", [service.name, test.path])
}
