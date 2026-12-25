package com.kbi.factory.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** What a change to a scaffolded project may be (PRD-008 FR-002, FR-006). */
class CodeRulesTest {

  private final Scaffold scaffold =
      new Scaffold(
          new StarterRef("spring-backend", "1.0.0"),
          List.of(
              new SourceFile("pom.xml", "<project/>"),
              new SourceFile(".github/workflows/pull-request.yml", "on: pull_request"),
              new SourceFile("src/main/java/app/Application.java", "class Application {}")),
          List.of("pom.xml", ".github/", "quality/"));

  private final ProjectTree base = ProjectTree.of(scaffold, List.of());

  private List<String> messages(CodeChange change) {
    return CodeRules.problems(change, scaffold, base).stream()
        .map(error -> error.location() + ": " + error.message())
        .toList();
  }

  private static CodeChange writing(String... paths) {
    return new CodeChange(
        List.of(paths).stream().map(path -> new SourceFile(path, "text")).toList(),
        List.of(),
        null);
  }

  private static CodeChange deleting(String path) {
    return new CodeChange(List.of(), List.of(path), null);
  }

  private static CodeChange wanting(@Nullable String... libraries) {
    return new CodeChange(List.of(), List.of(), List.of(libraries));
  }

  @Test
  void takesNoChangeThatLeavesMarkedConflicts() {
    String marked = "<<<<<<< main\ntheirs\n=======\nmine\n>>>>>>> run\n";
    ProjectTree conflicted =
        base.with(new CodeChange(List.of(new SourceFile("A.java", marked)), List.of(), null));

    assertThat(CodeRules.problems(writing("B.java"), scaffold, conflicted))
        .singleElement()
        .satisfies(error -> assertThat(error.location()).isEqualTo("files/A.java"));
    assertThat(CodeRules.problems(writing("A.java"), scaffold, conflicted)).isEmpty();
  }

  @Test
  void takesNewChangedAndDeletedFilesInsideTheProject() {
    CodeChange change =
        new CodeChange(
            List.of(
                new SourceFile("src/main/java/app/domain/Order.java", "record Order() {}"),
                new SourceFile("src/test/resources/.gitkeep", "")),
            List.of("src/main/java/app/Application.java"),
            List.of("org.example:money:1.2", "org.example:clock"));

    assertThat(messages(change)).isEmpty();
  }

  /** PRD-008 AC-002. */
  @Test
  void refusesLockedPathsWhateverTheirCase() {
    for (String path :
        List.of(
            "pom.xml",
            "POM.xml",
            "pom.xml/inside",
            ".github/workflows/pull-request.yml",
            ".GitHub/workflows/more.yml",
            "quality/checkstyle.xml",
            "quality",
            "Quality/new.xml")) {
      assertThat(messages(writing(path))).as(path).isNotEmpty();
    }
    assertThat(messages(deleting("pom.xml"))).containsExactly("files/pom.xml: The path is locked");
  }

  /** PRD-008 AC-002. */
  @Test
  void refusesPathsThatLeaveTheProjectOrBelongToGit() {
    for (String path :
        List.of(
            "../outside",
            "src/../../outside",
            "/etc/passwd",
            "src//twice",
            "./here",
            "src/",
            "",
            "src\\windows",
            "src/with space",
            ".git/config",
            "src/.gitattributes",
            "x".repeat(301))) {
      assertThat(messages(writing(path))).as(path).isNotEmpty();
    }
  }

  @Test
  void refusesPathsThatCannotStandTogether() {
    assertThat(messages(writing("src/a", "src/A"))).isNotEmpty();
    assertThat(messages(writing("src/main/java/app/application.java")))
        .anyMatch(message -> message.contains("Differs only in case"));
    assertThat(messages(writing("src/main/java/app/Application.java/more")))
        .anyMatch(message -> message.contains("is a file"));
    assertThat(messages(deleting("src/nothing")))
        .containsExactly("files/src/nothing: The project has no such file");
    assertThat(
            messages(
                new CodeChange(
                    List.of(new SourceFile("src/main/java/app/Application.java", "new")),
                    List.of("src/main/java/app/Application.java"),
                    null)))
        .isNotEmpty();
  }

  @Test
  void refusesContentThatIsNotText() {
    assertThat(
            messages(
                new CodeChange(
                    List.of(new SourceFile("src/a", "a\0b"), new SourceFile("src/b", "\ud800")),
                    List.of(),
                    null)))
        .containsExactly(
            "files/src/a: Only text files are accepted",
            "files/src/b: Only text files are accepted");
  }

  @Test
  void refusesLibrariesThatAreNotNamedAsCoordinates() {
    assertThat(messages(wanting("money"))).isNotEmpty();
    assertThat(messages(wanting("org.example:money:1:jar"))).isNotEmpty();
    assertThat(messages(wanting("org.example:money:1", "org.example:money:2"))).isNotEmpty();
  }

  @Test
  void namesTheRulesThatTheTestsTag() {
    ProjectTree tree =
        base.with(
            new CodeChange(
                List.of(
                    new SourceFile(
                        "src/test/java/app/OrderTest.java",
                        "@Tag(\"BR-002\") @org.junit.jupiter.api.Tag( \"BR-001\" ) @Tag(\"slow\")"),
                    new SourceFile("src/test/java/app/MoreTest.java", "@Tag(\"BR-002\")"),
                    new SourceFile("src/main/java/app/Order.java", "@Tag(\"BR-009\")")),
                List.of("pom.xml"),
                null));

    assertThat(tree.rules()).containsExactly("BR-001", "BR-002");
    assertThat(tree.files()).doesNotContainKey("pom.xml");
  }

  @Test
  void buildsTheTreeFromTheChangesInTheirOrder() {
    ProjectTree tree =
        ProjectTree.of(
            scaffold,
            List.of(
                new FileChange("src/a", "one"),
                new FileChange("src/a", null),
                new FileChange("src/a", "two"),
                new FileChange("pom.xml", null)));

    assertThat(tree.files()).containsEntry("src/a", "two").doesNotContainKey("pom.xml");
  }
}
