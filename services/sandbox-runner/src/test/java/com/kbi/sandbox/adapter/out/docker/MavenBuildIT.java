package com.kbi.sandbox.adapter.out.docker;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.sandbox.adapter.out.client.ReposiliteMirror;
import com.kbi.sandbox.application.service.BuildService;
import com.kbi.sandbox.domain.model.BuildOutcome;
import com.kbi.sandbox.domain.model.BuildVerdict;
import com.kbi.sandbox.domain.model.BuildWork;
import com.kbi.sandbox.domain.model.Library;
import com.kbi.sandbox.domain.model.ProjectFile;
import com.kbi.sandbox.domain.model.RuleMutants;
import com.kbi.sandbox.support.Engine;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.ImageFromDockerfile;

/**
 * Real Maven builds with the images, commands and library mirror of the service. The mirror reads
 * Maven Central, so this test needs the internet.
 */
class MavenBuildIT {

  private static final String SCOPE = "it-" + UUID.randomUUID().toString().substring(0, 8);
  private static final Properties SERVICE = serviceSettings();

  private static final GenericContainer<?> MIRROR =
      new GenericContainer<>(
              new ImageFromDockerfile("kbi-check/sandbox-mirror", false)
                  .withFileFromPath(".", Path.of("../../deploy/sandbox/mirror")))
          .withExposedPorts(8080)
          // The database library of the mirror loads native code from /tmp.
          .withTmpFs(java.util.Map.of("/tmp", "rw,exec"));

  private static final String POM =
      """
      <project xmlns="http://maven.apache.org/POM/4.0.0">
        <modelVersion>4.0.0</modelVersion>
        <groupId>app</groupId>
        <artifactId>app</artifactId>
        <version>1</version>
        <properties>
          <maven.compiler.release>21</maven.compiler.release>
          <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
        </properties>
        <dependencies>
          <dependency>
            <groupId>org.junit.jupiter</groupId>
            <artifactId>junit-jupiter</artifactId>
            <version>5.13.4</version>
            <scope>test</scope>
          </dependency>
          %s
        </dependencies>
        <build>
          <finalName>app</finalName>
          <plugins>
            <plugin>
              <artifactId>maven-surefire-plugin</artifactId>
              <version>3.5.4</version>
            </plugin>
          </plugins>
        </build>
      </project>
      """;

  private static final String TEST =
      """
      import static org.junit.jupiter.api.Assertions.assertEquals;

      import org.junit.jupiter.api.Test;

      class %s {
        @Test
        void createsAnOrder() {
          assertEquals(%s, Status.CREATED);
        }
      }
      """;

  private static final String STATUS = "class Status { static final int CREATED = 200; }";

  private static BuildService builds;
  private static DockerSandbox sandbox;

  @BeforeAll
  static void start() {
    MIRROR.start();
    String mirror = "http://" + MIRROR.getHost() + ":" + MIRROR.getMappedPort(8080);
    sandbox =
        Engine.sandbox(
            Engine.api(Engine.host()),
            new SandboxSettings(
                SCOPE,
                new SandboxSettings.Images(
                    setting("build-image"),
                    setting("database-image"),
                    setting("gitleaks-image"),
                    setting("semgrep-image")),
                new SandboxSettings.Limits(
                    "", 1024L * 1024 * 1024, 2_000_000_000L, 1024, Duration.ofSeconds(60)),
                MIRROR.getContainerId(),
                "http://mirror:8080",
                new SandboxSettings.Commands(
                    setting("build-command"),
                    setting("test-command"),
                    setting("gitleaks-command"),
                    setting("semgrep-command"),
                    setting("mutation-command"),
                    setting("artifact"))));
    builds =
        new BuildService(
            sandbox,
            new ReposiliteMirror(RestClient.create(), mirror),
            (outcome, took) -> {},
            Clock.systemUTC(),
            new BuildService.Limits(Duration.ofMinutes(10), Duration.ofMinutes(10)));
  }

  @AfterAll
  static void stop() {
    MIRROR.stop();
  }

  private static Properties serviceSettings() {
    YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
    yaml.setResources(new ClassPathResource("application.yaml"));
    return Objects.requireNonNull(yaml.getObject());
  }

  private static String setting(String name) {
    return Objects.requireNonNull(SERVICE.getProperty("sandbox.runner.docker." + name));
  }

  /** A project with a unit test and an API test that expects the given status. */
  private static List<ProjectFile> project(String dependency, int expectedStatus) {
    String pom = POM.formatted(dependency);
    return List.of(
        new ProjectFile("pom.xml", pom),
        new ProjectFile("src/main/java/Status.java", STATUS),
        new ProjectFile("src/test/java/StatusTest.java", TEST.formatted("StatusTest", 200)),
        new ProjectFile("api-tests/pom.xml", POM.formatted("")),
        new ProjectFile("api-tests/src/main/java/Status.java", STATUS),
        new ProjectFile(
            "api-tests/src/test/java/OrderApiTest.java",
            TEST.formatted("OrderApiTest", expectedStatus)));
  }

  private static BuildVerdict build(List<ProjectFile> files, List<Library> libraries) {
    return builds.build(new BuildWork(UUID.randomUUID(), files, libraries, null));
  }

  /** PRD-009 FR-002, FR-004. */
  @Test
  void buildsAndTestsWithLibrariesFromTheMirrorOnly() {
    BuildVerdict verdict = build(project("", 200), List.of());

    assertThat(verdict.errors()).as(verdict.log()).isEmpty();
    assertThat(verdict.outcome()).isEqualTo(BuildOutcome.PASSED);
    // The project's own build, then the API tests from outside.
    assertThat(verdict.log().lines().filter(line -> line.contains("BUILD SUCCESS"))).hasSize(2);
  }

  /** PRD-009 AC-004. */
  @Test
  void listsTheFailedApiTestFirst() {
    BuildVerdict verdict = build(project("", 201), List.of());

    assertThat(verdict.outcome()).isEqualTo(BuildOutcome.FAILED);
    assertThat(verdict.errors().get(0)).isEqualTo("Failures:");
    assertThat(verdict.errors().get(1))
        .contains("OrderApiTest.createsAnOrder", "expected: <201> but was: <200>");
  }

  /** PRD-009 AC-003, FR-003. */
  @Test
  void namesTheLibraryThatIsNotApproved() {
    String unapproved =
        """
        <dependency>
          <groupId>io.github.nobody</groupId>
          <artifactId>unapproved</artifactId>
          <version>1.0</version>
        </dependency>
        """;

    BuildVerdict found = build(project(unapproved, 200), List.of());
    BuildVerdict asked =
        build(project("", 200), List.of(Library.parse("io.github.nobody:unapproved:1.0")));

    assertThat(found.outcome()).isEqualTo(BuildOutcome.LIBRARY_MISSING);
    assertThat(found.missingLibraries()).contains("io.github.nobody:unapproved:jar:1.0");
    assertThat(asked.missingLibraries()).containsExactly("io.github.nobody:unapproved:1.0");
    assertThat(Engine.leftovers(SCOPE)).isEmpty();
  }

  private static final String PIT =
      """
      <plugin>
        <groupId>org.pitest</groupId>
        <artifactId>pitest-maven</artifactId>
        <version>1.30.2</version>
        <dependencies>
          <dependency>
            <groupId>org.pitest</groupId>
            <artifactId>pitest-junit5-plugin</artifactId>
            <version>1.2.3</version>
          </dependency>
        </dependencies>
        <configuration>
          <targetClasses><param>app.domain.*</param></targetClasses>
          <outputFormats><param>XML</param></outputFormats>
          <timestampedReports>false</timestampedReports>
          <failWhenNoMutations>false</failWhenNoMutations>
        </configuration>
      </plugin>
      """;

  /** An annotation of the code's own that PIT would, unless told not to, skip code for. */
  private static final String HIDING = "package app.domain; public @interface Generated {}";

  private static final String QUANTITY =
      """
      package app.domain;

      public final class Quantity {
        private Quantity() {}

        @Generated
        public static int checked(int quantity) {
          if (quantity < 1) {
            throw new IllegalArgumentException("A quantity is positive");
          }
          return quantity;
        }
      }
      """;

  private static final String RULE_TESTS =
      """
      package app.adapter;

      import static org.junit.jupiter.api.Assertions.assertEquals;
      import static org.junit.jupiter.api.Assertions.assertThrows;

      import app.domain.Quantity;
      import org.junit.jupiter.api.Tag;
      import org.junit.jupiter.api.Test;

      class QuantityTest {
        @Test
        @Tag("%1$s")
        void refusesBelowOne() {
          assertThrows(IllegalArgumentException.class, () -> Quantity.checked(0));
          assertEquals(1, Quantity.checked(1));
        }

        @Test
        @Tag("%2$s")
        void assertsNothing() {
          Quantity.checked(2);
        }
      }
      """
          .formatted("BR-001", "BR-002");

  /** PRD-010 AC-003, FR-003, NFR-003: the score of each rule, from the tests tagged with it. */
  @Test
  void mutationTestsEachRuleWithItsOwnTests() {
    String pom = POM.formatted("").replace("</plugins>", PIT + "</plugins>");
    List<ProjectFile> files =
        List.of(
            new ProjectFile("pom.xml", pom),
            new ProjectFile("src/main/java/app/domain/Generated.java", HIDING),
            new ProjectFile("src/main/java/app/domain/Quantity.java", QUANTITY),
            new ProjectFile("src/test/java/app/adapter/QuantityTest.java", RULE_TESTS));

    try (var session = sandbox.open(UUID.randomUUID())) {
      var result =
          session.mutate(files, List.of("BR-001", "BR-002", "BR-003"), Duration.ofMinutes(10));

      assertThat(result.phase().succeeded()).as(result.phase().log()).isTrue();
      RuleMutants asserted = result.rules().get(0);
      assertThat(asserted.covered()).isPositive();
      assertThat(asserted.detected()).isEqualTo(asserted.covered());
      assertThat(result.rules().get(1).covered()).isEqualTo(asserted.covered());
      assertThat(result.rules().get(1).detected()).isLessThan(asserted.covered() * 60 / 100 + 1);
      assertThat(result.rules().get(2)).isEqualTo(new RuleMutants("BR-003", 0, 0));
    }
  }
}
