package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.command.ReplayCommand;
import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.result.ReplayOutcome;
import com.kbi.etl.domain.model.DatasetName;
import java.util.List;

/** Sends dead letters through the processor again (PRD-019 FR-007). */
public interface ReplayDeadLettersUseCase {

  /** Replays each letter at most once; what was replayed before a failure stays replayed. */
  List<ReplayOutcome> replay(Caller caller, DatasetName dataset, List<ReplayCommand> letters);
}
