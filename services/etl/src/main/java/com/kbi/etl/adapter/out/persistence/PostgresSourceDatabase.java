package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.result.DatabaseReport;
import com.kbi.etl.application.model.result.Secret;
import com.kbi.etl.application.port.out.SourceDatabase;
import com.kbi.etl.domain.exception.SourceUnavailableException;
import com.kbi.etl.domain.model.Capture;
import com.kbi.etl.domain.model.CapturedData;
import com.kbi.etl.domain.model.Source;
import java.net.URI;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** Asks a PostgreSQL source as the user of its connector. */
public final class PostgresSourceDatabase implements SourceDatabase {

  private static final String RETAINED =
      "select coalesce(max(pg_wal_lsn_diff(pg_current_wal_lsn(), restart_lsn)), 0)::bigint"
          + " from pg_replication_slots where slot_name = ?";

  private static final String SUPERUSER =
      "select 'is more than a reader' from pg_roles where rolname = current_user"
          + " and (rolsuper or rolcreaterole or rolcreatedb or rolbypassrls)";

  /** Tables and views outside of the system's own schemas, with what the user may do with them. */
  private static final String TABLES =
      """
      select s.nspname || '.' || c.relname,
             has_table_privilege(c.oid, 'insert, update, delete, truncate')
        from pg_class c
        join pg_namespace s on s.oid = c.relnamespace
       where c.relkind in ('r', 'p', 'v', 'm', 'f')
         and s.nspname <> 'information_schema'
         and s.nspname not like 'pg\\_%'
         and has_schema_privilege(s.oid, 'usage')
         and (has_any_column_privilege(c.oid, 'select')
              or has_table_privilege(c.oid, 'insert, update, delete, truncate'))
      """;

  private final @Nullable String authorities;

  /**
   * Connects over TLS and checks the name in the certificate.
   *
   * @param authorities a file with the certificates to trust instead of the public ones
   */
  public PostgresSourceDatabase(@Nullable String authorities) {
    this.authorities = authorities;
  }

  @Override
  public DatabaseReport inspect(Source source, Capture capture, Secret credential) {
    URI endpoint = Objects.requireNonNull(source.definition().endpoint());
    String url =
        "jdbc:postgresql://"
            + endpoint.getHost()
            + (endpoint.getPort() < 0 ? "" : ":" + endpoint.getPort())
            + endpoint.getPath();
    try (Connection connection = DriverManager.getConnection(url, properties(credential))) {
      List<String> excess = new ArrayList<>();
      Set<String> listed =
          capture.data().stream().map(CapturedData::name).collect(Collectors.toSet());
      try (PreparedStatement superuser = connection.prepareStatement(SUPERUSER);
          ResultSet row = superuser.executeQuery()) {
        if (row.next()) {
          excess.add(row.getString(1));
        }
      }
      try (PreparedStatement tables = connection.prepareStatement(TABLES);
          ResultSet row = tables.executeQuery()) {
        while (row.next()) {
          if (row.getBoolean(2)) {
            excess.add("writes " + row.getString(1));
          } else if (!listed.contains(row.getString(1))) {
            excess.add("reads " + row.getString(1));
          }
        }
      }
      return new DatabaseReport(retained(connection, capture.slot()), excess);
    } catch (SQLException e) {
      throw new SourceUnavailableException("PostgreSQL answered " + e.getSQLState(), e);
    }
  }

  private static long retained(Connection connection, String slot) throws SQLException {
    try (PreparedStatement retained = connection.prepareStatement(RETAINED)) {
      retained.setString(1, slot);
      try (ResultSet row = retained.executeQuery()) {
        return row.next() ? row.getLong(1) : 0;
      }
    }
  }

  private Properties properties(Secret credential) {
    Properties properties = new Properties();
    properties.setProperty("user", credential.field("username"));
    properties.setProperty("password", credential.field("password"));
    properties.setProperty("sslmode", "verify-full");
    if (authorities == null) {
      properties.setProperty("sslfactory", "org.postgresql.ssl.DefaultJavaSSLFactory");
    } else {
      properties.setProperty("sslrootcert", authorities);
    }
    properties.setProperty("connectTimeout", "10");
    properties.setProperty("socketTimeout", "20");
    properties.setProperty("ApplicationName", "etl capture supervisor");
    return properties;
  }
}
