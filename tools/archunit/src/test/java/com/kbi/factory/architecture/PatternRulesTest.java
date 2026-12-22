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

class PatternRulesTest {
    /** Stand-ins with the real names, so fixtures compile without Spring, Jakarta or Hibernate. */
    private static final Map<String, String> STAND_INS = Map.ofEntries(
            Map.entry("org.springframework.stereotype.Component", annotation("Component")),
            Map.entry("org.springframework.stereotype.Service", annotation("Service")),
            Map.entry("org.springframework.web.bind.annotation.RestController", annotation("RestController")),
            Map.entry("org.springframework.context.annotation.Configuration", annotation("Configuration")),
            Map.entry("org.springframework.context.annotation.Scope", annotation("Scope")),
            Map.entry("org.springframework.boot.context.properties.ConfigurationProperties",
                    annotation("ConfigurationProperties")),
            Map.entry("jakarta.persistence.Entity", annotation("Entity")),
            Map.entry("org.hibernate.validator.constraints.Length", annotation("Length")),
            Map.entry("org.springframework.data.repository.CrudRepository", "public interface CrudRepository<T, I> {}"),
            Map.entry("org.springframework.data.domain.Pageable", "public interface Pageable {}"),
            Map.entry("jakarta.persistence.LockModeType",
                    "public enum LockModeType { PESSIMISTIC_READ, PESSIMISTIC_WRITE, OPTIMISTIC, NONE }"),
            Map.entry("jakarta.persistence.QueryHint", "@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy"
                    + ".RUNTIME) public @interface QueryHint { String name(); String value(); }"),
            Map.entry("org.springframework.data.jpa.repository.Lock", "@java.lang.annotation.Retention(java.lang.annotation"
                    + ".RetentionPolicy.RUNTIME) public @interface Lock { jakarta.persistence.LockModeType value(); }"),
            Map.entry("org.springframework.data.jpa.repository.QueryHints", "@java.lang.annotation.Retention(java.lang"
                    + ".annotation.RetentionPolicy.RUNTIME) public @interface QueryHints { jakarta.persistence.QueryHint[]"
                    + " value() default {}; }"));

    @TempDir
    Path temporary;

    @Test
    void acceptsImplementedPortsPersistenceInOutboundAdaptersAndStatelessBeans() throws Exception {
        var result = PatternRules.evaluate(compile(Map.of(
                "sample.app.application.port.in.PlaceOrder", "public interface PlaceOrder { void place(); }",
                "sample.app.application.port.in.CancelOrder",
                "public interface CancelOrder extends PlaceOrder { void cancel(); }",
                "sample.app.application.port.out.OrderStore", "public interface OrderStore { void save(); }",
                "sample.app.application.service.OrderService", """
                    public final class OrderService implements sample.app.application.port.in.CancelOrder {
                        private final sample.app.application.port.out.OrderStore store;
                        public OrderService(sample.app.application.port.out.OrderStore store) { this.store = store; }
                        public void place() { store.save(); }
                        public void cancel() { }
                    }
                    """,
                "sample.app.adapter.out.persistence.OrderEntity",
                "@jakarta.persistence.Entity public class OrderEntity { private long id; }",
                "sample.app.adapter.out.persistence.JpaOrderStore", """
                    @org.springframework.stereotype.Component
                    public class JpaOrderStore implements sample.app.application.port.out.OrderStore,
                            org.springframework.data.repository.CrudRepository<OrderEntity, Long> {
                        private static int created;
                        public void save() { }
                    }
                    """,
                "sample.app.adapter.in.web.OrderController", """
                    @org.springframework.web.bind.annotation.RestController
                    public class OrderController {
                        private final sample.app.application.port.in.PlaceOrder placeOrder;
                        public OrderController(sample.app.application.port.in.PlaceOrder placeOrder) {
                            this.placeOrder = placeOrder;
                        }
                        public void list(org.springframework.data.domain.Pageable page,
                                         @org.hibernate.validator.constraints.Length String name) { }
                    }
                    """,
                "sample.app.bootstrap.RequestState", """
                    @org.springframework.stereotype.Component
                    @org.springframework.context.annotation.Scope
                    public class RequestState { private String user; }
                    """,
                "sample.app.bootstrap.Limits", """
                    @org.springframework.boot.context.properties.ConfigurationProperties
                    @org.springframework.stereotype.Component
                    public class Limits { private int max; }
                    """)), List.of("sample.app"));
        assertFalse(result.hasViolation(), () -> result.getFailureReport().toString());
    }

    @Test
    void rejectsPersistenceInInboundAdapters() throws Exception {
        String report = violations(Map.of(
                "sample.app.adapter.in.web.OrderRow",
                "@jakarta.persistence.Entity public class OrderRow { private long id; }",
                "sample.app.adapter.in.web.Reports", """
                    public class Reports {
                        private final org.springframework.data.repository.CrudRepository<OrderRow, Long> rows;
                        public Reports(org.springframework.data.repository.CrudRepository<OrderRow, Long> rows) {
                            this.rows = rows;
                        }
                        public java.sql.Timestamp at() { return null; }
                    }
                    """));
        assertTrue(count(report, "[" + PatternRules.PERSISTENCE_ADAPTER + "]") >= 3, report);
        assertTrue(report.contains("OrderRow") && report.contains("CrudRepository") && report.contains("java.sql"),
                report);
    }

    @Test
    void rejectsPortsWithoutAnImplementationInTheOwningLayer() throws Exception {
        String report = violations(Map.of(
                "sample.app.application.port.in.PlaceOrder", "public interface PlaceOrder { void place(); }",
                "sample.app.application.port.out.OrderStore", "public interface OrderStore { void save(); }",
                "sample.app.application.port.out.Clock", "public interface Clock { long now(); }",
                // Implemented in the wrong layer, or only abstractly: neither counts.
                "sample.app.adapter.in.web.PlaceOrderHandler", """
                    public class PlaceOrderHandler implements sample.app.application.port.in.PlaceOrder {
                        public void place() { }
                    }
                    """,
                "sample.app.adapter.out.persistence.BaseStore", """
                    public abstract class BaseStore implements sample.app.application.port.out.OrderStore { }
                    """,
                "sample.app.bootstrap.Wiring", """
                    public class Wiring {
                        sample.app.application.port.out.Clock clock() { return System::currentTimeMillis; }
                    }
                    """));
        assertEquals(3, count(report, "[" + PatternRules.PORT_IMPLEMENTATIONS + "]"), report);
        assertTrue(report.contains("in application.service: sample.app.application.port.in.PlaceOrder"), report);
        assertTrue(report.contains("in adapter.out: sample.app.application.port.out.OrderStore"), report);
        assertTrue(report.contains("in adapter.out: sample.app.application.port.out.Clock"), report);
    }

    @Test
    void matchesPortImplementationsWithinEachService() throws Exception {
        var result = PatternRules.evaluate(compile(Map.of(
                "sample.one.application.port.out.Store", "public interface Store { }",
                "sample.two.adapter.out.db.StoreAdapter",
                "public class StoreAdapter implements sample.one.application.port.out.Store { }")),
                List.of("sample.one", "sample.two"));
        assertTrue(result.hasViolation(), "An implementation in another service must not count");
        assertTrue(result.getFailureReport().toString().contains("sample.one.application.port.out.Store"));
    }

    @Test
    void acceptsPessimisticLocksWithATimeoutAndOtherLocks() throws Exception {
        var result = PatternRules.evaluate(compile(Map.of(
                "sample.app.adapter.out.persistence.OrderRepository", """
                    public interface OrderRepository {
                        @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
                        @org.springframework.data.jpa.repository.QueryHints(@jakarta.persistence.QueryHint(
                                name = "jakarta.persistence.lock.timeout", value = "5000"))
                        Object findForUpdate(long id);
                        @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.OPTIMISTIC)
                        Object findVersioned(long id);
                    }
                    """,
                "sample.app.adapter.out.persistence.OrderStore", "public class OrderStore { }")), List.of("sample.app"));
        assertFalse(result.hasViolation(), () -> result.getFailureReport().toString());
    }

    @Test
    void rejectsPessimisticLocksWithoutATimeout() throws Exception {
        var result = PatternRules.evaluate(compile(Map.of(
                "sample.app.adapter.out.persistence.OrderRepository", """
                    public interface OrderRepository {
                        @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
                        Object findForUpdate(long id);
                        @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_READ)
                        @org.springframework.data.jpa.repository.QueryHints(@jakarta.persistence.QueryHint(
                                name = "jakarta.persistence.query.timeout", value = "5000"))
                        Object findShared(long id);
                    }
                    """)), List.of("sample.app"));
        String report = result.getFailureReport().toString();
        assertEquals(2, count(report, "[" + PatternRules.LOCK_TIMEOUT + "]"), report);
        assertTrue(report.contains("findForUpdate") && report.contains("findShared"), report);
    }

    @Test
    void rejectsMutableFieldsInSingletonBeans() throws Exception {
        String report = violations(Map.of(
                "sample.app.adapter.in.web.Counter", """
                    @org.springframework.web.bind.annotation.RestController
                    public class Counter { private int count; private final int limit = 3; }
                    """,
                "sample.app.bootstrap.Settings", """
                    @org.springframework.context.annotation.Configuration
                    public class Settings { private String cached; }
                    """,
                "sample.app.adapter.out.cache.Plain", "public class Plain { private int mutableButNotABean; }"));
        assertEquals(2, count(report, "[" + PatternRules.STATELESS_SINGLETON + "]"), report);
        assertTrue(report.contains("Counter.count") && report.contains("Settings.cached"), report);
        assertFalse(report.contains("Counter.limit") || report.contains("Plain"), report);
    }

    @Test
    void ignoresClassesOutsideTheConfiguredServices() throws Exception {
        var result = PatternRules.evaluate(compile(Map.of(
                "sample.generated.Legacy", "@org.springframework.stereotype.Service public class Legacy { int x; }")),
                List.of("sample.app"));
        assertFalse(result.hasViolation(), () -> result.getFailureReport().toString());
    }

    private String violations(Map<String, String> sources) throws Exception {
        var result = PatternRules.evaluate(compile(sources), List.of("sample.app"));
        assertTrue(result.hasViolation(), "Expected violations");
        return result.getFailureReport().toString();
    }

    private JavaClasses compile(Map<String, String> sources) throws Exception {
        var all = new HashMap<>(STAND_INS);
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
                arguments.toArray(String[]::new)), "Pattern fixtures must compile");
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
