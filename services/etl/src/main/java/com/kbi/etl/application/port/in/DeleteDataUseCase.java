package com.kbi.etl.application.port.in;

/** Deletes what must not be kept (PRD-023 FR-006, FR-007). */
public interface DeleteDataUseCase {

  /** Deletes what is older than its retention from every store. */
  void expire();

  /** Goes on with the requests to erase a person that are due for another search. */
  void erase();
}
