package com.kbi.factory.adapter.out.scaffold;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.factory.domain.model.Scaffold;
import com.kbi.factory.domain.model.ScaffoldFile;
import com.kbi.factory.domain.model.StarterRef;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The starter that the release carries (PRD-007 FR-001, FR-002). */
class ClasspathStarterLibraryTest {

  private static final Path REPOSITORY = Path.of("..", "..");
  private static final Path STARTER = REPOSITORY.resolve("starters/spring-backend/1.0.0");

  private final Scaffold starter = new ClasspathStarterLibrary().latest();

  private String text(String path) {
    return starter.file(path).orElseThrow().text();
  }

  @Test
  void carriesEveryFileOfTheStarterDirectory() throws IOException {
    try (Stream<Path> found = Files.walk(STARTER)) {
      List<String> files =
          found
              .filter(Files::isRegularFile)
              .map(file -> STARTER.relativize(file).toString())
              .filter(file -> !file.contains("target/") && !file.endsWith(".DS_Store"))
              .filter(file -> !"starter.json".equals(file))
              .toList();

      assertThat(starter.files().stream().map(ScaffoldFile::path))
          .containsExactlyInAnyOrderElementsOf(files);
    }
    assertThat(starter.starter()).isEqualTo(new StarterRef("spring-backend", "1.0.0"));
  }

  /** PRD-007 FR-003. */
  @Test
  void locksWhatJudgesTheProductAndLeavesTheCodeOpen() {
    assertThat(
            List.of(
                "pom.xml",
                "Dockerfile",
                ".github/workflows/pull-request.yml",
                ".github/workflows/added.yml",
                "api-tests/pom.xml",
                "api/openapi.yaml",
                "quality/pmd-structure.xml",
                "src/test/java/app/ArchitectureTest.java",
                "src/main/resources/db/migration/V2__added.sql"))
        .allMatch(starter::isLocked);
    assertThat(
            List.of(
                "src/main/java/app/domain/Order.java",
                "src/main/resources/application.yaml",
                "src/test/java/app/domain/OrderTest.java",
                "README.md"))
        .noneMatch(starter::isLocked);
  }

  /** PRD-007 AC-004. */
  @Test
  void givesPullRequestChecksNoSecret() {
    assertThat(text(".github/workflows/pull-request.yml"))
        .contains("permissions:\n  contents: read\n")
        .doesNotContain("secrets.", "pull_request_target", "write");
  }

  /** PRD-007 AC-006. */
  @Test
  void saysWhereEveryCheckRuns() throws IOException {
    JsonNode checks =
        JsonMapper.builder()
            .build()
            .readTree(Files.readString(STARTER.resolve("starter.json")))
            .get("checks");

    assertThat(checks).isNotEmpty();
    checks.forEach(check ->
        assertThat(check.get("runs").valueStream().map(JsonNode::asString))
            .isNotEmpty()
            .isSubsetOf("sandbox", "ci"));
  }

  /** PRD-007 FR-006: a product is judged by the rules of this repository. */
  @Test
  void carriesTheRulesOfThisRepository() throws IOException {
    Map<String, String> copies =
        Map.of(
            "quality/checkstyle.xml", "config/checkstyle/google_checks.xml",
            "quality/checkstyle-suppressions.xml", "config/checkstyle/suppressions.xml",
            "quality/pmd-structure.xml", "config/pmd/structure.xml",
            "quality/pmd-principles.xml", "config/pmd/principles.xml",
            "quality/pmd-standards.xml", "config/pmd/standards.xml",
            "quality/enforcer-rules.xml", "config/maven/enforcer-rules.xml",
            "quality/gitleaks.toml", "config/gitleaks/gitleaks.toml",
            "quality/conftest/dockerfile.rego", "config/conftest/policy/dockerfile.rego",
            "quality/conftest/config.rego", "config/conftest/policy/config.rego",
            "quality/conftest/springsettings.rego", "config/conftest/policy/springsettings.rego");
    for (Map.Entry<String, String> copy : copies.entrySet()) {
      assertThat(text(copy.getKey()))
          .as(copy.getKey())
          .isEqualTo(Files.readString(REPOSITORY.resolve(copy.getValue())));
    }
    try (Stream<Path> rules = Files.list(REPOSITORY.resolve("config/semgrep/rules"))) {
      for (Path rule : rules.filter(file -> file.toString().endsWith(".yaml")).toList()) {
        assertThat(text("quality/semgrep/" + rule.getFileName())).isEqualTo(Files.readString(rule));
      }
    }
  }
}
