package com.kbi.factory.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.factory.application.model.command.CreateProjectCommand;
import com.kbi.factory.application.model.command.SetProjectMembersCommand;
import com.kbi.factory.application.model.command.StoreArtifactCommand;
import com.kbi.factory.application.model.command.SubmitInputCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.query.ListInputsQuery;
import com.kbi.factory.application.model.result.InputPage;
import com.kbi.factory.application.model.result.PurgeResult;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.ArtifactPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.InputPorts;
import com.kbi.factory.domain.exception.ContentExpiredException;
import com.kbi.factory.domain.exception.ContentIntegrityException;
import com.kbi.factory.domain.exception.ContentTooLargeException;
import com.kbi.factory.domain.exception.OperationNotPermittedException;
import com.kbi.factory.domain.exception.ProjectNotFoundException;
import com.kbi.factory.domain.model.Artifact;
import com.kbi.factory.domain.model.ArtifactKind;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.InputVersion;
import com.kbi.factory.domain.model.Member;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.ProjectName;
import com.kbi.factory.domain.model.ProjectRole;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The input and artifact use cases against in-memory ports. */
class StorageServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");

  private final InMemoryPorts ports = new InMemoryPorts();
  private final InMemoryStorage storage = new InMemoryStorage();
  private final Caller developer = new Caller("dee");
  private final Caller administrator = new Caller("ann");
  private Instant now = NOW;

  private final AccessPorts access = new AccessPorts(ports, ports);
  private final AuditPorts audit = new AuditPorts(ports, () -> "trace", clock());
  private final InputService inputs =
      new InputService(new InputPorts(storage, InMemoryStorage::sha256, storage), access, audit, 8);
  private final ArtifactService artifacts =
      new ArtifactService(
          new ArtifactPorts(storage, storage, InMemoryStorage::sha256, storage), access, audit, 8);
  private final ProjectId project = project();

  private Clock clock() {
    return new Clock() {
      @Override
      public Instant instant() {
        return now;
      }

      @Override
      public ZoneId getZone() {
        return ZoneOffset.UTC;
      }

      @Override
      public Clock withZone(ZoneId zone) {
        return this;
      }
    };
  }

  private ProjectId project() {
    ProjectService projects = new ProjectService(access, audit);
    Project created =
        projects.create(administrator, new CreateProjectCommand(new ProjectName("Billing"), false));
    projects.setMembers(
        administrator,
        new SetProjectMembersCommand(
            created.id(),
            0,
            List.of(
                new Member("ann", Set.of(ProjectRole.ADMINISTRATOR)),
                new Member("dee", Set.of(ProjectRole.DEVELOPER)))));
    return created.id();
  }

  private static Content content(String text) {
    return Content.wrap(text.getBytes(StandardCharsets.UTF_8));
  }

  private InputVersion submit(Caller caller, String text) {
    return inputs.submit(caller, new SubmitInputCommand(project, content(text)));
  }

  private Artifact store(ArtifactKind kind, String text) {
    return artifacts.store(developer, new StoreArtifactCommand(project, kind, content(text)));
  }

  @Test
  void numbersVersionsAndKeepsAuthorTimeAndDigest() {
    InputVersion first = submit(developer, "one");
    InputVersion second = submit(developer, "two");

    assertThat(first.number()).isEqualTo(1);
    assertThat(second.number()).isEqualTo(2);
    assertThat(first.author()).isEqualTo("dee");
    assertThat(first.submittedAt()).isEqualTo(NOW);
    assertThat(first.digest()).isEqualTo(InMemoryStorage.sha256(content("one")));
    assertThat(inputs.read(administrator, project, 1).content()).isEqualTo(content("one"));
    assertThat(storage.events.getLast().action()).isEqualTo(AuditAction.INPUT_SUBMITTED);
    assertThat(storage.events.getLast().target())
        .isEqualTo("project/" + project.value() + "/input/2");
  }

  @Test
  void onlyDevelopersSubmit() {
    assertThatThrownBy(() -> submit(administrator, "one"))
        .isInstanceOf(OperationNotPermittedException.class);
    assertThatThrownBy(() -> submit(new Caller("eve"), "one"))
        .isInstanceOf(ProjectNotFoundException.class);
    assertThat(storage.events).isEmpty();
  }

  @Test
  void refusesContentAboveTheLimit() {
    assertThatThrownBy(() -> submit(developer, "123456789"))
        .isInstanceOf(ContentTooLargeException.class);
    assertThatThrownBy(() -> store(ArtifactKind.CODE, "123456789"))
        .isInstanceOf(ContentTooLargeException.class);
    assertThat(storage.inputs).isEmpty();
    assertThat(storage.contents).isEmpty();
    assertThat(submit(developer, "12345678").sizeBytes()).isEqualTo(8);
  }

  @Test
  void pagesVersionsInNumberOrder() {
    submit(developer, "one");
    submit(developer, "two");

    InputPage first = inputs.list(developer, new ListInputsQuery(project, 1, 0));
    assertThat(first.items()).extracting(InputVersion::number).containsExactly(1);
    assertThat(first.nextAfterNumber()).isEqualTo(1);
    InputPage rest = inputs.list(developer, new ListInputsQuery(project, 1, 1));
    assertThat(rest.items()).extracting(InputVersion::number).containsExactly(2);
    assertThat(rest.nextAfterNumber()).isNull();
  }

  @Test
  void removesContentWhoseMetadataCouldNotBeSaved() {
    storage.failMetadata = true;

    assertThatThrownBy(() -> store(ArtifactKind.CODE, "code"))
        .isInstanceOf(IllegalStateException.class);
    assertThat(storage.contents).isEmpty();
  }

  @Test
  void returnsNoContentThatDoesNotMatchItsDigest() {
    Artifact code = store(ArtifactKind.CODE, "code");
    storage.contents.put(code.storageKey(), content("c0de"));

    assertThatThrownBy(() -> artifacts.read(developer, project, code.id()))
        .isInstanceOf(ContentIntegrityException.class);
  }

  @Test
  void recordsNothingWhenAlreadySuperseded() {
    Artifact code = store(ArtifactKind.CODE, "code");

    Artifact superseded = artifacts.supersede(developer, project, code.id());
    int recorded = storage.events.size();
    assertThat(artifacts.supersede(developer, project, code.id())).isEqualTo(superseded);
    assertThat(storage.events).hasSize(recorded);
  }

  @Test
  void purgeKeepsMetadataAndTakesFailuresAgain() {
    final Artifact log = store(ArtifactKind.BUILD_LOG, "log");
    now = NOW.plus(Duration.ofDays(91));
    storage.failDelete = true;

    PurgeResult failed = artifacts.purgeExpired();
    assertThat(failed.deleted()).isZero();
    assertThat(failed.failures()).singleElement().asString().contains(log.id().value().toString());
    assertThatThrownBy(() -> artifacts.read(developer, project, log.id()))
        .isInstanceOf(ContentExpiredException.class);

    storage.failDelete = false;
    assertThat(artifacts.purgeExpired().deleted()).isEqualTo(1);
    assertThat(artifacts.purgeExpired().deleted()).isZero();
    assertThat(storage.contents).isEmpty();
    assertThat(storage.artifacts.get(log.id()))
        .isNotNull()
        .extracting(Artifact::digest)
        .isEqualTo(log.digest());
    assertThat(storage.events)
        .filteredOn(event -> event.action() == AuditAction.ARTIFACT_CONTENT_DELETED)
        .singleElement()
        .satisfies(event -> assertThat(event.actor()).isEqualTo("system:retention"));
  }
}
