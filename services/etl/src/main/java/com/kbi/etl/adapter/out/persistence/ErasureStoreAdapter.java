package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.command.ErasureTask;
import com.kbi.etl.application.port.out.ErasureStore;
import com.kbi.etl.domain.exception.ConflictException;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.ErasureRequest;
import com.kbi.etl.domain.model.Person;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;

/** Keeps requests to erase a person in PostgreSQL. */
public final class ErasureStoreAdapter implements ErasureStore {

  private static final String SERVICE = "etl";
  private static final String COLUMNS =
      "select id, person_kind, person_identifier, requested_at, completed_at, created_by"
          + " from erasure_request";

  private final JdbcClient jdbc;
  private final TransactionOperations transactions;
  private final AuditRows audit;
  private final ErasureRows rows;

  /** Uses the service's data-only role. */
  public ErasureStoreAdapter(JdbcClient jdbc, TransactionOperations transactions, AuditRows audit) {
    this.jdbc = jdbc;
    this.transactions = transactions;
    this.audit = audit;
    this.rows = new ErasureRows(jdbc);
  }

  @Override
  public void insert(ErasureTask task, AuditEvent event) {
    ErasureRequest request = task.request();
    transactions.executeWithoutResult(status -> {
      int inserted =
          jdbc.sql(
                  "insert into erasure_request (id, person_kind, person_identifier, requested_at,"
                      + " created_at, updated_at, created_by, updated_by)"
                      + " values (:id, :kind, :identifier, :at, :at, :at, :by, :by)"
                      + " on conflict (person_kind, person_identifier)"
                      + " where completed_at is null do nothing")
              .param("id", request.id())
              .param("kind", request.personKind())
              .param("identifier", task.person().identifier())
              .param("at", Timestamp.from(request.requestedAt()))
              .param("by", request.requestedBy())
              .update();
      if (inserted == 0) {
        throw new ConflictException("ERASURE_OPEN", "A request for this person is open");
      }
      audit.insert(event);
    });
  }

  @Override
  public Optional<ErasureRequest> find(UUID id) {
    return jdbc.sql(COLUMNS + " where id = :id")
        .param("id", id)
        .query((row, number) -> rows.request(row))
        .optional();
  }

  @Override
  public List<ErasureRequest> list(int limit, @Nullable String before) {
    Position position = before == null ? Position.LATEST : Position.parse(before);
    return jdbc.sql(
            COLUMNS
                + " where (requested_at, id) < (:at, :id)"
                + " order by requested_at desc, id desc limit :limit")
        .param("at", Timestamp.from(position.at()))
        .param("id", position.id())
        .param("limit", limit)
        .query((row, number) -> rows.request(row))
        .list();
  }

  @Override
  public String position(ErasureRequest request) {
    return new Position(request.requestedAt(), request.id()).toString();
  }

  @Override
  public Optional<ErasureTask> take(Instant since, Instant now) {
    return jdbc.sql(
            """
            update erasure_request set checked_at = :now, updated_at = :now, updated_by = :by
            where id = (select id from erasure_request where completed_at is null
                and (checked_at is null or checked_at <= :since)
              order by requested_at limit 1 for update skip locked)
            returning id, person_kind, person_identifier, requested_at, completed_at, created_by
            """)
        .param("now", Timestamp.from(now))
        .param("since", Timestamp.from(since))
        .param("by", SERVICE)
        .query((row, number) ->
            new ErasureTask(
                rows.request(row),
                new Person(row.getString("person_kind"), row.getString("person_identifier")),
                now))
        .optional();
  }

  @Override
  public void record(UUID id, List<ErasureRequest.Result> results) {
    transactions.executeWithoutResult(status -> results.forEach(result -> save(id, result)));
  }

  private void save(UUID id, ErasureRequest.Result result) {
    jdbc.sql(
            """
            insert into erasure_result (request_id, store_name, erased_count, is_clean, checked_at,
              created_at, updated_at, created_by, updated_by)
            values (:id, :store, :erased, :clean, :at, :at, :at, :by, :by)
            on conflict (request_id, store_name) do update set
              erased_count = erasure_result.erased_count + excluded.erased_count,
              is_clean = excluded.is_clean, checked_at = excluded.checked_at,
              updated_at = excluded.updated_at, updated_by = excluded.updated_by
            """)
        .param("id", id)
        .param("store", result.store())
        .param("erased", result.erased())
        .param("clean", result.isClean())
        .param("at", Timestamp.from(result.checkedAt()))
        .param("by", SERVICE)
        .update();
  }

  @Override
  public void complete(UUID id, Instant at, AuditEvent event) {
    transactions.executeWithoutResult(status -> {
      jdbc.sql(
              "update erasure_request set completed_at = :at, person_identifier = null,"
                  + " updated_at = :at, updated_by = :by where id = :id")
          .param("at", Timestamp.from(at))
          .param("by", SERVICE)
          .param("id", id)
          .update();
      audit.insert(event);
    });
  }

  @Override
  public Optional<Instant> oldestOpen() {
    return jdbc.sql(
            "select requested_at from erasure_request where completed_at is null"
                + " order by requested_at limit 1")
        .query((row, number) -> row.getTimestamp("requested_at").toInstant())
        .optional();
  }

  @Override
  public long expire(Instant before, boolean isDeleting) {
    String old = " from erasure_request where completed_at < :before";
    Timestamp time = Timestamp.from(before);
    return isDeleting
        ? jdbc.sql("delete" + old).param("before", time).update()
        : jdbc.sql("select count(*)" + old).param("before", time).query(Long.class).single();
  }
}
