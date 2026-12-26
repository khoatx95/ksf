package com.kbi.etl.adapter.out.persistence;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.postgresql.PGConnection;

/** Prepares the warehouse as its owner; afterwards the service uses only the role that loads it. */
public final class WarehouseSetup {

  private WarehouseSetup() {}

  /**
   * Migrates its schemas and gives each role its password.
   *
   * @param passwords by role; the server gets only their hashes
   */
  public static void prepare(
      String url, String owner, String password, Map<String, String> passwords) {
    Flyway.configure()
        .dataSource(url, owner, password)
        .locations("classpath:db/warehouse")
        .load()
        .migrate();
    try (Connection connection = DriverManager.getConnection(url, owner, password)) {
      PGConnection server = connection.unwrap(PGConnection.class);
      for (Map.Entry<String, String> role : passwords.entrySet()) {
        server.alterUserPassword(role.getKey(), role.getValue().toCharArray(), "scram-sha-256");
      }
    } catch (SQLException e) {
      throw new IllegalStateException("The roles of the warehouse cannot be prepared", e);
    }
  }
}
