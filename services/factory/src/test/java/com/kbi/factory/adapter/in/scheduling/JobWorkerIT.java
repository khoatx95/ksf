package com.kbi.factory.adapter.in.scheduling;

import static org.awaitility.Awaitility.await;

import com.kbi.factory.application.model.command.CreateProjectCommand;
import com.kbi.factory.application.model.command.SetProjectMembersCommand;
import com.kbi.factory.application.model.command.StartRunCommand;
import com.kbi.factory.application.model.command.SubmitInputCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.port.in.ClaimRunUseCase;
import com.kbi.factory.application.port.in.CreateProjectUseCase;
import com.kbi.factory.application.port.in.GetRunUseCase;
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

/** The scheduled worker itself: a queued job starts within 5 seconds while it is idle (NFR-003). */
@SpringBootTest(
    classes = FactoryApplication.class,
    properties = {"factory.features.runs=true", "factory.storage.purge-cron=-"})
@DirtiesContext
class JobWorkerIT {

  /** A database of its own: no other test's jobs, and no other test sees this worker. */
  private static final Database DATABASE = Database.fresh();

  @Autowired private CreateProjectUseCase createProject;
  @Autowired private SetProjectMembersUseCase setMembers;
  @Autowired private SubmitInputUseCase submitInput;
  @Autowired private StartRunUseCase start;
  @Autowired private ClaimRunUseCase claim;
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
  void startsQueuedJobWithinFiveSeconds() {
    Caller developer = new Caller("worker-dev");
    Project project =
        createProject.create(developer, new CreateProjectCommand(new ProjectName("worker"), false));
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
    claim.claim(developer, project.id(), run.id());

    submit.submitWork(developer, project.id(), run.id());

    await()
        .atMost(Duration.ofSeconds(5))
        .until(() ->
            get.get(developer, project.id(), run.id()).state() == RunState.WAITING_FOR_APPROVAL);
  }
}
