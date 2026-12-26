package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.command.RegisterSourceCommand;
import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.domain.model.Source;

/** Registers a source. */
public interface RegisterSourceUseCase {

  /** Stores version 1 of the source; administrators only. */
  Source register(Caller caller, RegisterSourceCommand command);
}
