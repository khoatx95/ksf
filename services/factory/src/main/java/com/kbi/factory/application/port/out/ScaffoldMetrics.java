package com.kbi.factory.application.port.out;

/** Counts scaffolds (PRD-007). */
public interface ScaffoldMetrics {

  /** A run got its scaffold. */
  void scaffoldCreated();
}
