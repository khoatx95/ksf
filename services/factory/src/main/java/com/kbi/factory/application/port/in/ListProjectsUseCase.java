package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.query.ListProjectsQuery;
import com.kbi.factory.application.model.result.ProjectPage;

/** Lists the projects the caller belongs to. */
public interface ListProjectsUseCase {

  /** One page of projects in name order. */
  ProjectPage list(Caller caller, ListProjectsQuery query);
}
