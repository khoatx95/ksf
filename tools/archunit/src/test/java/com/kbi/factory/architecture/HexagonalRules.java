package com.kbi.factory.architecture;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.EvaluationResult;
import com.tngtech.archunit.lang.SimpleConditionEvent;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

/**
 * Bytecode checks for the dependency table in knowledge/architecture/01-code-architecture.md.
 * Each violation message starts with a rule ID that config/architecture/registry.json maps to
 * its architecture constraint.
 */
final class HexagonalRules {
    static final String SOURCE_STRUCTURE = "ARCH-SOURCE-STRUCTURE";
    static final String PORT_INTERFACES = "ARCH-PORT-INTERFACES";
    static final String SERVICE_ISOLATION = "ARCH-SERVICE-ISOLATION";
    static final String DEPENDENCY_DIRECTION = "ARCH-DEPENDENCY-DIRECTION";
    static final String BOOTSTRAP_ISOLATION = "ARCH-BOOTSTRAP-ISOLATION";
    static final String ADAPTER_SEPARATION = "ARCH-ADAPTER-SEPARATION";
    static final String CORE_INDEPENDENCE = "ARCH-CORE-INDEPENDENCE";
    static final String CORE_IO = "ARCH-CORE-IO";

    private static final Map<String, Set<String>> ALLOWED = Map.of(
            "domain", Set.of("domain"),
            "application.model", Set.of("domain", "application.model"),
            "application.port.in", Set.of("domain", "application.model", "application.port.in"),
            "application.port.out", Set.of("domain", "application.model", "application.port.out"),
            "application.service", Set.of("domain", "application.model", "application.port.in",
                    "application.port.out", "application.service"),
            "adapter.in", Set.of("domain", "application.model", "application.port.in", "adapter.in"),
            "adapter.out", Set.of("domain", "application.model", "application.port.out", "adapter.out"),
            "bootstrap", Set.of("domain", "application.model", "application.port.in",
                    "application.port.out", "application.service", "adapter.in", "adapter.out", "bootstrap")
    );

    // Concrete infrastructure APIs, not value types such as Path, URI, or in-memory streams.
    private static final Set<String> IO_TYPES = Set.of(
            "java.nio.file.Files", "java.nio.file.FileSystem", "java.nio.file.FileSystems",
            "java.nio.file.WatchService", "java.nio.file.spi.FileSystemProvider",
            "java.io.FileInputStream", "java.io.FileOutputStream", "java.io.FileReader",
            "java.io.FileWriter", "java.io.RandomAccessFile", "java.io.FileDescriptor",
            "java.net.Socket", "java.net.ServerSocket", "java.net.DatagramSocket",
            "java.net.MulticastSocket", "java.net.URLConnection", "java.net.HttpURLConnection",
            "javax.net.SocketFactory", "javax.net.ServerSocketFactory",
            "java.nio.channels.FileChannel", "java.nio.channels.AsynchronousFileChannel",
            "java.nio.channels.SocketChannel", "java.nio.channels.ServerSocketChannel",
            "java.nio.channels.AsynchronousSocketChannel", "java.nio.channels.AsynchronousServerSocketChannel",
            "java.nio.channels.DatagramChannel");

    private HexagonalRules() { }

    static void check(JavaClasses imported, List<String> basePackages) {
        var result = evaluate(imported, basePackages);
        if (result.hasViolation()) {
            throw new AssertionError(result.getFailureReport().toString());
        }
    }

    static EvaluationResult evaluate(JavaClasses imported, List<String> basePackages) {
        validateScope(imported, basePackages);
        List<String> forbidden = forbiddenCorePackages();
        return classes().should(new ArchCondition<JavaClass>("respect hexagonal responsibilities") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                String base = owner(origin.getPackageName(), basePackages);
                String role = role(origin.getPackageName(), base);
                if (role == null) {
                    violation(events, origin, SOURCE_STRUCTURE, "Source structure: " + origin.getName()
                            + " is outside the documented responsibility packages");
                    return;
                }
                if (role.startsWith("application.port.") && !origin.isInterface()
                        && !origin.getSimpleName().equals("package-info")) {
                    violation(events, origin, PORT_INTERFACES, "Port contract must be an interface: "
                            + origin.getName());
                }
                for (var dependency : origin.getDirectDependenciesFromSelf()) {
                    String targetPackage = dependency.getTargetClass().getPackageName();
                    String targetOwner = owner(targetPackage, basePackages);
                    String rule = null;
                    String reason = null;
                    if (targetOwner != null && !base.equals(targetOwner)) {
                        rule = SERVICE_ISOLATION;
                        reason = "Cross-service implementation dependency";
                    } else if (base.equals(targetOwner)) {
                        String targetRole = role(targetPackage, base);
                        if (targetRole == null || !ALLOWED.get(role).contains(targetRole)) {
                            rule = "bootstrap".equals(targetRole) ? BOOTSTRAP_ISOLATION : DEPENDENCY_DIRECTION;
                            reason = "Forbidden responsibility dependency: " + role + " -> " + targetRole;
                        } else if (role.startsWith("adapter.") && role.equals(targetRole)
                                && !adapterGroup(origin.getPackageName(), base, role)
                                    .equals(adapterGroup(targetPackage, base, role))) {
                            rule = ADAPTER_SEPARATION;
                            reason = "Direct dependency between separate adapters";
                        }
                    } else if ((role.equals("domain") || role.startsWith("application."))
                            && (forbidden.stream().anyMatch(p -> within(targetPackage, p))
                                || IO_TYPES.contains(dependency.getTargetClass().getName()))) {
                        rule = CORE_INDEPENDENCE;
                        reason = "Framework/persistence/transport dependency in core";
                    }
                    if (reason != null) {
                        violation(events, origin, rule, reason + ": " + dependency.getDescription());
                    }
                }
                if (role.equals("domain") || role.startsWith("application.")) {
                    for (var access : origin.getAccessesFromSelf()) {
                        String owner = access.getTargetOwner().getName();
                        String name = access.getTarget().getName();
                        boolean fileOperation = owner.equals("java.io.File") && Set.of(
                                "createNewFile", "createTempFile", "delete", "deleteOnExit", "mkdir", "mkdirs",
                                "list", "listFiles", "listRoots", "exists", "isFile", "isDirectory", "isHidden",
                                "length", "lastModified", "renameTo", "canRead", "canWrite", "canExecute",
                                "setLastModified", "setReadOnly", "setWritable", "setReadable", "setExecutable",
                                "getTotalSpace", "getFreeSpace", "getUsableSpace", "getCanonicalPath", "getCanonicalFile"
                        ).contains(name);
                        boolean pathOperation = owner.equals("java.nio.file.Path")
                                && Set.of("toRealPath", "register").contains(name);
                        boolean urlOperation = owner.equals("java.net.URL")
                                && Set.of("openConnection", "openStream", "getContent").contains(name);
                        if (fileOperation || pathOperation || urlOperation) {
                            violation(events, origin, CORE_IO, "Infrastructure I/O in core: "
                                    + access.getDescription());
                        }
                    }
                }
            }
        }).evaluate(imported);
    }

    private static void validateScope(JavaClasses imported, List<String> basePackages) {
        if (basePackages.isEmpty() || imported.isEmpty()) {
            throw new IllegalArgumentException("Architecture check requires production classes and base packages");
        }
        for (int i = 0; i < basePackages.size(); i++) {
            String base = basePackages.get(i);
            if (!base.matches("[a-zA-Z_$][\\w$]*(\\.[a-zA-Z_$][\\w$]*)+")) {
                throw new IllegalArgumentException("Invalid base package: " + base);
            }
            for (int j = 0; j < i; j++) {
                if (within(base, basePackages.get(j)) || within(basePackages.get(j), base)) {
                    throw new IllegalArgumentException("Service base packages must not overlap: " + base);
                }
            }
            if (imported.stream().noneMatch(c -> within(c.getPackageName(), base))) {
                throw new IllegalArgumentException("No production classes for " + base);
            }
        }
        for (JavaClass type : imported) {
            if (owner(type.getPackageName(), basePackages) == null) {
                throw new IllegalArgumentException("Production class outside configured services: " + type.getName());
            }
        }
    }

    static String owner(String packageName, List<String> bases) {
        return bases.stream().filter(base -> within(packageName, base)).findFirst().orElse(null);
    }

    static String role(String packageName, String base) {
        return ALLOWED.keySet().stream().filter(r -> within(packageName, base + "." + r))
                .findFirst().orElse(null);
    }

    // adapter.in.web and adapter.in.messaging are different adapters;
    // web.dto and web.mapping are details of the same adapter.
    private static String adapterGroup(String packageName, String base, String role) {
        String prefix = base + "." + role;
        return packageName.equals(prefix) ? prefix
                : prefix + "." + packageName.substring(prefix.length() + 1).split("\\.")[0];
    }

    private static boolean within(String name, String prefix) {
        return name.equals(prefix) || name.startsWith(prefix + ".");
    }

    private static void violation(ConditionEvents events, JavaClass type, String rule, String message) {
        events.add(SimpleConditionEvent.violated(type, "[" + rule + "] " + message));
    }

    private static List<String> forbiddenCorePackages() {
        var stream = HexagonalRules.class.getResourceAsStream("/forbidden-core-packages.txt");
        if (stream == null) {
            throw new IllegalStateException("Missing forbidden-core-packages.txt");
        }
        try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            return reader.lines().map(String::strip)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#")).toList();
        } catch (java.io.IOException error) {
            throw new IllegalStateException(error);
        }
    }
}
