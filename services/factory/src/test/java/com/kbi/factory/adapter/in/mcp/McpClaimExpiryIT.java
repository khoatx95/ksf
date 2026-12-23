package com.kbi.factory.adapter.in.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.factory.application.model.command.CreateProjectCommand;
import com.kbi.factory.application.model.command.SetProjectMembersCommand;
import com.kbi.factory.application.model.command.StartRunCommand;
import com.kbi.factory.application.model.command.SubmitInputCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.port.in.CreateProjectUseCase;
import com.kbi.factory.application.port.in.GetRunUseCase;
import com.kbi.factory.application.port.in.GetTaskUseCase;
import com.kbi.factory.application.port.in.SetProjectMembersUseCase;
import com.kbi.factory.application.port.in.StartRunUseCase;
import com.kbi.factory.application.port.in.SubmitInputUseCase;
import com.kbi.factory.application.port.in.SubmitRunWorkUseCase;
import com.kbi.factory.bootstrap.FactoryApplication;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.Member;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectName;
import com.kbi.factory.domain.model.ProjectRole;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunState;
import com.kbi.factory.support.Agent;
import com.kbi.factory.support.Database;
import com.kbi.factory.support.ObjectStorage;
import com.kbi.factory.support.TokenIssuer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * An instance that serves agents and works on jobs, as deployed, ends the claim of a silent one.
 */
@SpringBootTest(
    classes = FactoryApplication.class,
    properties = {
      "factory.features.projects=true",
      "factory.features.specs=true",
      "factory.features.runs=true",
      "factory.features.mcp=true",
      "factory.runs.claim-ttl=1s",
      "factory.runs.claim-expiry-interval=100ms",
      "factory.storage.purge-cron=-",
      "factory.mcp.public-url=https://factory.test",
      "factory.identity.token-uri=http://127.0.0.1:1/token",
      "factory.identity.admin-uri=http://127.0.0.1:1/admin",
      "factory.identity.client-secret=test-secret"
    })
@DirtiesContext
class McpClaimExpiryIT {

  /** A database of its own: no other test sees this worker. */
  private static final Database DATABASE = Database.fresh();

  @Autowired private CreateProjectUseCase createProject;
  @Autowired private SetProjectMembersUseCase setMembers;
  @Autowired private SubmitInputUseCase submitInput;
  @Autowired private StartRunUseCase start;
  @Autowired private GetTaskUseCase tasks;
  @Autowired private SubmitRunWorkUseCase submit;
  @Autowired private GetRunUseCase get;

  @DynamicPropertySource
  static void infrastructure(DynamicPropertyRegistry registry) {
    DATABASE.register(registry);
    TokenIssuer.shared().register(registry);
    ObjectStorage.shared().register(registry);
  }

  @AfterAll
  static void stopDatabase() {
    DATABASE.stop();
  }

  @Test
  void returnsTheRunOfSilentHolderToTheQueue() {
    Caller developer = new Caller("expiry-dev");
    Project project =
        createProject.create(developer, new CreateProjectCommand(new ProjectName("expiry"), false));
    setMembers.setMembers(
        developer,
        new SetProjectMembersCommand(
            project.id(),
            0,
            List.of(
                new Member(
                    developer.subject(),
                    Set.of(ProjectRole.ADMINISTRATOR, ProjectRole.DEVELOPER)))));
    submitInput.submit(
        developer,
        new SubmitInputCommand(
            project.id(), Content.wrap("# Input".getBytes(StandardCharsets.UTF_8))));
    Run run = start.start(developer, new StartRunCommand(project.id(), 1));

    new Agent(tasks, submit).claim(developer, project.id(), run.id());

    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() ->
            assertThat(get.get(developer, project.id(), run.id()).state())
                .isEqualTo(RunState.WAITING_FOR_AGENT));
  }
}
