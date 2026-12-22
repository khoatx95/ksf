package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.command.SetProjectMembersCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.Project;

/** Replaces the members of a project; its administrators only. */
public interface SetProjectMembersUseCase {

  /** Replaces all members and returns the changed project. */
  Project setMembers(Caller caller, SetProjectMembersCommand command);
}
