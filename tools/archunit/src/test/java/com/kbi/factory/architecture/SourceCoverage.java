package com.kbi.factory.architecture;

import com.sun.source.tree.ClassTree;
import com.sun.source.util.JavacTask;
import com.tngtech.archunit.core.domain.JavaClasses;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Compare declarations, not filenames: a compilation unit may declare several types. */
final class SourceCoverage {
    private SourceCoverage() { }

    static Map<String, Path> check(JavaClasses imported, Path manifest) throws Exception {
        var sources = new HashMap<String, Path>();
        var compiler = ToolProvider.getSystemJavaCompiler();
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var manager = compiler.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8)) {
            for (String line : Files.readAllLines(manifest, StandardCharsets.UTF_8)) {
                String[] entry = line.split("\t", 2);
                assertTrue(entry.length == 2, "Invalid source manifest entry: " + line);
                Path source = Path.of(entry[1]);
                assertTrue(Files.isRegularFile(source), "Missing production source: " + source);
                var task = (JavacTask) compiler.getTask(null, manager, diagnostics,
                        List.of("-proc:none"), null, manager.getJavaFileObjectsFromPaths(List.of(source)));
                for (var unit : task.parse()) {
                    String packageName = unit.getPackageName() == null ? "" : unit.getPackageName().toString();
                    assertTrue(packageName.equals(entry[0]) || packageName.startsWith(entry[0] + "."),
                            "Source outside its service base package: " + source);
                    for (var declaration : unit.getTypeDecls()) {
                        if (declaration instanceof ClassTree type) {
                            String name = packageName + "." + type.getSimpleName();
                            assertTrue(imported.contain(name),
                                    "Uncompiled production declaration: " + name + " in " + source);
                            sources.put(name, source);
                        }
                    }
                    if (!unit.getPackageAnnotations().isEmpty()) {
                        assertTrue(imported.contain(packageName + ".package-info"),
                                "Uncompiled package annotations: " + source);
                        sources.put(packageName + ".package-info", source);
                    }
                }
            }
        }
        assertTrue(diagnostics.getDiagnostics().stream().noneMatch(d -> d.getKind() == Diagnostic.Kind.ERROR),
                "Cannot parse production sources: " + diagnostics.getDiagnostics());
        return Map.copyOf(sources);
    }
}
