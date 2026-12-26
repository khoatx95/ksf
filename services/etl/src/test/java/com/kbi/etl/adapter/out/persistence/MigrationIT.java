package com.kbi.etl.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.etl.support.Database;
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
      database.execute("insert into source values ('kept', 1, now(), now(), 's', 's')");

      assertThat(flyway(database, "latest").migrate().success).isTrue();

      flyway(database, "latest").validate();
      assertThat(database.count("select count(*) from source where source_name = 'kept'"))
          .isEqualTo(1);
      assertThat(
              database.count(
                  "select count(*) from pg_constraint where conname in ('pk_source',"
                      + " 'pk_source_version', 'fk_source_version_source', 'pk_audit_event',"
                      + " 'ck_source_version_classification')"))
          .isEqualTo(5);
      assertThat(
              database.count(
                  "select count(*) from pg_indexes where indexname in"
                      + " ('ix_source_version_dataset', 'ix_audit_event_time')"))
          .isEqualTo(2);
    } finally {
      database.stop();
    }
  }
}
