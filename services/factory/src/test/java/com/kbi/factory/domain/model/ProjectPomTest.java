package com.kbi.factory.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The libraries of a run in the build file of its project (PRD-009 FR-002). */
class ProjectPomTest {

  private static final String POM =
      """
      <project>
        <dependencies>
          <!-- factory:libraries -->
        </dependencies>
      </project>
      """;

  @Test
  void addsEachLibraryWithItsVersionWhenItHasOne() {
    String pom =
        ProjectPom.withLibraries(
            POM,
            List.of("org.apache.commons:commons-text:1.13.0", "io.micrometer:micrometer-core"));

    assertThat(pom)
        .contains(
            """
            <dependency>
                  <groupId>org.apache.commons</groupId>
                  <artifactId>commons-text</artifactId>
                  <version>1.13.0</version>
                </dependency>\
            """)
        .contains(
            """
            <artifactId>micrometer-core</artifactId>
                </dependency>\
            """);
  }

  @Test
  void addsNoLibraryThatAnEarlierRunAdded() {
    String once = ProjectPom.withLibraries(POM, List.of("io.micrometer:micrometer-core"));

    assertThat(ProjectPom.withLibraries(once, List.of("io.micrometer:micrometer-core")))
        .isEqualTo(once);
  }

  @Test
  void leavesTheFileAsItIsWithoutLibraries() {
    assertThat(ProjectPom.withLibraries("<project/>", List.of())).isEqualTo("<project/>");
  }

  @Test
  void refusesFileWithoutPlaceForLibraries() {
    assertThatIllegalStateException()
        .isThrownBy(() -> ProjectPom.withLibraries("<project/>", List.of("a:b")));
  }
}
