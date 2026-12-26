package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.domain.model.Cursor;
import java.sql.Timestamp;
import java.sql.Types;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Writes cursors inside the transaction of the change that moves them. */
final class CursorRows {

  private CursorRows() {}

  static void put(JdbcClient jdbc, Cursor cursor) {
    jdbc.sql(
            """
            insert into job_cursor (job_name, cursor_position, created_at, updated_at, created_by,
              updated_by)
            values (:job, :position, :at, :at, :by, :by)
            on conflict (job_name) do update set cursor_position = excluded.cursor_position,
              updated_at = excluded.updated_at, updated_by = excluded.updated_by
            """)
        .param("job", cursor.job().value())
        .param("position", cursor.position(), Types.VARCHAR)
        .param("at", Timestamp.from(cursor.changedAt()))
        .param("by", cursor.changedBy())
        .update();
  }
}
