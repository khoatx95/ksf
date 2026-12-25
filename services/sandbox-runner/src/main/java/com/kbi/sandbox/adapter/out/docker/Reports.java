package com.kbi.sandbox.adapter.out.docker;

import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import com.kbi.sandbox.domain.model.Finding;
import com.kbi.sandbox.domain.model.FindingKind;
import com.kbi.sandbox.domain.model.RuleMutants;
import com.kbi.sandbox.domain.model.Severity;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads what the scanners and the mutation testing wrote. A report that cannot be read is an outage
 * of the sandbox.
 */
final class Reports {

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String ROOT = "/tmp/work/";

  private Reports() {}

  /** The findings of gitleaks, without the text it found. */
  static List<Finding> secrets(byte[] report) {
    List<Finding> findings = new ArrayList<>();
    for (JsonNode leak : parse(report)) {
      findings.add(
          new Finding(
              FindingKind.SECRET,
              leak.path("RuleID").asString(""),
              Severity.HIGH,
              relative(leak.path("File").asString("")),
              leak.path("StartLine").asInt(0),
              leak.path("Description").asString("")));
    }
    return findings;
  }

  /** The findings of Semgrep, and the files it could not scan. */
  static List<Finding> security(byte[] report) {
    JsonNode parsed = parse(report);
    List<Finding> findings = new ArrayList<>();
    for (JsonNode result : parsed.path("results")) {
      findings.add(
          new Finding(
              FindingKind.SECURITY,
              rule(result.path("check_id").asString("")),
              severity(result.path("extra").path("severity").asString("")),
              relative(result.path("path").asString("")),
              result.path("start").path("line").asInt(0),
              result.path("extra").path("message").asString("")));
    }
    for (JsonNode error : parsed.path("errors")) {
      findings.add(
          new Finding(
              FindingKind.SECURITY,
              "not-scanned",
              Severity.MEDIUM,
              relative(error.path("path").asString("")),
              0,
              "The security rules could not be applied to all of this file"));
    }
    return findings;
  }

  /** How many mutants the tests of the rule ran, and how many of them they detected. */
  static RuleMutants mutations(String rule, byte[] report) {
    XMLInputFactory factory = XMLInputFactory.newFactory();
    // The report is written where untrusted code runs: nothing outside it is read.
    factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
    factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
    int covered = 0;
    int detected = 0;
    try {
      XMLStreamReader xml = factory.createXMLStreamReader(new ByteArrayInputStream(report));
      while (xml.hasNext()) {
        if (xml.next() == XMLStreamConstants.START_ELEMENT
            && "mutation".equals(xml.getLocalName())) {
          String status = xml.getAttributeValue(null, "status");
          if (!"NO_COVERAGE".equals(status) && !"NON_VIABLE".equals(status)) {
            covered++;
            if (Boolean.parseBoolean(xml.getAttributeValue(null, "detected"))) {
              detected++;
            }
          }
        }
      }
    } catch (XMLStreamException e) {
      throw new SandboxUnavailableException("The mutation report cannot be read", e);
    }
    return new RuleMutants(rule, covered, detected);
  }

  private static JsonNode parse(byte[] report) {
    try {
      return JSON.readTree(report);
    } catch (JacksonException e) {
      throw new SandboxUnavailableException("A scanner's report cannot be read", e);
    }
  }

  /** Semgrep prefixes a rule with the directories of its file. */
  private static String rule(String checkId) {
    int at = checkId.indexOf("kbi.");
    return at < 0 ? checkId : checkId.substring(at);
  }

  private static Severity severity(String reported) {
    return switch (reported.toUpperCase(Locale.ROOT)) {
      case "CRITICAL" -> Severity.CRITICAL;
      case "ERROR", "HIGH" -> Severity.HIGH;
      case "WARNING", "MEDIUM" -> Severity.MEDIUM;
      default -> Severity.LOW;
    };
  }

  private static String relative(String path) {
    return path.startsWith(ROOT) ? path.substring(ROOT.length()) : path;
  }
}
