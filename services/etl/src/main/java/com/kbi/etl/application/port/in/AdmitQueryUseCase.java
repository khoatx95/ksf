package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.DataClient;

/** Refuses what would cost the store behind the data API too much. */
public interface AdmitQueryUseCase {

  /** Counts a request of the client, and refuses it above the rate (PRD-024 NFR-003). */
  void admit(DataClient client);

  /** Refuses a query that is too deep or costly, before it runs (FR-005). */
  void admit(int depth, int cost);
}
