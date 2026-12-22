package com.kbi.factory.application.port.in;

/** Keeps the jobs this worker is running from being taken over (PRD-003 NFR-001). */
public interface RenewJobLeasesUseCase {

  /** Extends the leases of the jobs this worker holds. */
  void renewLeases();
}
