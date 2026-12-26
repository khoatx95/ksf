package com.kbi.etl.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * The database of a shop, which only allows TLS. Its owner made a user for the capture, a
 * publication and the rights that the runbook names.
 */
public final class ShopDatabase implements AutoCloseable {

  /** The user of the connector. */
  public static final String READER = "etl_reader";

  /** The password of the reader. */
  public static final String READER_PASSWORD = UUID.randomUUID().toString();

  private final PostgreSQLContainer container;

  /** Starts it with two customers. */
  public ShopDatabase() {
    container =
        new PostgreSQLContainer(
                DockerImageName.parse(Database.IMAGE).asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("shop")
            .withCopyToContainer(Transferable.of(StubSource.certificate()), "/tls/cert.pem")
            .withCopyToContainer(Transferable.of(StubSource.privateKey()), "/tls/key.pem");
    container.withCommand(
        "sh",
        "-c",
        "cp /tls/*.pem /etc/postgresql-common/ && cd /etc/postgresql-common"
            + " && chown postgres cert.pem key.pem && chmod 600 key.pem"
            + " && exec docker-entrypoint.sh postgres -c wal_level=logical -c ssl=on"
            + " -c ssl_cert_file=/etc/postgresql-common/cert.pem"
            + " -c ssl_key_file=/etc/postgresql-common/key.pem");
    container.start();
    execute(
        """
        create table customers (
          customer_id bigint primary key, name text, email text, national_id text, city text,
          updated_at timestamptz not null default now(), notes text);
        create table salaries (employee_id bigint primary key, amount bigint);
        insert into customers values (1, 'Ada', 'ada@example.com', 'ID-1', 'Hanoi', now(), 'a');
        insert into customers values (2, 'Bob', 'bob@example.com', 'ID-2', 'Hue', now(), 'b');
        create user %s with login replication password '%s';
        grant select (customer_id, name, email, city, updated_at) on customers to %s;
        create publication etl_shop_db for table customers;
        """
            .formatted(READER, READER_PASSWORD, READER));
  }

  /** The address that a source is registered with. */
  public String endpoint() {
    return "postgresql+tls://localhost:" + container.getMappedPort(5432) + "/shop";
  }

  /** Runs statements as the owner, in one transaction. */
  public void execute(String statements) {
    run(statements, container.getUsername(), container.getPassword());
  }

  /** Runs statements as the user of the connector. */
  public void executeAsReader(String statements) {
    run(statements, READER, READER_PASSWORD);
  }

  private void run(String statements, String user, String password) {
    try (Connection connection =
            DriverManager.getConnection(container.getJdbcUrl(), user, password);
        Statement statement = connection.createStatement()) {
      statement.execute(statements);
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  @Override
  public void close() {
    container.close();
  }
}
