package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.command.ClearAlarmCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.Run;

/** Clears a false alarm with a reason (PRD-011 FR-005). */
public interface ClearAlarmUseCase {

  /** The run, which waits for approval once nothing holds its code back. */
  Run clear(Caller caller, ClearAlarmCommand command);
}
