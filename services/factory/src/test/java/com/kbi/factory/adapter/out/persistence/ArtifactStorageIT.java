package com.kbi.factory.adapter.out.persistence;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.application.model.command.StoreArtifactCommand;
import com.kbi.factory.application.model.command.SubmitInputCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.ArtifactContent;
import com.kbi.factory.application.port.in.NameArtifactByApprovalUseCase;
import com.kbi.factory.application.port.in.ReadArtifactUseCase;
import com.kbi.factory.application.port.in.StoreArtifactUseCase;
import com.kbi.factory.application.port.in.SubmitInputUseCase;
import com.kbi.factory.application.port.in.SupersedeArtifactUseCase;
import com.kbi.factory.application.port.out.ArtifactStore;
import com.kbi.factory.application.port.out.ContentStore;
import com.kbi.factory.domain.exception.ArtifactNotFoundException;
import com.kbi.factory.domain.exception.ConcurrentArtifactChangeException;
import com.kbi.factory.domain.exception.ContentIntegrityException;
import com.kbi.factory.domain.exception.ContentTooLargeException;
import com.kbi.factory.domain.exception.ProjectNotFoundException;
import com.kbi.factory.domain.model.Artifact;
import com.kbi.factory.domain.model.ArtifactKind;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.support.ApiTest;
import io.micrometer.core.instrument.MeterRegistry;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Artifacts in object storage, their metadata in the database (PRD-002 AC-002, FR-002 to FR-004).
 */
class ArtifactStorageIT extends ApiTest {

  private static final int MIB = 1 << 20;

  @Autowired private StoreArtifactUseCase store;
  @Autowired private ReadArtifactUseCase reader;
  @Autowired private SupersedeArtifactUseCase superseder;
  @Autowired private NameArtifactByApprovalUseCase approvals;
  @Autowired private SubmitInputUseCase inputs;
  @Autowired private ContentStore contents;
  @Autowired private ArtifactStore metadata;
  @Autowired private MeterRegistry meters;

  private final Caller owner = new Caller(unique("owner"));

  private ProjectId project() throws Exception {
    return new ProjectId(UUID.fromString(createProject(owner.subject())));
  }

  private Artifact store(ProjectId project, byte[] bytes) {
    return store.store(
        owner, new StoreArtifactCommand(project, ArtifactKind.CODE, Content.wrap(bytes)));
  }

  private long artifacts(ProjectId project) {
    return database.count("select count(*) from artifact where project_id = ?", project.value());
  }

  private long audited(Artifact artifact, AuditAction action) {
    return database.count(
        "select count(*) from audit_event where target_resource = ? and action_name = ?",
        "artifact/" + artifact.id().value(),
        action.name());
  }

  @Test
  @Tag("DB-001")
  @Tag("DB-002")
  @Tag("DB-012")
  @Tag("OBS-003")
  void storesContentUnderTheProjectsKeyAndReadsItBack() throws Exception {
    ProjectId project = project();
    byte[] bytes = "compiled \u0000 output".getBytes(UTF_8);
    double counted = meters.counter("kbi.factory.artifacts.bytes").count();

    Artifact stored = store(project, bytes);

    assertThat(stored.storageKey()).startsWith("projects/" + project.value() + "/artifacts/");
    assertThat(contents.get(stored.storageKey())).contains(Content.wrap(bytes));
    ArtifactContent read = reader.read(owner, project, stored.id());
    assertThat(read.content().toByteArray()).isEqualTo(bytes);
    assertThat(read.artifact()).isEqualTo(stored);
    assertThat(meters.counter("kbi.factory.artifacts.bytes").count())
        .isEqualTo(counted + bytes.length);
    assertThat(audited(stored, AuditAction.ARTIFACT_STORED)).isEqualTo(1);
    assertThat(
            database.count(
                "select count(*) from artifact where id = ? and created_by = ?"
                    + " and updated_by = created_by and created_at = updated_at",
                stored.id().value(),
                owner.subject()))
        .isEqualTo(1);
  }

  @Test
  void refusesToReturnAlteredOrMissingContent() throws Exception {
    ProjectId project = project();
    Artifact stored = store(project, "original".getBytes(UTF_8));

    contents.put(stored.storageKey(), Content.wrap("altered!".getBytes(UTF_8)));
    assertThatThrownBy(() -> reader.read(owner, project, stored.id()))
        .isInstanceOf(ContentIntegrityException.class);
    contents.delete(stored.storageKey());
    assertThatThrownBy(() -> reader.read(owner, project, stored.id()))
        .isInstanceOf(ContentIntegrityException.class);
  }

  @Test
  @Tag("INPUT-02")
  void acceptsSixtyFourMebibytesAndNotOneByteMore() throws Exception {
    ProjectId project = project();
    byte[] largest = new byte[64 * MIB];
    new SecureRandom().nextBytes(largest);

    Artifact stored = store(project, largest);

    assertThat(reader.read(owner, project, stored.id()).content().toByteArray()).isEqualTo(largest);
    assertThatThrownBy(() -> store(project, new byte[64 * MIB + 1]))
        .isInstanceOf(ContentTooLargeException.class);
    assertThat(artifacts(project)).isEqualTo(1);
  }

  @Test
  @Tag("AUTHZ-004")
  @Tag("TENANT-002")
  void hidesArtifactsOfOtherProjects() throws Exception {
    ProjectId own = project();
    ProjectId other = project();
    Artifact stored = store(other, "theirs".getBytes(UTF_8));

    assertThatThrownBy(() -> reader.read(owner, own, stored.id()))
        .isInstanceOf(ArtifactNotFoundException.class);
    assertThatThrownBy(() -> reader.read(new Caller(unique("eve")), other, stored.id()))
        .isInstanceOf(ProjectNotFoundException.class);
  }

  @Test
  @Tag("DB-003")
  @Tag("DB-011")
  @Tag("CON-004")
  void changesRetentionOnlyFromTheCurrentVersion() throws Exception {
    ProjectId project = project();
    Artifact stored = store(project, "code".getBytes(UTF_8));

    Artifact superseded = superseder.supersede(owner, project, stored.id());
    Artifact named = approvals.nameByApproval(owner, project, stored.id());

    assertThat(metadata.find(project, stored.id())).contains(named);
    assertThat(named.expiresAt())
        .contains(
            Objects.requireNonNull(superseded.supersededAt())
                .plus(Artifact.APPROVED_CODE_RETENTION));
    assertThat(audited(stored, AuditAction.ARTIFACT_SUPERSEDED)).isEqualTo(1);
    assertThat(audited(stored, AuditAction.ARTIFACT_NAMED_BY_APPROVAL)).isEqualTo(1);
    AuditEvent stale =
        new AuditEvent(
            UUID.randomUUID(),
            owner.subject(),
            project,
            AuditAction.ARTIFACT_SUPERSEDED,
            "artifact/" + stored.id().value(),
            Instant.now(),
            "trace");
    assertThatThrownBy(() -> metadata.update(superseded, stale))
        .isInstanceOf(ConcurrentArtifactChangeException.class);
    assertThat(database.count("select count(*) from audit_event where id = ?", stale.id()))
        .isZero();
  }

  @Test
  void letsTheServiceRewriteNoStoredVersion() throws Exception {
    ProjectId project = project();
    inputs.submit(
        owner(project), new SubmitInputCommand(project, Content.wrap("first".getBytes(UTF_8))));
    store(project, "code".getBytes(UTF_8));

    for (String statement :
        List.of(
            "update input_version set input_bytes = ''",
            "delete from input_version",
            "update artifact set sha256 = repeat('0', 64)",
            "update artifact set size_bytes = 0",
            "delete from artifact")) {
      try (Connection connection = database.asService();
          Statement sql = connection.createStatement()) {
        assertThatThrownBy(() -> sql.execute(statement))
            .as(statement)
            .isInstanceOf(SQLException.class)
            .hasMessageContaining("permission denied");
      }
    }
  }

  @Test
  @Tag("DB-005")
  @Tag("DB-006")
  @Tag("DB-007")
  void enforcesTheSchemasConstraints() throws Exception {
    ProjectId project = project();
    inputs.submit(
        owner(project), new SubmitInputCommand(project, Content.wrap("first".getBytes(UTF_8))));
    String insert =
        "insert into input_version (project_id, version_number, input_bytes, size_bytes, sha256,"
            + " created_at, updated_at, created_by, updated_by) select ";

    try (Connection connection = database.asOwner();
        Statement sql = connection.createStatement()) {
      String columns = " input_bytes, size_bytes, sha256, created_at, updated_at, created_by,";
      String from = " updated_by from input_version where project_id = '" + project.value() + "'";
      assertThatThrownBy(() -> sql.execute(insert + "project_id, version_number," + columns + from))
          .hasMessageContaining("pk_input_version");
      assertThatThrownBy(
              () -> sql.execute(insert + "gen_random_uuid(), version_number," + columns + from))
          .hasMessageContaining("fk_input_version");
      assertThatThrownBy(() -> sql.execute(insert + "project_id, null," + columns + from))
          .hasMessageContaining("null value");
    }
  }

  /** The owner as a developer of the project, which submitting an input needs. */
  private Caller owner(ProjectId project) throws Exception {
    putMembers(
            issuer.token(owner.subject()),
            project.value().toString(),
            administratorAndDeveloper(0, owner.subject()))
        .andExpect(status().isOk());
    return owner;
  }
}
