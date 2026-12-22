package com.kbi.factory.architecture;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.lang.EvaluationResult;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Export actual rule events; never infer source locations from failure prose. */
final class ArchitectureReport {
    private ArchitectureReport() { }

    static void write(EvaluationResult result, Map<String, Path> sources, Path report) throws Exception {
        var document = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        var root = document.createElement("architecture");
        document.appendChild(root);
        result.<JavaClass>handleViolations((objects, message) -> {
            for (JavaClass origin : objects) {
                JavaClass owner = origin;
                while (!sources.containsKey(owner.getName()) && owner.getEnclosingClass().isPresent()) {
                    owner = owner.getEnclosingClass().get();
                }
                var finding = document.createElement("violation");
                finding.setAttribute("class", origin.getName());
                finding.setAttribute("message", message);
                // Unmapped generated classes remain explicit and block report publication.
                if (sources.containsKey(owner.getName())) {
                    finding.setAttribute("file", sources.get(owner.getName()).toString());
                }
                root.appendChild(finding);
            }
        });
        Files.createDirectories(report.toAbsolutePath().getParent());
        TransformerFactory.newInstance().newTransformer().transform(
                new DOMSource(document), new StreamResult(report.toFile()));
    }
}
