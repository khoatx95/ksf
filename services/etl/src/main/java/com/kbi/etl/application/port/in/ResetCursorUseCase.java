package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.domain.model.Cursor;
import com.kbi.etl.domain.model.JobName;
import org.jspecify.annotations.Nullable;

/** Moves the cursor of a job by hand. */
public interface ResetCursorUseCase {

  /** Puts the cursor at the position, or at the beginning without one. */
  Cursor reset(Caller caller, JobName name, @Nullable String position);
}
