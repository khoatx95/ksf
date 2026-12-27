package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.result.DataAccess;
import com.kbi.etl.application.port.out.AccessLog;
import com.kbi.etl.domain.exception.InvalidCursorException;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.Share;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Counts by minute who read what, in the database of the service. */
public final class AccessLogAdapter implements AccessLog {

  private static final char SEPARATOR = '_';

  private final JdbcClient jdbc;

  /** Uses the service's data-only role. */
  public AccessLogAdapter(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void add(String client, DatasetName dataset, int records, Instant at) {
    jdbc.sql(
            """
            insert into data_access (client_name, dataset_name, accessed_at, request_count,
              record_count, created_at, updated_at, created_by, updated_by)
            values (:client, :dataset, :minute, 1, :records, :at, :at, 'etl', 'etl')
            on conflict (client_name, accessed_at, dataset_name) do update set
              request_count = data_access.request_count + 1,
              record_count = data_access.record_count + excluded.record_count,
              updated_at = excluded.updated_at, updated_by = excluded.updated_by
            """)
        .param("client", client)
        .param("dataset", dataset.value())
        .param("minute", Timestamp.from(at.truncatedTo(ChronoUnit.MINUTES)))
        .param("records", records)
        .param("at", Timestamp.from(at))
        .update();
  }

  @Override
  public List<DataAccess> list(Share share, int limit, @Nullable String before) {
    int split = before == null ? 0 : before.indexOf(SEPARATOR);
    return jdbc.sql(
            """
            select dataset_name, accessed_at, request_count, record_count from data_access
            where client_name = :client and dataset_name in (:datasets)
              and accessed_at >= :starts and accessed_at < :ends
              and (accessed_at, dataset_name) < (:minute, :dataset)
            order by accessed_at desc, dataset_name desc limit :limit
            """)
        .param("client", share.recipient())
        .param("datasets", share.datasets().stream().map(DatasetName::value).toList())
        .param("starts", start(share.startsOn()))
        .param("ends", start(share.endsOn()))
        .param(
            "minute",
            before == null
                ? start(share.endsOn())
                : minute(before.substring(0, Math.max(split, 0))))
        .param("dataset", before == null ? "" : before.substring(split + 1))
        .param("limit", limit)
        .query((row, number) ->
            new DataAccess(
                new DatasetName(row.getString("dataset_name")),
                row.getTimestamp("accessed_at").toInstant(),
                row.getLong("request_count"),
                row.getLong("record_count")))
        .list();
  }

  private static Timestamp start(LocalDate day) {
    return Timestamp.from(day.atStartOfDay(ZoneOffset.UTC).toInstant());
  }

  private static Timestamp minute(String text) {
    try {
      return Timestamp.from(Instant.parse(text));
    } catch (DateTimeParseException e) {
      throw new InvalidCursorException(e);
    }
  }

  @Override
  public String position(DataAccess access) {
    return access.minute().toString() + SEPARATOR + access.dataset().value();
  }

  @Override
  public void forget(Instant before) {
    jdbc.sql("delete from data_access where accessed_at < :before")
        .param("before", Timestamp.from(before))
        .update();
  }
}
