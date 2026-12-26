package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.Cursor;
import com.kbi.etl.domain.model.JobName;
import java.util.Optional;

/** The cursors of the jobs. */
public interface CursorStore {

  /** The cursor of the job. */
  Optional<Cursor> find(JobName job);

  /** Puts the cursor where a person wants it; refused while the job has a live run. */
  void reset(Cursor cursor, AuditEvent event);
}
