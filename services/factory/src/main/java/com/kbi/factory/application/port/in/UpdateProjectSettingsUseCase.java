package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.command.UpdateProjectSettingsCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.Project;

/** Changes the settings of a project; its administrators only. */
public interface UpdateProjectSettingsUseCase {

  /** Changes the settings and returns the changed project. */
  Project updateSettings(Caller caller, UpdateProjectSettingsCommand command);
}
