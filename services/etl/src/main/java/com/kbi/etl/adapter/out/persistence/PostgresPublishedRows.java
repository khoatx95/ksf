package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.query.RowQuery;
import com.kbi.etl.application.model.result.PublishedColumn;
import com.kbi.etl.application.model.result.PublishedDataset;
import com.kbi.etl.application.port.out.PublishedRows;
import com.kbi.etl.domain.exception.DataUnavailableException;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.StringJoiner;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Reads the published tables as the role {@code etl_api}, which can do nothing else. */
public final class PostgresPublishedRows implements PublishedRows {

  private final JdbcClient warehouse;

  /** Reads with the connections of the role. */
  public PostgresPublishedRows(DataSource warehouse) {
    this.warehouse = JdbcClient.create(warehouse);
  }

  @Override
  public List<List<@Nullable Object>> read(RowQuery query) {
    List<PublishedColumn> columns = query.dataset().columns();
    List<Object> parameters = new ArrayList<>();
    String sql = sql(query, parameters);
    return asked(() ->
        warehouse.sql(sql).params(parameters).query((row, number) -> values(columns, row)).list());
  }

  @Override
  public Optional<Instant> loadedAt(String goldTable) {
    return asked(() ->
        warehouse
            .sql(
                "select updated_at from raw.lakehouse_table"
                    + " where table_name = ? and table_version >= 0")
            .param(goldTable)
            .query((row, number) -> row.getTimestamp(1).toInstant())
            .optional());
  }

  /** The names come from the reviewed catalog, and the values are parameters. */
  private static String sql(RowQuery query, List<Object> parameters) {
    PublishedDataset dataset = query.dataset();
    String key = names(dataset.key());
    StringJoiner conditions = new StringJoiner(" and ", " where ", "").setEmptyValue("");
    query
        .equal()
        .forEach((column, value) -> {
          conditions.add(quoted(column) + " = ?");
          parameters.add(parameter(value));
        });
    if (!query.after().isEmpty()) {
      conditions.add(
          "("
              + key
              + ") > ("
              + String.join(", ", Collections.nCopies(dataset.key().size(), "?"))
              + ")");
      query.after().forEach(value -> parameters.add(parameter(value)));
    }
    parameters.add(query.limit());
    return "select "
        + names(dataset.columns())
        + " from "
        + table(dataset)
        + conditions
        + " order by "
        + key
        + " limit ?";
  }

  private static String table(PublishedDataset dataset) {
    return dataset.isGold()
        ? "raw.\"gold_" + dataset.source().replace('-', '_') + "\""
        : "marts.\"" + dataset.source() + "\"";
  }

  private static String names(List<PublishedColumn> columns) {
    return columns.stream().map(PostgresPublishedRows::quoted).collect(Collectors.joining(", "));
  }

  private static String quoted(PublishedColumn column) {
    return "\"" + column.name() + "\"";
  }

  private static Object parameter(Object value) {
    return value instanceof Instant time ? time.atOffset(ZoneOffset.UTC) : value;
  }

  private static List<@Nullable Object> values(List<PublishedColumn> columns, ResultSet row)
      throws SQLException {
    List<@Nullable Object> values = new ArrayList<>();
    for (int i = 1; i <= columns.size(); i++) {
      Object value = row.getObject(i, javaType(columns.get(i - 1)));
      values.add(value instanceof OffsetDateTime time ? time.toInstant() : value);
    }
    return values;
  }

  private static Class<?> javaType(PublishedColumn column) {
    return switch (column.type().name()) {
      case "STRING" -> String.class;
      case "BIGINT" -> Long.class;
      case "DOUBLE" -> Double.class;
      case "BOOLEAN" -> Boolean.class;
      case "DATE" -> LocalDate.class;
      case "TIMESTAMP" -> OffsetDateTime.class;
      default -> BigDecimal.class;
    };
  }

  private static <T> T asked(Supplier<T> question) {
    try {
      return question.get();
    } catch (DataAccessException e) {
      throw new DataUnavailableException(e);
    }
  }
}
