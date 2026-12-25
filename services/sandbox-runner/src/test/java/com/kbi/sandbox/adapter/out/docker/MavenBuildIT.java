package com.kbi.sandbox.adapter.out.docker;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.sandbox.adapter.out.client.ReposiliteMirror;
import com.kbi.sandbox.application.service.BuildService;
import com.kbi.sandbox.domain.model.BuildOutcome;
import com.kbi.sandbox.domain.model.BuildVerdict;
import com.kbi.sandbox.domain.model.BuildWork;
import com.kbi.sandbox.domain.model.Library;
import com.kbi.sandbox.domain.model.ProjectFile;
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

  @BeforeAll
  static void start() {
    MIRROR.start();
    String mirror = "http://" + MIRROR.getHost() + ":" + MIRROR.getMappedPort(8080);
    DockerSandbox sandbox =
        Engine.sandbox(
            Engine.api(Engine.host()),
            new SandboxSettings(
                SCOPE,
                new SandboxSettings.Images(setting("build-image"), setting("database-image")),
                new SandboxSettings.Limits(
                    "", 1024L * 1024 * 1024, 2_000_000_000L, 1024, Duration.ofSeconds(60)),
                MIRROR.getContainerId(),
                "http://mirror:8080",
                setting("build-command"),
                setting("test-command"),
                setting("artifact")));
    builds =
        new BuildService(
            sandbox,
            new ReposiliteMirror(RestClient.create(), mirror),
            (outcome, took) -> {},
            Clock.systemUTC(),
            Duration.ofMinutes(10));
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
    return builds.build(new BuildWork(UUID.randomUUID(), files, libraries));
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
}
