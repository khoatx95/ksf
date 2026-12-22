package com.kbi.factory.architecture;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ApplicationArchitectureTest {
    @Test
    void productionClassesRespectHexagonalResponsibilities() throws Exception {
        String packages = System.getProperty("architecture.basePackages", "");
        String directories = System.getProperty("architecture.classDirectories", "");
        assumeTrue(!packages.isBlank() || !directories.isBlank(),
                "No application inputs supplied; only rule regression tests were requested");
        assertTrue(!packages.isBlank() && !directories.isBlank(), "Both application inputs are required");
        var paths = Arrays.stream(directories.split(Pattern.quote(File.pathSeparator)))
                .map(Path::of).toList();
        var classNames = new HashSet<String>();
        for (Path path : paths) {
            assertTrue(Files.isDirectory(path), "Missing production class directory: " + path);
            try (var files = Files.walk(path)) {
                var classes = files.filter(p -> p.toString().endsWith(".class")).toList();
                assertTrue(!classes.isEmpty(), "Empty production class directory: " + path);
                for (Path type : classes) {
                    String name = path.relativize(type).toString();
                    assertTrue(classNames.add(name), "Duplicate production class: " + name);
                }
            }
        }
        var imported = new ClassFileImporter().importPaths(paths);
        assertTrue(imported.size() == classNames.size(), "Not all production class files were imported");
        String manifest = System.getProperty("architecture.sourceManifest", "");
        assertTrue(!manifest.isBlank(), "Source manifest required; use scripts/check-architecture.sh");
        var sources = SourceCoverage.check(imported, Path.of(manifest));
        var basePackages = Arrays.asList(packages.split(","));
        var result = HexagonalRules.evaluate(imported, basePackages);
        // Package cycles (DEC-003), code implementation principles, pattern rules (DEC-005) and Spring component
        // rules (DEC-006) share the report and the failure.
        result.add(PackageCycles.evaluate(imported, basePackages));
        result.add(PrincipleRules.evaluate(imported, basePackages));
        result.add(PatternRules.evaluate(imported, basePackages));
        result.add(ComponentRules.evaluate(imported, basePackages));
        String report = System.getProperty("architecture.reportFile", "");
        if (!report.isBlank()) {
            ArchitectureReport.write(result, sources, Path.of(report));
        }
        assertTrue(!result.hasViolation(), () -> result.getFailureReport().toString());
    }
}
