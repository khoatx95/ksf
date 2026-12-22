package com.kbi.factory.application.port.out;

/** Business counters of the factory. */
public interface ProjectMetrics {

  /** Counts a created project. */
  void projectCreated();

  /** Counts a refused access to a project. */
  void accessDenied();
}
