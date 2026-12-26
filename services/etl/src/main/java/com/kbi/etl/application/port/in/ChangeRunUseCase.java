package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunEvent;
import java.util.UUID;

/** What an operator does with a run. */
public interface ChangeRunUseCase {

  /** Stops, restarts or abandons the run. */
  Run change(Caller caller, UUID id, RunEvent event);
}
