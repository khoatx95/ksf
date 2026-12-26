package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.command.ChangeSourceCommand;
import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.domain.model.Source;

/** Changes or disables a source. */
public interface ChangeSourceUseCase {

  /** Stores the next version of the source; administrators only. */
  Source change(Caller caller, ChangeSourceCommand command);
}
