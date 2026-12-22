package com.kbi.factory.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackageCyclesTest {
    @TempDir
    Path temporary;

    @Test
    void acceptsAcyclicPackagesAndMutualReferencesWithinOnePackage() throws Exception {
        var result = PackageCycles.evaluate(compile(Map.of(
                "sample.app.domain.model.order.Order", "public class Order { Line line; sample.app.domain.model.customer.Customer customer; }",
                "sample.app.domain.model.order.Line", "public class Line { Order order; }",
                "sample.app.domain.model.customer.Customer", "public class Customer { String name; }")),
                List.of("sample.app"));
        assertFalse(result.hasViolation(), () -> result.getFailureReport().toString());
    }

    @Test
    void rejectsATwoPackageCycleOnBothSides() throws Exception {
        String report = violations(Map.of(
                "sample.app.domain.model.order.Order", "public class Order { sample.app.domain.model.customer.Customer customer; }",
                "sample.app.domain.model.customer.Customer", "public class Customer { sample.app.domain.model.order.Order[] orders; }"));
        assertEquals(2, count(report, "[" + PackageCycles.NO_PACKAGE_CYCLES + "]"), report);
        assertTrue(report.contains("Order depends on package sample.app.domain.model.customer"), report);
        assertTrue(report.contains("Customer depends on package sample.app.domain.model.order"), report);
    }

    @Test
    void rejectsALongerCycleThroughMethodSignatures() throws Exception {
        String report = violations(Map.of(
                "sample.app.adapter.in.web.a.A", "public class A { void call(sample.app.adapter.in.web.b.B b) { } }",
                "sample.app.adapter.in.web.b.B", "public class B { sample.app.adapter.in.web.c.C create() { return null; } }",
                "sample.app.adapter.in.web.c.C", "public class C { Object use() { return new sample.app.adapter.in.web.a.A(); } }",
                "sample.app.adapter.in.web.d.D", "public class D { sample.app.adapter.in.web.a.A a; }"));
        assertEquals(3, count(report, "[" + PackageCycles.NO_PACKAGE_CYCLES + "]"), report);
        assertFalse(report.contains("web.d.D depends"), "A package that only points into a cycle is not part of it");
    }

    @Test
    void ignoresDependenciesAcrossServicesAndClassesOutsideServices() throws Exception {
        var result = PackageCycles.evaluate(compile(Map.of(
                "sample.app.domain.Order", "public class Order { other.app.domain.Bill bill; }",
                "other.app.domain.Bill", "public class Bill { sample.app.domain.Order order; }",
                "sample.generated.x.X", "public class X { sample.generated.y.Y y; }",
                "sample.generated.y.Y", "public class Y { sample.generated.x.X x; }")),
                List.of("sample.app", "other.app"));
        assertFalse(result.hasViolation(), () -> result.getFailureReport().toString());
    }

    @Test
    void findsStronglyConnectedComponents() {
        var cycles = PackageCycles.cycles(Map.of(
                "a", Set.of("b"), "b", Set.of("c"), "c", Set.of("a", "d"), "d", Set.of(), "e", Set.of("e")));
        assertEquals(Set.of("a", "b", "c"), cycles.get("a"));
        assertEquals(3, cycles.size(), "Self-references and packages outside a cycle are not cycles");
    }

    private String violations(Map<String, String> sources) throws Exception {
        var result = PackageCycles.evaluate(compile(sources), List.of("sample.app"));
        assertTrue(result.hasViolation(), "Expected violations");
        return result.getFailureReport().toString();
    }

    private JavaClasses compile(Map<String, String> sources) throws Exception {
        Path output = Files.createDirectories(temporary.resolve("classes"));
        var arguments = new ArrayList<>(List.of("--release", "21", "-d", output.toString()));
        for (var source : sources.entrySet()) {
            Path file = temporary.resolve("src/" + source.getKey().replace('.', '/') + ".java");
            Files.createDirectories(file.getParent());
            String packageName = source.getKey().substring(0, source.getKey().lastIndexOf('.'));
            Files.writeString(file, "package " + packageName + ";\n" + source.getValue());
            arguments.add(file.toString());
        }
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null,
                arguments.toArray(String[]::new)), "Cycle fixtures must compile");
        return new ClassFileImporter().importPaths(output);
    }

    private static int count(String text, String part) {
        int count = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + part.length())) {
            count++;
        }
        return count;
    }
}
