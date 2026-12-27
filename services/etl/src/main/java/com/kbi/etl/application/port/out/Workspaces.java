package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.WorkspaceUse;
import java.time.Instant;
import java.util.List;

/** The workspaces of the analysts in the warehouse (PRD-026 FR-004). */
public interface Workspaces {

  /** What each one takes. */
  List<WorkspaceUse> measure();

  /** Lets the analyst write no more, or again. */
  void close(String analyst, boolean isClosed);

  /** How many tables are older than the time; deletes them if asked to. */
  long expire(Instant before, boolean isDeleting);

  /** How many rows have the identifier; deletes them if asked to. */
  long erase(String identifier, boolean isDeleting);
}
