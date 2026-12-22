package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.command.SubmitInputCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.InputVersion;

/** Stores a new version of a project's input; its developers only. */
public interface SubmitInputUseCase {

  /** Stores the content as the project's next version. */
  InputVersion submit(Caller caller, SubmitInputCommand command);
}
