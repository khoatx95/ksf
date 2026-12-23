package com.kbi.factory.application.service;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.InputContent;
import com.kbi.factory.application.model.result.ProjectFile;
import com.kbi.factory.application.port.in.ReadProjectFilesUseCase;
import com.kbi.factory.application.port.out.CodingRules;
import com.kbi.factory.application.port.out.InputStore;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.domain.exception.ProjectFileNotFoundException;
import com.kbi.factory.domain.model.ProjectFilePath;
import com.kbi.factory.domain.model.ProjectId;
import java.nio.charset.StandardCharsets;
import java.util.OptionalInt;

/** The files of a project: its input versions and the coding rules (PRD-004 FR-007). */
public final class ProjectFileService implements ReadProjectFilesUseCase {

  private final InputStore inputs;
  private final CodingRules rules;
  private final ProjectAccess access;

  /** Reads inputs from their store and the rules from the factory. */
  public ProjectFileService(InputStore inputs, CodingRules rules, AccessPorts accessPorts) {
    this.inputs = inputs;
    this.rules = rules;
    this.access = new ProjectAccess(accessPorts.projects(), accessPorts.metrics());
  }

  @Override
  public ProjectFile read(Caller caller, ProjectId projectId, String path) {
    access.requireMember(caller, projectId);
    if (ProjectFilePath.CODING_RULES.equals(path)) {
      return new ProjectFile(path, "text/markdown", rules.markdown());
    }
    OptionalInt version = ProjectFilePath.inputVersion(path);
    if (version.isEmpty()) {
      throw new ProjectFileNotFoundException();
    }
    InputContent input =
        inputs.find(projectId, version.getAsInt()).orElseThrow(ProjectFileNotFoundException::new);
    return new ProjectFile(
        path, "text/plain", new String(input.content().toByteArray(), StandardCharsets.UTF_8));
  }
}
