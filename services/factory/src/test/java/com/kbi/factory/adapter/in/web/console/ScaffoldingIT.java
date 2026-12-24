package com.kbi.factory.adapter.in.web.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.application.model.command.SubmitDesignCommand;
import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.application.model.result.SubmissionOutcome;
import com.kbi.factory.application.port.in.ReadProjectFilesUseCase;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.domain.exception.ProjectFileNotFoundException;
import com.kbi.factory.domain.model.DesignDocument;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.Scaffold;
import com.kbi.factory.domain.model.ScaffoldFile;
import com.kbi.factory.domain.model.StarterRef;
import com.kbi.factory.support.SoftwareAuthenticator;
import com.kbi.factory.support.Submissions;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/** From an approved design to a project that the agent may read but not judge (PRD-007). */
@TestPropertySource(
    properties = {
      "factory.features.mcp=true",
      "factory.features.design-stages=true",
      "factory.features.console=true",
      "factory.features.scaffolding=true",
      "factory.console.public-url=" + ConsoleApiTest.ORIGIN,
      "factory.mcp.public-url=https://factory.test",
      "factory.identity.client-secret=test-secret",
      "factory.identity.token-uri=http://localhost:1/token",
      "factory.identity.admin-uri=http://localhost:1/admin"
    })
class ScaffoldingIT extends ConsoleApiTest {

  @Autowired private ReadProjectFilesUseCase files;
  @Autowired private ScaffoldStore scaffolds;

  /** A run whose design a person approved and whose project the factory then scaffolded. */
  private String scaffolded(String project) throws Exception {
    SoftwareAuthenticator authenticator = passkey(developer);
    String run = waiting(project);
    approve(developer, authenticator, project, run).andExpect(status().isOk());
    for (int i = 0; i < 20 && !"WAITING_FOR_AGENT".equals(state(project, run)); i++) {
      jobs.runDueJobs();
    }
    assertThat(state(project, run)).isEqualTo("WAITING_FOR_AGENT");
    return run;
  }

  private String read(String project, String run, String file) {
    return files
        .read(
            agent(project).caller(),
            new ProjectId(UUID.fromString(project)),
            "scaffold/" + run + "/" + file)
        .text();
  }

  /** PRD-007 AC-003, AC-005. */
  @Test
  void givesTheAgentTheProjectWithItsLockedListAndOneTestPerOperation() throws Exception {
    final double created = counted("kbi.factory.scaffolds.created");
    String project = project(false);
    String run = scaffolded(project);

    AgentTask task = claim(project, run);

    assertThat(task.locked())
        .contains("pom.xml", "Dockerfile", ".github/", "api/", "api-tests/", "quality/");
    assertThat(task.files())
        .contains(
            "scaffold/" + run + "/api/openapi.yaml",
            "scaffold/" + run + "/pom.xml",
            "scaffold/" + run + "/api-tests/src/test/resources/operations.json",
            "scaffold/" + run + "/src/main/resources/db/migration/V1__create_order.sql");
    assertThat(read(project, run, "api/openapi.yaml")).isEqualTo(Submissions.CONTRACT);
    assertThat(read(project, run, "src/main/resources/db/migration/V1__create_order.sql"))
        .isEqualTo(Submissions.MIGRATION);
    assertThat(
            json.readTree(read(project, run, "api-tests/src/test/resources/operations.json"))
                .findValuesAsString("name"))
        .containsExactly("GET /v1/orders/{id}");
    assertThat(counted("kbi.factory.scaffolds.created")).isEqualTo(created + 1);
    assertThatExceptionOfType(ProjectFileNotFoundException.class)
        .isThrownBy(() -> read(project, run, "starter.json"));
  }

  /** PRD-007 AC-001: what a run got stays, whatever a later release publishes. */
  @Test
  void keepsTheProjectOfTheRunAsItWasFirstScaffolded() throws Exception {
    String project = project(false);
    String run = scaffolded(project);
    RunId runId = new RunId(UUID.fromString(run));
    ProjectId projectId = new ProjectId(UUID.fromString(project));
    Scaffold first = scaffolds.find(projectId, runId).orElseThrow();

    boolean stored =
        scaffolds.save(
            projectId,
            runId,
            new Scaffold(
                new StarterRef("spring-backend", "9.0.0"),
                List.of(new ScaffoldFile("pom.xml", "<project/>")),
                List.of()),
            Instant.now());

    assertThat(stored).isFalse();
    assertThat(scaffolds.find(projectId, runId)).contains(first);
    assertThat(first.starter()).isEqualTo(new StarterRef("spring-backend", "1.0.0"));
  }

  @Test
  void takesNoNewDesignOnceTheProjectIsScaffolded() throws Exception {
    String project = project(false);
    String run = scaffolded(project);
    AgentTask task = claim(project, run);

    SubmissionOutcome outcome =
        submitDesign.submitDesign(
            agent(project),
            new SubmitDesignCommand(
                task.run().id(),
                task.claim().claimId(),
                UUID.randomUUID(),
                1,
                new DesignDocument(Submissions.CONTRACT, Submissions.migrations())));

    assertThat(outcome)
        .isInstanceOfSatisfying(
            SubmissionOutcome.Rejected.class,
            rejected ->
                assertThat(rejected.errors().get(0).message()).contains("design of this run"));
    assertThat(state(project, run)).isEqualTo("AGENT_WORKING");
  }
}
