package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.command.CreateProjectCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.Project;

/** Creates a project; any authenticated person may, and becomes its first administrator. */
public interface CreateProjectUseCase {

  /** Creates the project with the caller as its first administrator. */
  Project create(Caller caller, CreateProjectCommand command);
}
