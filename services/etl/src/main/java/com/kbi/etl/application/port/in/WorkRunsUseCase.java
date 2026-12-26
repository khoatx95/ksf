package com.kbi.etl.application.port.in;

/** Works on queued runs. */
public interface WorkRunsUseCase {

  /** Takes one queued run and works on it to its end; false when there is none. */
  boolean workOnNext();

  /** Keeps the leases of the runs that this worker holds. */
  void renewLeases();
}
