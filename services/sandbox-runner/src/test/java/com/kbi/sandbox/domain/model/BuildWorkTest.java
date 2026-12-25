package com.kbi.sandbox.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** What the factory may ask the runner to build. */
class BuildWorkTest {

  @Test
  void namesWhereTheRepositoryShowsEachLibrary() {
    assertThat(Library.parse("org.apache.commons:commons-text:1.13.0").repositoryPath())
        .isEqualTo("org/apache/commons/commons-text/1.13.0/commons-text-1.13.0.pom");
    assertThat(Library.parse("org.apache.commons:commons-text").repositoryPath())
        .isEqualTo("org/apache/commons/commons-text/maven-metadata.xml");
    assertThat(Library.parse("a.b:c").coordinate()).isEqualTo("a.b:c");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"commons-text", "a:../b", "../a:b", "a..b:c", "a:b:1/2", "a:b:..", "a:b:1:jar"})
  void refusesCoordinatesThatCouldNotNameLibraries(String coordinate) {
    assertThatIllegalArgumentException().isThrownBy(() -> Library.parse(coordinate));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "/etc/passwd", "../outside", "a/../../b", "a//b", "./a", "a/."})
  void refusesPathsThatCouldLeaveTheProject(String path) {
    assertThatIllegalArgumentException().isThrownBy(() -> new ProjectFile(path, "text"));
  }

  @Test
  void acceptsPathsBelowTheProject() {
    assertThat(new ProjectFile("src/main/java/.hidden/A.java", "").path()).endsWith("A.java");
  }
}
