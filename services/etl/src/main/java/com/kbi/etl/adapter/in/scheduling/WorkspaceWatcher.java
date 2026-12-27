package com.kbi.etl.adapter.in.scheduling;

import com.kbi.etl.application.port.in.WatchWorkspacesUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/** Checks the workspaces every few seconds. */
public class WorkspaceWatcher {

  private static final Logger LOG = LoggerFactory.getLogger(WorkspaceWatcher.class);

  private final WatchWorkspacesUseCase workspaces;

  /** Checks with the use case. */
  public WorkspaceWatcher(WatchWorkspacesUseCase workspaces) {
    this.workspaces = workspaces;
  }

  /** A failure is one of this round only. */
  @Scheduled(fixedDelayString = "${etl.warehouse.check-interval}")
  public void check() {
    try {
      workspaces.check();
    } catch (RuntimeException e) {
      LOG.warn("The workspaces cannot be checked", e);
    }
  }
}
