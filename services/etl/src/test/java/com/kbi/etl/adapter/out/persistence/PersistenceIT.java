package com.kbi.etl.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.application.port.out.SourceStore;
import com.kbi.etl.domain.exception.ConflictException;
import com.kbi.etl.domain.model.AuditAction;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.Classification;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceDefinition;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceType;
import com.kbi.etl.support.ApiTest;
import com.kbi.etl.support.Concurrently;
import com.kbi.etl.support.Contract;
import com.zaxxer.hikari.HikariDataSource;
import java.net.URI;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import javax.sql.DataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.MvcResult;

/** What the stores write, what the database refuses, and what stays consistent. */
class PersistenceIT extends ApiTest {

  private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");

  @Autowired private SourceStore store;
  @Autowired private DataSource dataSource;

  private static Source source(String name) {
    return new Source(
        new SourceName(name),
        1,
        new SourceDefinition(
            SourceType.REST_API,
            URI.create("https://api.example.com/"),
            new DatasetName("orders"),
            "0 * * * *",
            "team",
            null,
            Classification.PUBLIC,
            null,
            Map.of("page.size", "10"),
            true),
        NOW,
        "tester");
  }

  private static AuditEvent event(Source source, String traceId) {
    return new AuditEvent(
        UUID.randomUUID(),
        "tester",
        AuditAction.SOURCE_REGISTERED,
        "source/" + source.name().value(),
        NOW,
        traceId);
  }

  private long rows(String table, String name) {
    return database.count("select count(*) from " + table + " where source_name = ?", name);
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
  void writesSourceWithItsEventAndReadsItBack() {
    Source source = source(unique("stored"));
    store.insert(source, event(source, "trace"));

    assertThat(store.find(source.name())).contains(source);
    assertThat(
            database.count(
                "select count(*) from source where source_name = ? and created_by = 'tester'"
                    + " and created_at = '2026-12-22T10:00:00Z' and updated_at = created_at",
                source.name().value()))
        .isEqualTo(1);
    assertThat(
            database.count(
                "select count(*) from audit_event where target_resource = ?",
                "source/" + source.name().value()))
        .isEqualTo(1);
  }

  @Test
  @Tag("TX-002")
  @Tag("TX-003")
  @Tag("CONS-001")
  void writesNothingWhenTheAuditEventCannotBeWritten() {
    Source source = source(unique("rolled-back"));
    // Longer than the column: the insert of the event, the last one, fails.
    AuditEvent unwritable = event(source, "t".repeat(33));
    assertThatThrownBy(() -> store.insert(source, unwritable))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThat(rows("source", source.name().value())).isZero();
    assertThat(rows("source_version", source.name().value())).isZero();
  }

  @Test
  @Tag("DB-011")
  @Tag("CON-004")
  @Tag("TX-008")
  void refusesChangeBasedOnStaleVersion() throws Exception {
    String name = registered("orders");
    change(admin(), name, 1, definition("owner", "\"b\"")).andExpect(status().isOk());
    MvcResult stale =
        change(admin(), name, 1, definition("owner", "\"c\""))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CONCURRENT_CHANGE"))
            .andReturn();
    assertThat(Contract.violations(stale)).isEmpty();
    Source old = store.findVersion(new SourceName(name), 1).orElseThrow();
    Source next = old.changedTo(old.definition(), NOW, "late");
    assertThatThrownBy(() -> store.update(next, event(next, "")))
        .isInstanceOf(ConflictException.class);
    assertThat(rows("source_version", name)).isEqualTo(2);
  }

  @Test
  @Tag("DB-006")
  @Tag("DB-007")
  void enforcesReferencesAndRequiredColumns() {
    for (var refused :
        Map.of(
                "23503",
                "insert into source_version select 'no-such-source', version_no, source_type,"
                    + " endpoint_uri, dataset_name, schedule_cron, owner_contact, ordering_key,"
                    + " data_classification, credential_path, source_options, is_enabled, now(),"
                    + " now(), 'x', 'x' from source_version limit 1",
                "23502",
                "insert into source (source_name) values ('incomplete')")
            .entrySet()) {
      assertThatThrownBy(
              () -> {
                registered("orders");
                try (Connection connection = database.asService();
                    Statement statement = connection.createStatement()) {
                  statement.execute(refused.getValue());
                }
              })
          .isInstanceOfSatisfying(
              SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo(refused.getKey()));
    }
  }

  @Test
  @Tag("TX-006")
  void doesNotShowUncommittedData() throws Exception {
    String name = registered("orders");
    try (Connection other = database.asOwner();
        Statement statement = other.createStatement()) {
      other.setAutoCommit(false);
      statement.execute(
          "update source_version set owner_contact = 'dirty' where source_name = '" + name + "'");
      getPath(reader(), "/v1/sources/" + name)
          .andExpect(jsonPath("$.definition.owner").value("data-team@example.com"));
      other.rollback();
    }
  }

  @Test
  @Tag("CON-002")
  void registersOneSourceForConcurrentRequestsWithOneName() throws Exception {
    String token = admin();
    String name = unique("raced");
    Callable<Integer> create =
        () -> register(token, name, definition()).andReturn().getResponse().getStatus();
    assertThat(Concurrently.run(Collections.nCopies(8, create)))
        .containsOnlyOnce(201)
        .containsOnly(201, 409);
  }

  @Test
  @Tag("CON-001")
  @Tag("CON-003")
  @Tag("CON-007")
  @Tag("CON-006")
  void losesNoConcurrentChange() throws Exception {
    String token = admin();
    String name = registered("raced");
    List<Callable<Integer>> changes = new ArrayList<>();
    for (int i = 0; i < 8; i++) {
      String definition = definition("owner", "\"owner-" + i + "\"");
      changes.add(() -> change(token, name, 1, definition).andReturn().getResponse().getStatus());
    }
    assertThat(Concurrently.run(changes)).containsOnlyOnce(200).containsOnly(200, 409);
    assertThat(rows("source_version", name)).isEqualTo(2);
    assertThat(
            database.count(
                "select count(*) from audit_event where target_resource = ?",
                "source/" + name + "/2"))
        .isEqualTo(1);
  }

  @Test
  @Tag("RESOURCE-001")
  @Tag("RESOURCE-007")
  @Tag("RESOURCE-003")
  void returnsConnectionsAfterSuccessAndFailure() throws Exception {
    String name = registered("orders");
    for (int i = 0; i < 15; i++) {
      change(admin(), name, 99, definition()).andExpect(status().isConflict());
      register(admin(), name, definition()).andExpect(status().isConflict());
    }
    await().atMost(Duration.ofSeconds(5)).until(() -> activeConnections() == 0);
    getPath(reader(), "/v1/sources/" + name).andExpect(status().isOk());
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
