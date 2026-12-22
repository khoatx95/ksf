package com.kbi.factory.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrincipleRulesTest {
    /** Stand-ins with the real annotation names, so fixtures compile without Spring or Jakarta. */
    private static final Map<String, String> ANNOTATIONS = Map.ofEntries(
            Map.entry("org.springframework.beans.factory.annotation.Autowired", annotation("Autowired")),
            Map.entry("org.springframework.beans.factory.annotation.Value", annotation("Value")),
            Map.entry("jakarta.inject.Inject", annotation("Inject")),
            Map.entry("org.springframework.web.bind.annotation.RestControllerAdvice", annotation("RestControllerAdvice")),
            Map.entry("org.springframework.web.bind.annotation.ExceptionHandler", annotation("ExceptionHandler")),
            Map.entry("org.springframework.context.annotation.Profile", annotation("Profile")),
            Map.entry("org.springframework.web.context.annotation.SessionScope", annotation("SessionScope")),
            Map.entry("jakarta.servlet.http.HttpSession", "public interface HttpSession { Object getAttribute(String name); }"),
            Map.entry("org.springframework.data.domain.Pageable", "public interface Pageable {}"),
            Map.entry("org.springframework.data.domain.Limit", "public interface Limit {}"),
            Map.entry("org.springframework.data.repository.CrudRepository", "public interface CrudRepository<T, I> {"
                    + " Iterable<T> findAll(); Iterable<T> findAll(org.springframework.data.domain.Pageable page); }"));

    @TempDir
    Path temporary;

    @Test
    void acceptsConstructorInjectionEncapsulatedStateAndAdviceInAnInboundAdapter() throws Exception {
        var result = PrincipleRules.evaluate(compile(Map.of(
                "sample.app.application.service.Service", """
                    public class Service {
                        public static final int LIMIT = 10;
                        private final Runnable dependency;
                        public Service(Runnable dependency) { this.dependency = dependency; }
                    }
                    """,
                "sample.app.domain.model.Money", "public record Money(long cents) {}",
                "sample.app.domain.model.Currency", "public enum Currency { EUR, USD }",
                "sample.app.adapter.in.web.ErrorHandling", """
                    @org.springframework.web.bind.annotation.RestControllerAdvice
                    public class ErrorHandling {
                        @org.springframework.web.bind.annotation.ExceptionHandler
                        String handle(IllegalArgumentException error) { return error.getMessage(); }
                    }
                    """)), List.of("sample.app"));
        assertFalse(result.hasViolation(), () -> result.getFailureReport().toString());
    }

    @Test
    void rejectsFieldAndMethodInjection() throws Exception {
        String report = violations(Map.of("sample.app.adapter.out.persistence.Store", """
                public class Store {
                    @org.springframework.beans.factory.annotation.Autowired private Runnable field;
                    @jakarta.inject.Inject private Runnable other;
                    @org.springframework.beans.factory.annotation.Value private String url;
                    @org.springframework.beans.factory.annotation.Autowired void set(Runnable value) { }
                }
                """));
        assertEquals(4, count(report, "[" + PrincipleRules.EXPLICIT_DEPENDENCIES + "]"), report);
        assertTrue(report.contains("Field injection") && report.contains("Method injection"), report);
    }

    @Test
    void rejectsPublicMutableFields() throws Exception {
        String report = violations(Map.of("sample.app.domain.model.Order", """
                public class Order {
                    public int quantity;
                    public static String lastId;
                    public final int fixed = 1;
                }
                """));
        assertEquals(2, count(report, "[" + PrincipleRules.ENCAPSULATION + "]"), report);
        assertTrue(report.contains("Order.quantity") && report.contains("Order.lastId"), report);
    }

    @Test
    void rejectsExceptionHandlersOutsideAdviceAndAdviceOutsideInboundAdapters() throws Exception {
        String report = violations(Map.of(
                "sample.app.adapter.in.web.OrderController", """
                    public class OrderController {
                        @org.springframework.web.bind.annotation.ExceptionHandler
                        String handle(RuntimeException error) { return "x"; }
                    }
                    """,
                "sample.app.bootstrap.GlobalErrors", """
                    @org.springframework.web.bind.annotation.RestControllerAdvice
                    public class GlobalErrors { }
                    """));
        assertEquals(2, count(report, "[" + PrincipleRules.CONSISTENT_ERROR_HANDLING + "]"), report);
        assertTrue(report.contains("outside a @RestControllerAdvice") && report.contains("inbound adapter"), report);
    }

    @Test
    void acceptsBoundedQueriesAndNoProfiles() throws Exception {
        var result = PrincipleRules.evaluate(compile(Map.of(
                "sample.app.adapter.out.persistence.OrderRepository", """
                    public interface OrderRepository extends org.springframework.data.repository.CrudRepository<String, Long> {
                        java.util.List<String> findByStatus(String status, org.springframework.data.domain.Pageable page);
                        java.util.List<String> findTop10ByStatus(String status);
                        java.util.stream.Stream<String> findByCustomer(String c, org.springframework.data.domain.Limit l);
                        java.util.Optional<String> findByCode(String code);
                    }
                    """,
                "sample.app.adapter.out.persistence.OrderStore", """
                    public class OrderStore {
                        private final OrderRepository orders;
                        OrderStore(OrderRepository orders) { this.orders = orders; }
                        Iterable<String> page(org.springframework.data.domain.Pageable p) { return orders.findAll(p); }
                    }
                    """)), List.of("sample.app"));
        assertFalse(result.hasViolation(), () -> result.getFailureReport().toString());
    }

    @Test
    void rejectsUnboundedQueriesAndProfiles() throws Exception {
        String report = violations(Map.of(
                "sample.app.adapter.out.persistence.OrderRepository", """
                    public interface OrderRepository extends org.springframework.data.repository.CrudRepository<String, Long> {
                        java.util.List<String> findByStatus(String status);
                        java.util.stream.Stream<String> streamByCustomer(String customer);
                    }
                    """,
                "sample.app.adapter.out.persistence.OrderStore", """
                    public class OrderStore {
                        private final OrderRepository orders;
                        OrderStore(OrderRepository orders) { this.orders = orders; }
                        Iterable<String> all() { return orders.findAll(); }
                    }
                    """,
                "sample.app.bootstrap.LocalConfig", """
                    @org.springframework.context.annotation.Profile
                    public class LocalConfig {
                        @org.springframework.context.annotation.Profile Object local() { return null; }
                    }
                    """));
        assertEquals(3, count(report, "[" + PrincipleRules.BOUNDED_QUERIES + "]"), report);
        assertTrue(report.contains("findByStatus") && report.contains("streamByCustomer")
                && report.contains("Unbounded findAll"), report);
        assertEquals(1, count(report, "[" + PrincipleRules.NO_PROFILES + "]"), report);
    }

    @Test
    void rejectsHttpSessionState() throws Exception {
        String report = violations(Map.of(
                "sample.app.adapter.in.web.CartController", """
                    public class CartController {
                        Object cart(jakarta.servlet.http.HttpSession session) { return session.getAttribute("cart"); }
                    }
                    """,
                "sample.app.bootstrap.CartConfig", """
                    public class CartConfig {
                        @org.springframework.web.context.annotation.SessionScope Object cart() { return new Object(); }
                    }
                    """));
        assertEquals(2, count(report, "[" + PrincipleRules.STATELESS + "]"), report);
    }

    @Test
    void allowsExceptionAndFrameworkInheritanceButNotBetweenServiceClasses() throws Exception {
        var allowed = PrincipleRules.evaluate(compile(Map.of(
                "sample.app.domain.DomainException", "public class DomainException extends RuntimeException { }",
                "sample.app.domain.OrderNotFound", "public class OrderNotFound extends DomainException { }",
                "sample.app.adapter.in.web.Filter", "public class Filter extends java.io.FilterInputStream {"
                        + " Filter() { super(null); } }")), List.of("sample.app"));
        assertFalse(allowed.hasViolation(), () -> allowed.getFailureReport().toString());

        String report = violations(Map.of(
                "sample.app.application.BaseService", "public abstract class BaseService { }",
                "sample.app.application.OrderService", "public class OrderService extends BaseService { }"));
        assertEquals(1, count(report, "[" + PrincipleRules.COMPOSITION + "]"), report);
        assertTrue(report.contains("OrderService extends sample.app.application.BaseService"), report);
    }

    @Test
    void ignoresClassesOutsideTheConfiguredServices() throws Exception {
        var result = PrincipleRules.evaluate(compile(Map.of(
                "sample.generated.Legacy", "public class Legacy { public int open; }")), List.of("sample.app"));
        assertFalse(result.hasViolation(), () -> result.getFailureReport().toString());
    }

    private String violations(Map<String, String> sources) throws Exception {
        var result = PrincipleRules.evaluate(compile(sources), List.of("sample.app"));
        assertTrue(result.hasViolation(), "Expected violations");
        return result.getFailureReport().toString();
    }

    private JavaClasses compile(Map<String, String> sources) throws Exception {
        var all = new HashMap<>(ANNOTATIONS);
        all.putAll(sources);
        Path output = Files.createDirectories(temporary.resolve("classes"));
        var arguments = new ArrayList<>(List.of("--release", "21", "-d", output.toString()));
        for (var source : all.entrySet()) {
            Path file = temporary.resolve("src/" + source.getKey().replace('.', '/') + ".java");
            Files.createDirectories(file.getParent());
            String packageName = source.getKey().substring(0, source.getKey().lastIndexOf('.'));
            Files.writeString(file, "package " + packageName + ";\n" + source.getValue());
            arguments.add(file.toString());
        }
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null,
                arguments.toArray(String[]::new)), "Principle fixtures must compile");
        return new ClassFileImporter().importPaths(output);
    }

    private static String annotation(String name) {
        return "@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME) public @interface "
                + name + " {}";
    }

    private static int count(String text, String part) {
        int count = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + part.length())) {
            count++;
        }
        return count;
    }
}
