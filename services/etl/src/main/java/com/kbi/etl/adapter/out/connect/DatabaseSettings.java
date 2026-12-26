package com.kbi.etl.adapter.out.connect;

import com.kbi.etl.domain.exception.InvalidSourceException;
import com.kbi.etl.domain.model.Capture;
import com.kbi.etl.domain.model.CapturedData;
import com.kbi.etl.domain.model.Source;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The settings of the connectors that read the log of a database. */
final class DatabaseSettings {

  private DatabaseSettings() {}

  static Map<String, String> postgres(Source source, Capture capture) {
    Map<String, String> settings = common(source, capture, 5432);
    settings.put("connector.class", "io.debezium.connector.postgresql.PostgresConnector");
    settings.put("database.dbname", databaseName(source));
    settings.put("database.sslmode", "verify-full");
    settings.put("database.sslfactory", "org.postgresql.ssl.DefaultJavaSSLFactory");
    settings.put("plugin.name", "pgoutput");
    settings.put("slot.name", capture.slot());
    // Made by the owner of the database: the user here may only replicate and read (FR-005).
    settings.put("publication.name", capture.slot());
    settings.put("publication.autocreate.mode", "disabled");
    return settings;
  }

  static Map<String, String> mysql(Source source, Capture capture) {
    String name = source.name().value();
    Map<String, String> settings = common(source, capture, 3306);
    settings.put("connector.class", "io.debezium.connector.mysql.MySqlConnector");
    settings.put("database.include.list", databaseName(source));
    settings.put("database.ssl.mode", "verify_identity");
    // Each reader of the log needs a number of its own.
    settings.put(
        "database.server.id", Integer.toString(100_000 + Math.floorMod(name.hashCode(), 900_000)));
    settings.put("include.schema.changes", "false");
    settings.put("schema.history.internal.kafka.bootstrap.servers", ConnectorSettings.KAFKA);
    settings.put("schema.history.internal.kafka.topic", "etl.capture-" + name + ".schema");
    settings.put("schema.history.internal.store.only.captured.tables.ddl", "true");
    return settings;
  }

  private static Map<String, String> common(Source source, Capture capture, int port) {
    URI endpoint = Objects.requireNonNull(source.definition().endpoint());
    Map<String, String> settings = new TreeMap<>();
    settings.put("exactly.once.support", "required");
    settings.put("database.hostname", Objects.requireNonNull(endpoint.getHost()));
    settings.put(
        "database.port", Integer.toString(endpoint.getPort() < 0 ? port : endpoint.getPort()));
    settings.put("database.user", ConnectorSettings.secret(source, "username"));
    settings.put("database.password", ConnectorSettings.secret(source, "password"));
    settings.put("topic.prefix", "capture." + source.name().value());
    settings.put(
        "table.include.list",
        ConnectorSettings.joined(capture, ",", item -> ConnectorSettings.literal(item.name())));
    settings.put("column.include.list", columns(capture, CapturedData::captured));
    if (capture.data().stream().anyMatch(item -> !item.masked().isEmpty())) {
      settings.put(
          "column.mask.with.3.chars", columns(capture, item -> List.copyOf(item.masked())));
    }
    settings.put("decimal.handling.mode", "string");
    settings.put("time.precision.mode", "isostring");
    settings.put("tombstones.on.delete", "false");
    // Without them a quiet table keeps the database from dropping the log of the busy ones.
    settings.put("heartbeat.interval.ms", "10000");
    settings.put("topic.creation.default.replication.factor", "-1");
    settings.put("topic.creation.default.partitions", "1");
    settings.put("value.converter", "org.apache.kafka.connect.json.JsonConverter");
    settings.put("value.converter.schemas.enable", "false");
    return settings;
  }

  /** The columns of the tables that have any, as {@code schema[.]table[.](a|b)}. */
  private static String columns(Capture capture, Function<CapturedData, List<String>> columns) {
    return capture.data().stream()
        .filter(item -> !columns.apply(item).isEmpty())
        .map(item ->
            columns.apply(item).stream()
                .sorted()
                .collect(
                    Collectors.joining("|", ConnectorSettings.literal(item.name()) + "[.](", ")")))
        .collect(Collectors.joining(","));
  }

  private static String databaseName(Source source) {
    String path = Objects.requireNonNull(source.definition().endpoint()).getPath();
    if (path == null || path.length() < 2) {
      throw new InvalidSourceException("The endpoint names the database: /name");
    }
    return path.substring(1);
  }
}
