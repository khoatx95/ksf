package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.query.RunHistoryQuery;
import com.kbi.factory.application.model.result.RunHistoryPage;

/** Reads the history of a run (PRD-003 FR-001). */
public interface ReadRunHistoryUseCase {

  /** One page, oldest first, for a member of the project. */
  RunHistoryPage history(Caller caller, RunHistoryQuery query);
}
