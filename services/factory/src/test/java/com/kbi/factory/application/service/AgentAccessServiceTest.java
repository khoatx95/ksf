package com.kbi.factory.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AgentSettings;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.domain.exception.OperationNotPermittedException;
import com.kbi.factory.domain.exception.ProjectNotFoundException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Member;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.ProjectName;
import com.kbi.factory.domain.model.ProjectRole;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Who may have the identity provider prepare agent access to a project. */
class AgentAccessServiceTest {

  private final InMemoryPorts ports = new InMemoryPorts();
  private final List<ProjectId> prepared = new ArrayList<>();
  private final List<AuditEvent> saved = new ArrayList<>();
  private final Project project = project();
  private final AgentAccessService service =
      new AgentAccessService(
          (id, name) -> {
            prepared.add(id);
            return "project:" + id.value();
          },
          saved::add,
          new AccessPorts(ports, ports),
          new AuditPorts(
              ports,
              () -> "trace",
              Clock.fixed(Instant.parse("2026-12-23T10:00:00Z"), ZoneOffset.UTC)),
          new AgentSettings("https://factory.test", "factory-agent", "https://identity.test"));

  private Project project() {
    Project created =
        new Project(
            new ProjectId(UUID.randomUUID()),
            new ProjectName("Billing"),
            false,
            List.of(
                new Member("ada", Set.of(ProjectRole.ADMINISTRATOR)),
                new Member("dev", Set.of(ProjectRole.DEVELOPER)),
                new Member("abe", Set.of(ProjectRole.APPROVER))),
            0);
    ports.projects.put(created.id(), created);
    return created;
  }

  @ParameterizedTest
  @ValueSource(strings = {"dev", "ada"})
  void preparesAccessForDeveloperOrAdministrator(String subject) {
    assertThat(service.grant(new Caller(subject), project.id()).scope())
        .isEqualTo("project:" + project.id().value());

    assertThat(prepared).containsExactly(project.id());
    assertThat(saved)
        .extracting(AuditEvent::action)
        .containsExactly(AuditAction.AGENT_ACCESS_GRANTED);
  }

  @Test
  void refusesOtherMemberBeforeTheIdentityProviderIsCalled() {
    assertThatThrownBy(() -> service.grant(new Caller("abe"), project.id()))
        .isInstanceOf(OperationNotPermittedException.class);

    assertThat(prepared).isEmpty();
    assertThat(saved).isEmpty();
  }

  @Test
  void hidesTheProjectFromOutsider() {
    assertThatThrownBy(() -> service.grant(new Caller("eve"), project.id()))
        .isInstanceOf(ProjectNotFoundException.class);

    assertThat(prepared).isEmpty();
  }
}
