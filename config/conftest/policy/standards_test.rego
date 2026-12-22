package kbi.services_test

import rego.v1

import data.kbi.services

with_compiler(compiler) := with_service({"maven": {"root": {"coordinates": "com.kbi:orders", "dependencies": [], "enforcer": enforcer, "compiler": compiler, "failsafe": failsafe}, "poms": {}}})

with_plugin_arg(arg) := with_compiler(object.union(compiler, {"compilerArgs": ["-XDcompilePolicy=simple", "-Werror", arg]}))

nullaway_message(problem) := sprintf("services/orders: pom.xml %s: Error Prone and NullAway (config/maven/README.md, DEC-004)", [problem])

test_missing_compiler_is_denied if {
	services.deny[nullaway_message("does not configure maven-compiler-plugin")] with input as with_compiler(null)
}

test_error_prone_version_is_pinned if {
	services.deny[nullaway_message("needs annotation processor path com.google.errorprone:error_prone_core:2.53.0")] with input as with_compiler(object.union(compiler, {"processorPaths": ["com.google.errorprone:error_prone_core:2.52.0", "com.uber.nullaway:nullaway:0.14.4"]}))
}

test_nullaway_is_required if {
	services.deny[nullaway_message("needs annotation processor path com.uber.nullaway:nullaway:0.14.4")] with input as with_compiler(object.union(compiler, {"processorPaths": ["com.google.errorprone:error_prone_core:2.53.0"]}))
}

test_error_prone_plugin_is_required if {
	services.deny[nullaway_message("needs a compiler argument -Xplugin:ErrorProne ...")] with input as with_compiler(object.union(compiler, {"compilerArgs": ["-XDcompilePolicy=simple"]}))
}

test_jspecify_mode_is_required if {
	services.deny[nullaway_message("must pass -XepOpt:NullAway:JSpecifyMode=true to -Xplugin:ErrorProne")] with input as with_plugin_arg("-Xplugin:ErrorProne -Xep:NullAway:ERROR -XepOpt:NullAway:OnlyNullMarked=true")
}

test_error_prone_checks_must_stay_on if {
	some option in ["-XepDisableAllChecks", "-XepDisableAllWarnings", "-XepAllErrorsAsWarnings"]
	services.deny[nullaway_message(sprintf("must not turn off Error Prone's checks with %s (DEC-013 K22)", [option]))] with input as with_plugin_arg(concat(" ", [plugin_arg, option]))
}

test_werror_is_required if {
	services.deny[nullaway_message("needs the compiler argument -Werror, so that every Error Prone finding fails the build (DEC-013 K22)")] with input as with_compiler(object.union(compiler, {"compilerArgs": ["-XDcompilePolicy=simple", plugin_arg]}))
}

test_default_checks_with_werror_pass if {
	messages := services.deny with input as with_compiler(compiler)
	every message in messages {
		not contains(message, "Error Prone")
	}
}

test_weakened_nullaway_is_denied if {
	services.deny[nullaway_message("must not weaken NullAway with -Xep:NullAway:WARN")] with input as with_plugin_arg(concat(" ", [plugin_arg, "-Xep:NullAway:WARN"]))
	services.deny[nullaway_message("must not weaken NullAway with -XepExcludedPaths:.*")] with input as with_plugin_arg(concat(" ", [plugin_arg, "-XepExcludedPaths:.*"]))
}

test_jvm_config_is_required if {
	services.deny["services/orders: .mvn/jvm.config must contain --add-exports jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED and the other exports Error Prone needs (config/maven/README.md, DEC-004)"] with input as with_service({"jvmConfig": null})
}

test_unmarked_package_is_denied if {
	services.deny["services/orders: src/main/java/com/example/orders/domain/package-info.java must annotate package com.example.orders.domain with @NullMarked (DEC-004)"] with input as with_service({"packages": [{"path": "src/main/java/com/example/orders/domain", "package": "com.example.orders.domain", "nullMarked": false}]})
}

test_misnamed_test_class_is_denied if {
	services.deny["services/orders: src/test/java/com/example/OrderTests.java declares JUnit tests; name the class *Test (unit, Surefire), *IT (integration, Failsafe) or *E2E (end-to-end, DEC-013 K25) (DEC-004)"] with input as with_service({"testSources": [{"path": "src/test/java/com/example/OrderTests.java", "name": "OrderTests", "abstract": false}]})
}

test_unit_integration_and_abstract_tests_pass if {
	count(services.deny) == 0 with input as with_service({"testSources": [
		{"path": "src/test/java/com/example/OrderTest.java", "name": "OrderTest", "abstract": false},
		{"path": "src/test/java/com/example/OrderRepositoryIT.java", "name": "OrderRepositoryIT", "abstract": false},
		{"path": "src/test/java/com/example/RepositoryContract.java", "name": "RepositoryContract", "abstract": true},
	]})
}
