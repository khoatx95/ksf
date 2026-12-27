package com.kbi.etl.application.port.in;

/** Holds the workspaces of analysts to their limit. */
public interface WatchWorkspacesUseCase {

  /** Closes those that are too large, and opens those that are small enough again. */
  void check();
}
