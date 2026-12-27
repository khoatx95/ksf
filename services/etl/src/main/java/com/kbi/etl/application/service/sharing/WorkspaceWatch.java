package com.kbi.etl.application.service.sharing;

import com.kbi.etl.application.model.result.WorkspaceUse;
import com.kbi.etl.application.port.in.WatchWorkspacesUseCase;
import com.kbi.etl.application.port.out.WorkspaceMetrics;
import com.kbi.etl.application.port.out.Workspaces;
import java.util.List;
import java.util.stream.Collectors;

/** Compares the workspaces with their limit (PRD-026 FR-004). */
public final class WorkspaceWatch implements WatchWorkspacesUseCase {

  private final Workspaces workspaces;
  private final WorkspaceMetrics metrics;
  private final long limit;

  /**
   * Watches the workspaces.
   *
   * @param limit how many bytes each one may take
   */
  public WorkspaceWatch(Workspaces workspaces, WorkspaceMetrics metrics, long limit) {
    this.workspaces = workspaces;
    this.metrics = metrics;
    this.limit = limit;
  }

  @Override
  public void check() {
    List<WorkspaceUse> used = workspaces.measure();
    metrics.used(
        used.stream()
            .collect(Collectors.toMap(WorkspaceUse::analyst, use -> (double) use.bytes() / limit)));
    for (WorkspaceUse use : used) {
      boolean isTooLarge = use.bytes() > limit;
      if (isTooLarge != use.isClosed()) {
        workspaces.close(use.analyst(), isTooLarge);
      }
    }
  }
}
