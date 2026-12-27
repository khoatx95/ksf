package com.kbi.etl.application.port.out;

import java.util.Map;

/** Shows the workspaces. */
public interface WorkspaceMetrics {

  /** What each workspace takes of its limit; 1 is all. */
  void used(Map<String, Double> shares);
}
