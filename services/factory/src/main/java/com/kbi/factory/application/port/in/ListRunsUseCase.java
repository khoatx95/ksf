package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.query.ListRunsQuery;
import com.kbi.factory.application.model.result.RunPage;

/** Lists the runs of a project. */
public interface ListRunsUseCase {

  /** One page, newest first, for a member of the project. */
  RunPage list(Caller caller, ListRunsQuery query);
}
