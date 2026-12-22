package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.Member;
import com.kbi.factory.domain.model.ProjectId;
import java.util.List;

/** {@code expectedVersion} is the version the caller read; an older one is refused. */
public record SetProjectMembersCommand(
    ProjectId projectId, long expectedVersion, List<Member> members) {

  /** Copies the members so the command cannot change. */
  public SetProjectMembersCommand {
    members = List.copyOf(members);
  }
}
