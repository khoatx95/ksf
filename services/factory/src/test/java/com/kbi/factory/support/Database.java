package com.kbi.factory.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * The PostgreSQL of the integration tests, the production engine at a pinned image. As in delivery,
 * the owner migrates and the service connects as factory_app, which only reads and writes rows.
 */
public final class Database {

  public static final String IMAGE =
      "postgres:17-alpine@sha256:84962f84a57fd2e6333de040999ad81cb6497e10bbf428579955fec06c5db325";
  public static final String OWNER = "factory";
  public static final String RUNTIME = "factory_app";

  private static final String OWNER_PASSWORD = UUID.randomUUID().toString();
  private static final String RUNTIME_PASSWORD = UUID.randomUUID().toString();

  private static @Nullable Database shared;

  private final PostgreSQLContainer container;

  private Database() {
    container =
        new PostgreSQLContainer(DockerImageName.parse(IMAGE).asCompatibleSubstituteFor("postgres"))
            .withDatabaseName(OWNER)
            .withUsername(OWNER)
            .withPassword(OWNER_PASSWORD);
    // Each cached application context of the tests keeps its own pool open.
    container.withCommand("postgres", "-c", "fsync=off", "-c", "max_connections=300");
    container.start();
    createRuntimeRole(container.getJdbcUrl());
  }

  /** The database shared by the tests of one JVM; started on first use. */
  public static synchronized Database shared() {
    if (shared == null) {
      shared = new Database();
    }
    return shared;
  }

  /** A database of its own, for a test that breaks or migrates it. */
  public static Database fresh() {
    return new Database();
  }

  /** Points the application at this database with the runtime and owner roles. */
  public void register(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", container::getJdbcUrl);
    registry.add("spring.datasource.username", () -> RUNTIME);
    registry.add("spring.datasource.password", () -> RUNTIME_PASSWORD);
    registry.add("spring.flyway.user", () -> OWNER);
    registry.add("spring.flyway.password", () -> OWNER_PASSWORD);
  }

  /** The JDBC URL. */
  public String url() {
    return container.getJdbcUrl();
  }

  /** A connection with the schema owner role. */
  public Connection asOwner() throws SQLException {
    return DriverManager.getConnection(container.getJdbcUrl(), OWNER, OWNER_PASSWORD);
  }

  /** A connection with the service's data-only role. */
  public Connection asService() throws SQLException {
    return DriverManager.getConnection(container.getJdbcUrl(), RUNTIME, RUNTIME_PASSWORD);
  }

  /** The generated password of the owner role. */
  public String ownerPassword() {
    return OWNER_PASSWORD;
  }

  /** Stops the database. */
  public void stop() {
    container.stop();
  }

  /** Runs one statement as the owner. */
  public void execute(String sql) {
    try (Connection connection = asOwner();
        Statement statement = connection.createStatement()) {
      statement.execute(sql);
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  /** The single number a query returns, asked as the owner. */
  public long count(String sql, Object... parameters) {
    try (Connection connection = asOwner();
        PreparedStatement statement = connection.prepareStatement(sql)) {
      for (int i = 0; i < parameters.length; i++) {
        statement.setObject(i + 1, parameters[i]);
      }
      try (ResultSet result = statement.executeQuery()) {
        result.next();
        return result.getLong(1);
      }
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  /** The password is random and passed as a literal built by the server's own quoting. */
  private static void createRuntimeRole(String url) {
    try (Connection connection = DriverManager.getConnection(url, OWNER, OWNER_PASSWORD);
        PreparedStatement quote =
            connection.prepareStatement(
                "select format('create role factory_app login password %L', ?::text)")) {
      quote.setString(1, RUNTIME_PASSWORD);
      try (ResultSet result = quote.executeQuery();
          Statement create = connection.createStatement()) {
        result.next();
        create.execute(result.getString(1));
      }
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }
}
