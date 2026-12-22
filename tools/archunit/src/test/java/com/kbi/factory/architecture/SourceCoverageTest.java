package com.kbi.factory.architecture;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SourceCoverageTest {
    @TempDir
    Path temporary;

    @Test
    void reportMapsNestedAndSecondaryTopLevelViolationsToTheirActualSource() throws Exception {
        Path source = temporary.resolve("DifferentFilename.java");
        Files.writeString(source, """
                package example.app.domain.model;
                class First { static class Nested { java.sql.Connection database; } }
                class Second { java.sql.Connection database; }
                """);
        Path output = Files.createDirectories(temporary.resolve("classes"));
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-d", output.toString(), source.toString()));
        Path manifest = temporary.resolve("manifest.txt");
        Files.writeString(manifest, "example.app\t" + source);
        var imported = new ClassFileImporter().importPaths(output);
        var sources = SourceCoverage.check(imported, manifest);
        var result = HexagonalRules.evaluate(imported, List.of("example.app"));
        assertTrue(result.hasViolation());
        Path report = temporary.resolve("report.xml");
        ArchitectureReport.write(result, sources, report);
        var findings = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(report.toFile()).getElementsByTagName("violation");
        assertEquals(2, findings.getLength());
        for (int i = 0; i < findings.getLength(); i++) {
            assertEquals(source.toString(), findings.item(i).getAttributes().getNamedItem("file").getNodeValue());
        }
    }

    @Test
    void handlesMultipleTopLevelTypesNestedTypesAndRecordsWithoutFilenameGuessing() throws Exception {
        Path source = temporary.resolve("DifferentFilename.java");
        Files.writeString(source, """
                package example.app.domain.model;
                class First { static class Nested {} }
                record Second(String value) {}
                interface Third {}
                """);
        Path output = Files.createDirectories(temporary.resolve("classes"));
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-d", output.toString(), source.toString()));
        Path manifest = temporary.resolve("manifest.txt");
        Files.writeString(manifest, "example.app\t" + source);
        SourceCoverage.check(new ClassFileImporter().importPaths(output), manifest);
        Files.delete(output.resolve("example/app/domain/model/Second.class"));
        assertThrows(AssertionError.class,
                () -> SourceCoverage.check(new ClassFileImporter().importPaths(output), manifest));
    }
}
