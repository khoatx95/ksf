package com.kbi.etl.support;

import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** The database of the warehouse and the server of dbt, from the image's own requirements. */
public final class MartWarehouse {

  private static final String OWNER = "etl_warehouse";
  private static final String PASSWORD = UUID.randomUUID().toString();

  private static @Nullable MartWarehouse shared;

  private final PostgreSQLContainer container;
  private final int port = KafkaBroker.freePort();

  private MartWarehouse() throws IOException {
    Path python = Path.of("target", "dbt", "bin", "python").toAbsolutePath();
    if (!Files.exists(python)) {
      throw new IllegalStateException(
          "Install dbt first: ./mvnw exec:exec@dbt-environment exec:exec@dbt-packages");
    }
    container =
        new PostgreSQLContainer(
                DockerImageName.parse(Database.IMAGE).asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("warehouse")
            .withUsername(OWNER)
            .withPassword(PASSWORD)
            .withCommand("postgres", "-c", "fsync=off");
    container.start();
    ProcessBuilder command =
        new ProcessBuilder(python.toString(), Path.of("dbt", "server.py").toString())
            .redirectErrorStream(true)
            .redirectOutput(Path.of("target", "dbt.log").toFile());
    command
        .environment()
        .putAll(
            Map.of(
                "ETL_DBT_PORT",
                Integer.toString(port),
                "ETL_DBT_PASSWORD",
                PASSWORD,
                "ETL_DBT_WAREHOUSE_HOST",
                container.getHost(),
                "ETL_DBT_WAREHOUSE_PORT",
                Integer.toString(container.getFirstMappedPort()),
                "ETL_DBT_WAREHOUSE_PASSWORD",
                PASSWORD,
                "ETL_DBT_WORK_DIRECTORY",
                Files.createTempDirectory("dbt").toString(),
                "PYTHONDONTWRITEBYTECODE",
                "1"));
    Process process = command.start();
    Runtime.getRuntime().addShutdownHook(new Thread(process::destroyForcibly));
    await().atMost(Duration.ofSeconds(30)).until(() -> status("GET", "/health", null) == 200);
  }

  /** The warehouse shared by the tests of one JVM; started on first use. */
  public static synchronized MartWarehouse shared() {
    if (shared == null) {
      try {
        shared = new MartWarehouse();
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
    return shared;
  }

  /** Points the application at it. */
  public void register(DynamicPropertyRegistry registry) {
    registry.add("etl.warehouse.url", container::getJdbcUrl);
    for (String user : List.of("owner", "sink", "dbt", "reader", "api", "dashboards")) {
      registry.add("etl.warehouse.passwords." + user, () -> PASSWORD);
    }
    // The same for every application of the JVM, because all of them watch the workspaces.
    registry.add("etl.sharing.workspace-limit", () -> "2MB");
    registry.add("etl.warehouse.dbt.url", () -> "http://localhost:" + port);
    registry.add("etl.warehouse.dbt.password", () -> PASSWORD);
  }

  /** A connection with one of the roles. */
  public Connection as(String role) throws SQLException {
    return DriverManager.getConnection(container.getJdbcUrl(), role, PASSWORD);
  }

  /** Gives an analyst the password that the directory has in the deployment. */
  public void admit(String analyst) {
    execute("alter role \"" + analyst + "\" password '" + PASSWORD + "'");
  }

  /** Connections with one of the roles. */
  public DataSource source(String role) {
    return new DriverManagerDataSource(container.getJdbcUrl(), role, PASSWORD);
  }

  /** Runs a statement as the owner. */
  public void execute(String sql) {
    execute(OWNER, sql);
  }

  /** Runs a statement as the role; a failure is the exception of the driver. */
  public void execute(String role, String sql) {
    try (Connection connection = as(role);
        Statement statement = connection.createStatement()) {
      statement.execute(sql);
    } catch (SQLException e) {
      throw new UncheckedSqlException(e);
    }
  }

  /** The rows as text, asked as the role. */
  public List<List<String>> rows(String role, String sql) {
    List<List<String>> rows = new ArrayList<>();
    try (Connection connection = as(role);
        Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery(sql)) {
      while (result.next()) {
        List<String> row = new ArrayList<>();
        for (int i = 1; i <= result.getMetaData().getColumnCount(); i++) {
          row.add(String.valueOf(result.getString(i)));
        }
        rows.add(row);
      }
    } catch (SQLException e) {
      throw new UncheckedSqlException(e);
    }
    return rows;
  }

  /** The status of the answer of dbt's server; 0 when it does not listen. */
  public int status(String method, String path, @Nullable String password)
      throws InterruptedException {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .method(method, HttpRequest.BodyPublishers.noBody());
    if (password != null) {
      request.header("Authorization", "Bearer " + password);
    }
    try (HttpClient client = HttpClient.newHttpClient()) {
      return client.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    } catch (IOException e) {
      return 0;
    }
  }

  /** What the database answered instead of rows. */
  public static final class UncheckedSqlException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String state;

    UncheckedSqlException(SQLException cause) {
      super(cause);
      this.state = String.valueOf(cause.getSQLState());
    }

    /** The SQLSTATE of the answer. */
    public String state() {
      return state;
    }
  }
}
