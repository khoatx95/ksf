package com.kbi.factory.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.factory.application.port.out.ProjectStore;
import com.kbi.factory.domain.exception.ConcurrentProjectChangeException;
import com.kbi.factory.domain.exception.DuplicateProjectNameException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Member;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.ProjectName;
import com.kbi.factory.domain.model.ProjectRole;
import com.kbi.factory.support.ApiTest;
import com.kbi.factory.support.Concurrently;
import com.kbi.factory.support.Contract;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import javax.sql.DataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.MvcResult;

/** What the store writes, what the database refuses, and what stays consistent. */
class PersistenceIT extends ApiTest {

  private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");

  @Autowired private ProjectStore store;
  @Autowired private DataSource dataSource;

  private static Project newProject(String admin) {
    return Project.create(ProjectId.random(), new ProjectName(unique("stored")), false, admin);
  }

  private static AuditEvent event(Project project, String actor, String traceId) {
    return new AuditEvent(
        UUID.randomUUID(),
        actor,
        project.id(),
        AuditAction.PROJECT_CREATED,
        "project/" + project.id().value(),
        NOW,
        traceId);
  }

  private long rows(String table, Project project) {
    String column = "project".equals(table) ? "id" : "project_id";
    return database.count(
        "select count(*) from " + table + " where " + column + " = ?", project.id().value());
  }

  private int activeConnections() {
    return ((HikariDataSource) dataSource).getHikariPoolMXBean().getActiveConnections();
  }

  @Test
  @Tag("DB-001")
  @Tag("DB-002")
  @Tag("DB-012")
  @Tag("TX-001")
  @Tag("MIG-006")
  void writesProjectWithItsEventAndReadsItBack() {
    String admin = unique("admin");
    Project project = newProject(admin);

    store.create(project, event(project, admin, "trace"));

    assertThat(store.findForMember(project.id(), admin)).contains(project);
    assertThat(rows("project", project)).isEqualTo(1);
    assertThat(rows("project_member", project)).isEqualTo(1);
    assertThat(rows("audit_event", project)).isEqualTo(1);
    assertThat(
            database.count(
                "select count(*) from project where id = ? and created_by = ? and updated_by = ?"
                    + " and created_at = '2026-12-22T10:00:00Z' and updated_at = created_at",
                project.id().value(),
                admin,
                admin))
        .isEqualTo(1);
  }

  @Test
  @Tag("DB-003")
  @Tag("DB-004")
  void changesOnlyWhatDiffers() {
    String admin = unique("admin");
    String developer = unique("dev");
    Project project = newProject(admin);
    store.create(project, event(project, admin, ""));
    Member added = new Member(developer, Set.of(ProjectRole.DEVELOPER, ProjectRole.APPROVER));

    store.update(
        project.withMembers(List.of(project.members().getFirst(), added)),
        event(project, admin, ""));
    Project changed = store.findForMember(project.id(), developer).orElseThrow();
    assertThat(changed.version()).isEqualTo(1);
    assertThat(changed.member(developer)).contains(added);
    assertThat(rows("project_member", project)).isEqualTo(3);

    store.update(
        changed.withMembers(List.of(project.members().getFirst())), event(project, admin, ""));
    assertThat(store.findForMember(project.id(), developer)).isEmpty();
    assertThat(rows("project_member", project)).isEqualTo(1);
    // The unchanged membership keeps the time it was granted.
    assertThat(
            database.count(
                "select count(*) from project_member where project_id = ?"
                    + " and created_at = '2026-12-22T10:00:00Z'",
                project.id().value()))
        .isEqualTo(1);
  }

  @Test
  @Tag("DB-009")
  void listsMemberProjectsInNameOrderAfterCursorName() {
    String admin = unique("admin");
    for (String suffix : List.of("-2", "-3", "-1")) {
      Project project =
          Project.create(ProjectId.random(), new ProjectName(admin + suffix), false, admin);
      store.create(project, event(project, admin, ""));
    }

    assertThat(store.listForMember(admin, null, 2))
        .extracting(summary -> summary.name().value())
        .containsExactly(admin + "-1", admin + "-2");
    assertThat(store.listForMember(admin, admin + "-2", 2))
        .extracting(summary -> summary.name().value())
        .containsExactly(admin + "-3");
    assertThat(store.listForMember(unique("nobody"), null, 2)).isEmpty();
  }

  @Test
  @Tag("DB-005")
  void refusesDuplicates() {
    String admin = unique("admin");
    Project project = newProject(admin);
    store.create(project, event(project, admin, ""));
    Project sameName = Project.create(ProjectId.random(), project.name(), false, admin);

    assertThatThrownBy(() -> store.create(sameName, event(sameName, admin, "")))
        .isInstanceOf(DuplicateProjectNameException.class);
    assertThat(rows("project", sameName)).isZero();
    assertThat(rows("audit_event", sameName)).isZero();
  }

  @Test
  @Tag("DB-006")
  @Tag("DB-007")
  void enforcesReferencesAndRequiredColumns() {
    assertThatThrownBy(() ->
            insertAsService(
                "insert into project_member values ('"
                    + UUID.randomUUID()
                    + "', 's', 'DEVELOPER', now(), now(), 's', 's')"))
        .isInstanceOfSatisfying(
            SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("23503"));
    assertThatThrownBy(
            () -> insertAsService("insert into project (id) values ('" + UUID.randomUUID() + "')"))
        .isInstanceOfSatisfying(
            SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("23502"));
  }

  private void insertAsService(String sql) throws SQLException {
    try (Connection connection = database.asService();
        Statement statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }

  @Test
  void theServiceRoleCannotChangeOrRemoveAuditEvents() throws Exception {
    String id = createProject(unique("admin"));
    for (String statement :
        List.of(
            "update audit_event set actor_subject = 'someone else'",
            "delete from audit_event",
            "truncate audit_event",
            "drop table audit_event",
            "alter table audit_event disable trigger all")) {
      assertThatThrownBy(() -> insertAsService(statement))
          .as(statement)
          .isInstanceOfSatisfying(
              SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("42501"));
    }
    assertThat(auditEvents(id)).isEqualTo(1);
  }

  @Test
  @Tag("TX-002")
  @Tag("TX-003")
  @Tag("CONS-001")
  void writesNothingWhenTheAuditEventCannotBeWritten() {
    String admin = unique("admin");
    Project project = newProject(admin);
    // Longer than the column: the insert of the event, the last one, fails.
    AuditEvent unwritable = event(project, admin, "t".repeat(33));

    assertThatThrownBy(() -> store.create(project, unwritable))
        .isInstanceOf(DataIntegrityViolationException.class);

    assertThat(rows("project", project)).isZero();
    assertThat(rows("project_member", project)).isZero();

    store.create(project, event(project, admin, ""));
    Project change = project.withRequiresSecondApprover(true);
    assertThatThrownBy(() -> store.update(change, unwritable))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThat(store.findForMember(project.id(), admin)).contains(project);
  }

  @Test
  @Tag("DB-011")
  @Tag("CON-004")
  @Tag("TX-008")
  void refusesChangeBasedOnStaleVersion() throws Exception {
    String admin = unique("admin");
    Project project = newProject(admin);
    store.create(project, event(project, admin, ""));
    store.update(project.withRequiresSecondApprover(true), event(project, admin, ""));

    assertThatThrownBy(() -> store.update(project, event(project, admin, "")))
        .isInstanceOf(ConcurrentProjectChangeException.class);
    assertThat(rows("audit_event", project)).isEqualTo(2);

    MvcResult stale =
        putMembers(issuer.token(admin), project.id().value().toString(), members(0, admin))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CONCURRENT_CHANGE"))
            .andReturn();
    assertThat(Contract.violations(stale)).isEmpty();
  }

  @Test
  @Tag("TX-006")
  void doesNotShowUncommittedData() throws Exception {
    String admin = unique("admin");
    String id = createProject(admin);
    try (Connection other = database.asOwner();
        Statement statement = other.createStatement()) {
      other.setAutoCommit(false);
      statement.execute(
          "update project set requires_second_approver = true where id = '" + id + "'");

      getProject(issuer.token(admin), id)
          .andExpect(jsonPath("$.requiresSecondApprover").value(false));
      other.rollback();
    }
  }

  @Test
  @Tag("CON-002")
  void createsOneProjectForConcurrentRequestsWithOneName() throws Exception {
    String admin = unique("admin");
    String token = issuer.token(admin);
    String body = "{\"name\":\"" + unique("raced") + "\"}";
    Callable<Integer> create = () -> postProject(token, body).andReturn().getResponse().getStatus();

    List<Integer> statuses = Concurrently.run(Collections.nCopies(8, create));

    assertThat(statuses).containsOnlyOnce(201).containsOnly(201, 409);
    perform(get("/v1/projects"), token).andExpect(jsonPath("$.items.length()").value(1));
  }

  @Test
  @Tag("CON-001")
  void losesNoConcurrentMemberChange() throws Exception {
    String admin = unique("admin");
    String id = createProject(admin);
    List<Callable<Integer>> changes = new ArrayList<>();
    for (int i = 0; i < 8; i++) {
      // Each was composed from version 0, so applying two of them would drop one person.
      String body = members(0, admin, unique("dev" + i));
      changes.add(
          () -> putMembers(issuer.token(admin), id, body).andReturn().getResponse().getStatus());
    }

    List<Integer> statuses = Concurrently.run(changes);

    assertThat(statuses).containsOnlyOnce(200).containsOnly(200, 409);
    getProject(issuer.token(admin), id)
        .andExpect(jsonPath("$.version").value(1))
        .andExpect(jsonPath("$.members.length()").value(2));
    assertThat(auditEvents(id)).isEqualTo(2);
  }

  @Test
  @Tag("CON-003")
  @Tag("CON-007")
  void keepsAnAdministratorWhenTwoRemoveEachOther() throws Exception {
    String first = unique("admin-1");
    String second = unique("admin-2");
    String id = createProject(first);
    String both =
        "{\"version\":0,\"members\":[{\"subject\":\"%s\",\"roles\":[\"ADMINISTRATOR\"]},"
                .formatted(first)
            + "{\"subject\":\"%s\",\"roles\":[\"ADMINISTRATOR\"]}]}".formatted(second);
    putMembers(issuer.token(first), id, both).andExpect(status().isOk());

    List<Integer> statuses =
        Concurrently.run(
            List.of(
                () ->
                    putMembers(issuer.token(first), id, members(1, first))
                        .andReturn()
                        .getResponse()
                        .getStatus(),
                () ->
                    putMembers(issuer.token(second), id, members(1, second))
                        .andReturn()
                        .getResponse()
                        .getStatus()));

    // The loser finds a newer version, or finds itself no longer a member.
    assertThat(statuses).containsOnlyOnce(200);
    assertThat(
            database.count(
                "select count(*) from project_member where project_id = ?::uuid"
                    + " and member_role = 'ADMINISTRATOR'",
                id))
        .isEqualTo(1);
  }

  @Test
  @Tag("RESOURCE-001")
  @Tag("RESOURCE-007")
  void returnsConnectionsAfterSuccessAndFailure() throws Exception {
    String admin = unique("admin");
    String id = createProject(admin);
    for (int i = 0; i < 15; i++) {
      putMembers(issuer.token(admin), id, members(99, admin)).andExpect(status().isConflict());
      getProject(issuer.token(unique("x")), id).andExpect(status().isNotFound());
    }

    await().atMost(Duration.ofSeconds(5)).until(() -> activeConnections() == 0);
    getProject(issuer.token(admin), id).andExpect(status().isOk());
  }

  @Test
  @Tag("RESOURCE-002")
  void refusesMoreConnectionsThanThePoolHas() throws Exception {
    int limit = ((HikariDataSource) dataSource).getMaximumPoolSize();
    List<Connection> held = new ArrayList<>();
    try {
      for (int i = 0; i < limit; i++) {
        held.add(dataSource.getConnection());
      }
      assertThatThrownBy(dataSource::getConnection)
          .isInstanceOf(SQLTransientConnectionException.class);
    } finally {
      for (Connection connection : held) {
        connection.close();
      }
    }
  }
}
