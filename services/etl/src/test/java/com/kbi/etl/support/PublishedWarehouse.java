package com.kbi.etl.support;

import com.kbi.etl.adapter.out.persistence.WarehouseSetup;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** A warehouse with the published tables, which the tests fill themselves instead of dbt. */
public final class PublishedWarehouse {

  /** When the marts were refreshed. */
  public static final Instant REFRESHED = Instant.parse("2026-01-31T04:05:06Z");

  private static final String OWNER = "etl_warehouse";
  private static final String PASSWORD = UUID.randomUUID().toString();

  private static @Nullable PublishedWarehouse shared;

  private final PostgreSQLContainer container;

  private PublishedWarehouse() {
    container =
        new PostgreSQLContainer(
                DockerImageName.parse(Database.IMAGE).asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("warehouse")
            .withUsername(OWNER)
            .withPassword(PASSWORD)
            .withCommand("postgres", "-c", "fsync=off", "-c", "log_statement=all");
    container.start();
    WarehouseSetup.prepare(
        container.getJdbcUrl(),
        OWNER,
        PASSWORD,
        Map.of("etl_sink", PASSWORD, "etl_dbt", PASSWORD, "etl_api", PASSWORD));
    execute(
        "etl_dbt",
        """
        create table marts.orders_by_day (changed_on date, order_status text, currency_code text,
          order_count bigint, amount_cents bigint);
        create unique index on marts.orders_by_day (changed_on, order_status, currency_code);
        insert into marts.orders_by_day select date '2026-01-01' + n, 'PAID', 'EUR', n, n * 100
          from generate_series(0, 29) n;
        create table marts.order_deliveries (order_id text, order_status text, amount_cents bigint,
          currency_code text, order_changed_at timestamptz, shipment_count bigint,
          delivered_count bigint, shipment_changed_at timestamptz);
        insert into marts.order_deliveries select 'o-' || lpad(n::text, 7, '0'),
            case n % 4 when 0 then 'OPEN' else 'PAID' end, n, 'EUR', '2026-01-01T00:00:00.5Z', 0, 0,
            null
          from generate_series(1, 200000) n;
        create unique index on marts.order_deliveries (order_id);
        create table marts.customer_changes (customer_id bigint, changed_at timestamptz,
          change_id text, is_deleted boolean, customer_name text, city_name text);
        insert into marts.customer_changes values
          (1, '2026-01-02T03:04:05Z', '3:a:1', false, 'Ada', 'Bonn'),
          (1, '2026-01-02T03:04:06Z', '3:a:2', true, null, null),
          (2, '2026-01-02T03:04:05Z', E'\\u00fc', false, 'Bo', 'Rome');
        create table marts.secret_plans (plan text);
        grant select on all tables in schema marts to etl_reader;
        """);
    execute(
        "etl_sink",
        """
        create table raw.gold_order_totals (changed_on date, status text, currency text,
          orders bigint, amount_cents bigint);
        insert into raw.gold_order_totals values ('2026-01-01', 'PAID', 'EUR', 2, 300);
        insert into raw.lakehouse_table (table_name, table_version, column_types)
          values ('order-totals', 3, 'as above');
        """);
  }

  /** The warehouse shared by the tests of one JVM; started on first use. */
  public static synchronized PublishedWarehouse shared() {
    if (shared == null) {
      shared = new PublishedWarehouse();
    }
    return shared;
  }

  /** Points the data API at it. */
  public void register(DynamicPropertyRegistry registry) {
    registry.add("etl.data-api.url", container::getJdbcUrl);
    registry.add("etl.data-api.password", () -> PASSWORD);
  }

  /** Says in the database of the service that the marts were published. */
  public static void publish(Database database) {
    for (String mart : List.of("orders_by_day", "order_deliveries", "customer_changes")) {
      database.execute(
          "insert into mart (mart_name, owner_name, refreshed_within_seconds, refreshed_at,"
              + " row_count, failed_tests, created_at, updated_at, created_by, updated_by) values"
              + " ('"
              + mart
              + "', 'me', 3600, '"
              + REFRESHED
              + "', 1, '', now(), now(), 'me', 'me') on conflict (mart_name)"
              + " do update set refreshed_at = excluded.refreshed_at");
    }
  }

  /** Runs statements as the role; a failure is the exception of the driver. */
  public void execute(String role, String sql) {
    try (Connection connection =
            DriverManager.getConnection(container.getJdbcUrl(), role, PASSWORD);
        Statement statement = connection.createStatement()) {
      statement.execute(sql);
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }

  /** How many statements about the table the database has got so far. */
  public long statements(String table) {
    return container.getLogs().lines().filter(line -> line.contains(table)).count();
  }
}
