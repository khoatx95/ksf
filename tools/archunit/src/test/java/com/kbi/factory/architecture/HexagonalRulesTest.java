package com.kbi.factory.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.tools.ToolProvider;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HexagonalRulesTest {
    @TempDir
    Path temporary;

    @Test
    void acceptsACompleteHexagonAndIndependentServices() throws Exception {
        var classes = compile(Map.of(
                "sample.app.domain.model.Event", "public record Event(String value) {}",
                "sample.app.application.model.Command", "public record Command(String value) {}",
                "sample.app.application.port.in.Ingest", "public interface Ingest { void ingest(sample.app.application.model.Command command); }",
                "sample.app.application.port.out.Store", "public interface Store { void save(sample.app.domain.model.Event event); }",
                "sample.app.application.service.IngestService", """
                    public class IngestService implements sample.app.application.port.in.Ingest {
                        private final sample.app.application.port.out.Store store;
                        public IngestService(sample.app.application.port.out.Store store) { this.store = store; }
                        public void ingest(sample.app.application.model.Command command) {
                            store.save(new sample.app.domain.model.Event(command.value()));
                        }
                    }
                    """,
                "sample.app.adapter.in.web.Controller", """
                    public class Controller {
                        sample.app.application.port.in.Ingest useCase;
                        void receive(String value) { useCase.ingest(new sample.app.application.model.Command(value)); }
                    }
                    """,
                "sample.app.adapter.out.persistence.StoreAdapter", """
                    public class StoreAdapter implements sample.app.application.port.out.Store {
                        public void save(sample.app.domain.model.Event event) {}
                    }
                    """,
                "sample.app.bootstrap.Application", """
                    public class Application {
                        Object assemble() {
                            return new sample.app.application.service.IngestService(
                                new sample.app.adapter.out.persistence.StoreAdapter());
                        }
                    }
                    """,
                "sample.other.domain.model.Other", "public class Other {}"
        ));
        HexagonalRules.check(classes, List.of("sample.app", "sample.other"));
    }

    @ParameterizedTest
    @CsvSource({
            "domain.model, application.service",
            "domain.model, adapter.out.persistence",
            "application.model, application.service",
            "application.port.in, application.port.out",
            "application.port.out, application.service",
            "application.service, adapter.out.persistence",
            "adapter.in.web, application.service",
            "adapter.in.web, application.port.out",
            "adapter.in.web, adapter.out.persistence",
            "adapter.out.persistence, application.port.in",
            "domain.model, bootstrap",
            "adapter.in.web, adapter.in.messaging",
            "adapter.out.persistence, adapter.out.client"
    })
    void rejectsForbiddenDependencies(String from, String to) throws Exception {
        String originKind = from.startsWith("application.port.") ? "interface" : "class";
        String targetKind = to.startsWith("application.port.") ? "interface" : "class";
        var classes = compile(Map.of(
                "sample.app." + from + ".Origin", "public " + originKind
                        + " Origin { sample.app." + to + ".Target value = null; }",
                "sample.app." + to + ".Target", "public " + targetKind + " Target {}"));
        AssertionError error = assertThrows(AssertionError.class,
                () -> HexagonalRules.check(classes, List.of("sample.app")));
        assertTrue(error.getMessage().contains("dependency"), error.getMessage());
        assertTrue(error.getMessage().contains("Origin"), error.getMessage());
        assertTrue(error.getMessage().matches("(?s).*\\[ARCH-(DEPENDENCY-DIRECTION|BOOTSTRAP-ISOLATION|ADAPTER-SEPARATION)\\].*"),
                error.getMessage());
    }

    @ParameterizedTest
    @CsvSource({
            "domain.model, java.sql.Connection",
            "application.model, java.net.http.HttpClient",
            "application.port.in, java.sql.Connection"
    })
    void rejectsTechnicalTypesIncludingGenericPortSignatures(String role, String technicalType) throws Exception {
        String body = role.startsWith("application.port.")
                ? "public interface Origin { java.util.List<" + technicalType + "> execute(); }"
                : "public class Origin { java.util.List<" + technicalType + "> value; }";
        var classes = compile(Map.of("sample.app." + role + ".Origin", body));
        AssertionError error = assertThrows(AssertionError.class,
                () -> HexagonalRules.check(classes, List.of("sample.app")));
        assertTrue(error.getMessage().contains("[" + HexagonalRules.CORE_INDEPENDENCE + "] Framework/persistence/"
                + "transport dependency in core"), error.getMessage());
    }

    // Namespaces added for the architecture test catalog (ARCH-FW-005, ARCH-FW-007; DEC-006).
    @ParameterizedTest
    @ValueSource(strings = {"org.redisson.api.RedissonClient", "tools.jackson.databind.ObjectMapper",
            "com.google.gson.Gson", "jakarta.json.JsonObject", "javax.json.JsonObject"})
    void rejectsCacheAndSerializationLibrariesInCore(String library) throws Exception {
        var classes = compile(Map.of(
                library, "public class " + library.substring(library.lastIndexOf('.') + 1) + " {}",
                "sample.app.domain.model.Origin", "public class Origin { " + library + " value; }"));
        AssertionError error = assertThrows(AssertionError.class,
                () -> HexagonalRules.check(classes, List.of("sample.app")));
        assertTrue(error.getMessage().contains("[" + HexagonalRules.CORE_INDEPENDENCE + "]")
                && error.getMessage().contains(library), error.getMessage());
    }

    @Test
    void rejectsFrameworkAnnotationsWithoutImportingLibraryClassesAsApplicationCode() throws Exception {
        var classes = compile(Map.of(
                "org.springframework.stereotype.Service", "public @interface Service {}",
                "sample.app.application.service.Origin",
                "@org.springframework.stereotype.Service public class Origin {}"));
        assertThrows(AssertionError.class, () -> HexagonalRules.check(classes, List.of("sample.app")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "java.nio.file.Files.writeString(java.nio.file.Path.of(\"file\"), \"value\");",
            "new java.io.FileWriter(\"file\").close();",
            "new java.net.Socket(\"localhost\", 80).close();",
            "java.nio.file.Path.of(\"file\").toRealPath();",
            "new java.net.URI(\"https://example.com\").toURL().openStream();",
            "new java.io.File(\"file\").delete();",
            "java.util.function.Predicate<java.io.File> deletion = java.io.File::delete;"
    })
    void rejectsInfrastructureIoInCore(String operation) throws Exception {
        var classes = compile(Map.of("sample.app.domain.model.Invoice",
                "public class Invoice { void persist() throws Exception { " + operation + " } }"));
        assertThrows(AssertionError.class, () -> HexagonalRules.check(classes, List.of("sample.app")));
    }

    @Test
    void permitsValueTypesAndInMemoryIoInCoreAndFileIoInAdapters() throws Exception {
        var classes = compile(Map.of(
                "sample.app.domain.model.Location", """
                    public class Location {
                        java.nio.file.Path path; java.net.URI uri;
                        String name() { return path.getFileName().toString(); }
                        Object bytes() { return new java.io.ByteArrayInputStream(new byte[0]); }
                    }
                    """,
                "sample.app.adapter.out.persistence.Storage", """
                    public class Storage {
                        void save(java.nio.file.Path file) throws Exception {
                            java.nio.file.Files.writeString(file, "value");
                        }
                    }
                    """));
        HexagonalRules.check(classes, List.of("sample.app"));
    }

    @Test
    void rejectsCrossServiceImplementationReferences() throws Exception {
        var classes = compile(Map.of(
                "sample.app.adapter.out.client.Origin", "public class Origin { sample.other.domain.model.Other value; }",
                "sample.other.domain.model.Other", "public class Other {}"));
        AssertionError error = assertThrows(AssertionError.class,
                () -> HexagonalRules.check(classes, List.of("sample.app", "sample.other")));
        assertTrue(error.getMessage().contains("[" + HexagonalRules.SERVICE_ISOLATION
                + "] Cross-service implementation dependency"), error.getMessage());
    }

    @Test
    void rejectsClassesInUnrecognizedPackages() throws Exception {
        var classes = compile(Map.of("sample.app.common.Utility", "public class Utility {}"));
        assertThrows(AssertionError.class, () -> HexagonalRules.check(classes, List.of("sample.app")));
    }

    @Test
    void rejectsConcretePortContracts() throws Exception {
        var classes = compile(Map.of("sample.app.application.port.in.UseCase", "public class UseCase {}"));
        assertThrows(AssertionError.class, () -> HexagonalRules.check(classes, List.of("sample.app")));
    }

    @Test
    void rejectsMissingIncorrectAndOverlappingServiceScopes() throws Exception {
        var classes = compile(Map.of("sample.app.domain.model.Event", "public class Event {}"));
        assertThrows(IllegalArgumentException.class, () -> HexagonalRules.check(classes, List.of()));
        assertThrows(IllegalArgumentException.class, () -> HexagonalRules.check(classes, List.of("missing.app")));
        assertThrows(IllegalArgumentException.class,
                () -> HexagonalRules.check(classes, List.of("sample.app", "sample.app.domain")));
        var empty = new ClassFileImporter().importPaths(temporary.resolve("empty"));
        assertThrows(IllegalArgumentException.class, () -> HexagonalRules.check(empty, List.of("sample.app")));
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
                arguments.toArray(String[]::new)), "Architecture fixtures must compile");
        return new ClassFileImporter().importPaths(output.resolve("sample"));
    }
}
