package com.kbi.factory.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.factory.support.Database;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The migrations on an empty database and on one that already holds data. */
class MigrationIT {

  private static Flyway flyway(Database database, String target) {
    return Flyway.configure()
        .dataSource(database.url(), Database.OWNER, database.ownerPassword())
        .target(target)
        .load();
  }

  @Test
  @Tag("MIG-001")
  @Tag("MIG-002")
  @Tag("MIG-003")
  @Tag("MIG-004")
  @Tag("MIG-005")
  void migratesEmptyThenPopulatedDatabaseKeepingData() {
    Database database = Database.fresh();
    try {
      assertThat(flyway(database, "1").migrate().migrationsExecuted).isEqualTo(1);
      database.execute(
          "insert into project values ('00000000-0000-0000-0000-000000000001', 'kept', false, 0,"
              + " now(), now(), 's', 's')");

      assertThat(flyway(database, "latest").migrate().success).isTrue();

      flyway(database, "latest").validate();
      assertThat(database.count("select count(*) from project where project_name = 'kept'"))
          .isEqualTo(1);
      assertThat(
              database.count(
                  "select count(*) from pg_constraint where conname in ('pk_project',"
                      + " 'uk_project_name', 'pk_project_member', 'fk_project_member_project',"
                      + " 'ck_project_member_role', 'pk_audit_event', 'fk_audit_event_project')"))
          .isEqualTo(7);
      assertThat(
              database.count(
                  "select count(*) from pg_indexes where indexname in"
                      + " ('ix_project_member_subject', 'ix_audit_event_project_time')"))
          .isEqualTo(2);
    } finally {
      database.stop();
    }
  }
}
