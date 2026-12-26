package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.domain.model.ErasureRequest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Turns rows of {@code erasure_request} into requests with their results. */
record ErasureRows(JdbcClient jdbc) {

  ErasureRequest request(ResultSet row) throws SQLException {
    UUID id = row.getObject("id", UUID.class);
    Timestamp completed = row.getTimestamp("completed_at");
    return new ErasureRequest(
        id,
        row.getString("person_kind"),
        row.getTimestamp("requested_at").toInstant(),
        row.getString("created_by"),
        completed == null ? null : completed.toInstant(),
        results(id));
  }

  private List<ErasureRequest.Result> results(UUID id) {
    return jdbc.sql(
            "select store_name, erased_count, is_clean, checked_at from erasure_result"
                + " where request_id = :id order by store_name")
        .param("id", id)
        .query((row, number) ->
            new ErasureRequest.Result(
                row.getString("store_name"),
                row.getLong("erased_count"),
                row.getBoolean("is_clean"),
                row.getTimestamp("checked_at").toInstant()))
        .list();
  }
}
