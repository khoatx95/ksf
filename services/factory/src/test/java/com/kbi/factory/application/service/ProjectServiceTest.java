package com.kbi.factory.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.factory.application.model.command.CreateProjectCommand;
import com.kbi.factory.application.model.command.SetProjectMembersCommand;
import com.kbi.factory.application.model.command.UpdateProjectSettingsCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.query.ListProjectsQuery;
import com.kbi.factory.application.model.result.ProjectPage;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.domain.exception.ConcurrentProjectChangeException;
import com.kbi.factory.domain.exception.OperationNotPermittedException;
import com.kbi.factory.domain.exception.ProjectNotFoundException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Member;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectName;
import com.kbi.factory.domain.model.ProjectRole;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The use cases against in-memory ports. */
class ProjectServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");

  private final InMemoryPorts ports = new InMemoryPorts();
  private final ProjectService service =
      new ProjectService(
          new AccessPorts(ports, ports),
          new AuditPorts(ports, () -> "trace", Clock.fixed(NOW, ZoneOffset.UTC)));
  private final Caller admin = new Caller("ann");

  private Project create(String name) {
    return service.create(admin, new CreateProjectCommand(new ProjectName(name), false));
  }

  @Test
  void recordsOneEventForCreatedProject() {
    Project project = create("Billing");

    assertThat(ports.events).hasSize(1).isEqualTo(ports.published);
    AuditEvent event = ports.events.getFirst();
    assertThat(event.actor()).isEqualTo("ann");
    assertThat(event.action()).isEqualTo(AuditAction.PROJECT_CREATED);
    assertThat(event.projectId()).isEqualTo(project.id());
    assertThat(event.target()).isEqualTo("project/" + project.id().value());
    assertThat(event.occurredAt()).isEqualTo(NOW);
    assertThat(event.traceId()).isEqualTo("trace");
    assertThat(ports.created).isEqualTo(1);
  }

  @Test
  void makesTheCreatorTheFirstAdministrator() {
    Project project =
        service.create(
            new Caller("bob"), new CreateProjectCommand(new ProjectName("Billing"), false));

    assertThat(project.member("bob"))
        .hasValueSatisfying(member -> assertThat(member.isAdministrator()).isTrue());
    assertThat(ports.denied).isZero();
  }

  @Test
  void changesSettingsOnceAndRecordsNothingForNoChange() {
    Project project = create("Billing");
    var change = new UpdateProjectSettingsCommand(project.id(), 0, true);

    Project changed = service.updateSettings(admin, change);
    assertThat(changed.requiresSecondApprover()).isTrue();
    assertThat(changed.version()).isEqualTo(1);
    assertThat(changed).isEqualTo(service.get(admin, project.id()));

    service.updateSettings(admin, new UpdateProjectSettingsCommand(project.id(), 1, true));
    assertThat(ports.events).hasSize(2);
  }

  @Test
  void refusesStaleChange() {
    Project project = create("Billing");
    var stale = new SetProjectMembersCommand(project.id(), 3, project.members());
    assertThatThrownBy(() -> service.setMembers(admin, stale))
        .isInstanceOf(ConcurrentProjectChangeException.class);
  }

  @Test
  void hidesProjectsFromNonMembersAndRefusesNonAdministrators() {
    Project project = create("Billing");
    Member developer = new Member("bob", Set.of(ProjectRole.DEVELOPER));
    service.setMembers(
        admin,
        new SetProjectMembersCommand(
            project.id(), 0, List.of(project.members().getFirst(), developer)));
    Caller bob = new Caller("bob");

    assertThat(service.get(bob, project.id()).member("bob")).contains(developer);
    assertThatThrownBy(() ->
            service.updateSettings(bob, new UpdateProjectSettingsCommand(project.id(), 1, true)))
        .isInstanceOf(OperationNotPermittedException.class);
    assertThatThrownBy(() -> service.get(new Caller("eve"), project.id()))
        .isInstanceOf(ProjectNotFoundException.class);
    assertThat(ports.events).hasSize(2);
  }

  @Test
  void pagesByName() {
    create("c");
    create("a");
    create("b");

    ProjectPage first = service.list(admin, new ListProjectsQuery(2, null));
    assertThat(first.items()).extracting(item -> item.name().value()).containsExactly("a", "b");
    assertThat(first.nextAfterName()).isEqualTo("b");
    ProjectPage last = service.list(admin, new ListProjectsQuery(2, "b"));
    assertThat(last.items()).extracting(item -> item.name().value()).containsExactly("c");
    assertThat(last.nextAfterName()).isNull();
  }
}
