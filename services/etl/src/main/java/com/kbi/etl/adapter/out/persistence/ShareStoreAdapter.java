package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.result.ShareState;
import com.kbi.etl.application.port.out.ShareStore;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.Share;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;

/** Remembers the shares in the database of the service. */
public final class ShareStoreAdapter implements ShareStore {

  private static final String SERVICE = "etl";
  private static final String SEPARATOR = ",";

  private final JdbcClient jdbc;
  private final TransactionOperations transactions;
  private final AuditRows audit;

  /** Uses the service's data-only role. */
  public ShareStoreAdapter(JdbcClient jdbc, TransactionOperations transactions, AuditRows audit) {
    this.jdbc = jdbc;
    this.transactions = transactions;
    this.audit = audit;
  }

  @Override
  public List<ShareState> list() {
    return jdbc.sql(
            "select share_name, recipient_name, dataset_names, share_purpose, owner_name,"
                + " starts_on, ends_on, revoked_at from data_share order by share_name")
        .query((row, number) -> state(row))
        .list();
  }

  private static ShareState state(ResultSet row) throws SQLException {
    Timestamp revoked = row.getTimestamp("revoked_at");
    return new ShareState(
        new Share(
            row.getString("share_name"),
            row.getString("recipient_name"),
            Pattern.compile(SEPARATOR)
                .splitAsStream(row.getString("dataset_names"))
                .map(DatasetName::new)
                .collect(Collectors.toSet()),
            row.getString("share_purpose"),
            row.getString("owner_name"),
            row.getObject("starts_on", LocalDate.class),
            row.getObject("ends_on", LocalDate.class)),
        revoked == null ? null : revoked.toInstant());
  }

  @Override
  public void save(Share share, Instant now) {
    jdbc.sql(
            """
            insert into data_share (share_name, recipient_name, dataset_names, share_purpose,
              owner_name, starts_on, ends_on, created_at, updated_at, created_by, updated_by)
            values (:name, :recipient, :datasets, :purpose, :owner, :starts, :ends, :at, :at, :by,
              :by)
            on conflict (share_name) do update set recipient_name = excluded.recipient_name,
              dataset_names = excluded.dataset_names, share_purpose = excluded.share_purpose,
              owner_name = excluded.owner_name, starts_on = excluded.starts_on,
              ends_on = excluded.ends_on, updated_at = excluded.updated_at,
              updated_by = excluded.updated_by
            where (data_share.recipient_name, data_share.dataset_names, data_share.share_purpose,
              data_share.owner_name, data_share.starts_on, data_share.ends_on)
              is distinct from (excluded.recipient_name, excluded.dataset_names,
              excluded.share_purpose, excluded.owner_name, excluded.starts_on, excluded.ends_on)
            """)
        .param("name", share.name())
        .param("recipient", share.recipient())
        .param(
            "datasets",
            share.datasets().stream()
                .map(DatasetName::value)
                .sorted()
                .collect(Collectors.joining(SEPARATOR)))
        .param("purpose", share.purpose())
        .param("owner", share.owner())
        .param("starts", share.startsOn())
        .param("ends", share.endsOn())
        .param("at", Timestamp.from(now))
        .param("by", SERVICE)
        .update();
  }

  @Override
  public boolean revoke(String name, AuditEvent event) {
    return Boolean.TRUE.equals(
        transactions.execute(status -> {
          int revoked =
              jdbc.sql(
                      "update data_share set revoked_at = :at, updated_at = :at, updated_by = :by"
                          + " where share_name = :name and revoked_at is null")
                  .param("at", Timestamp.from(event.occurredAt()))
                  .param("by", event.actor())
                  .param("name", name)
                  .update();
          if (revoked > 0) {
            audit.insert(event);
          }
          return revoked > 0;
        }));
  }
}
