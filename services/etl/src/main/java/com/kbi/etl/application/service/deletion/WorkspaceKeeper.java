package com.kbi.etl.application.service.deletion;

import com.kbi.etl.application.model.command.ErasureTask;
import com.kbi.etl.application.port.out.Workspaces;
import com.kbi.etl.application.service.deletion.StoreKeeper.Erased;
import java.time.Duration;
import java.time.Instant;

/**
 * Deletes from the workspaces of analysts, whose tables can hold copies of anything in the marts.
 */
public final class WorkspaceKeeper implements StoreKeeper {

  private final Workspaces workspaces;
  private final Duration retention;

  /** Keeps a table for the retention. */
  public WorkspaceKeeper(Workspaces workspaces, Duration retention) {
    this.workspaces = workspaces;
    this.retention = retention;
  }

  @Override
  public String store() {
    return "workspaces";
  }

  @Override
  public long expire(Instant now, boolean isDeleting) {
    return workspaces.expire(now.minus(retention), isDeleting);
  }

  @Override
  public Erased erase(ErasureTask task, boolean isDeleting) {
    long rows = workspaces.erase(task.person().identifier(), isDeleting);
    return new Erased(rows, rows == 0);
  }
}
