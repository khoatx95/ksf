package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.command.StartRunCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.Run;

/** Starts a run from a stored input version (PRD-003 FR-001). */
public interface StartRunUseCase {

  /** The started run; the caller must be a developer of the project. */
  Run start(Caller caller, StartRunCommand command);
}
