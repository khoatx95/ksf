package com.kbi.factory.application.port.in;

/** Removes the parts of changes that never became complete (PRD-008 NFR-002). */
public interface DiscardCodeUploadsUseCase {

  /** Removes the uploads started more than their lifetime ago; returns how many. */
  int discardStaleUploads();
}
