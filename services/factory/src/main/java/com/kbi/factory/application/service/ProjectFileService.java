package com.kbi.factory.application.service;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.InputContent;
import com.kbi.factory.application.model.result.ProjectFile;
import com.kbi.factory.application.port.in.ReadProjectFilesUseCase;
import com.kbi.factory.application.port.out.CodingRules;
import com.kbi.factory.application.port.out.InputStore;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.application.port.out.SubmissionChecker;
import com.kbi.factory.application.port.out.SubmissionReader;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.domain.exception.ProjectFileNotFoundException;
import com.kbi.factory.domain.model.ProjectFilePath;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.ScaffoldFile;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.OptionalInt;
import org.jspecify.annotations.Nullable;

/**
 * The files of a project: its input versions and the coding rules (PRD-004 FR-007), and the specs
 * and designs submitted for it (PRD-005).
 */
public final class ProjectFileService implements ReadProjectFilesUseCase {

  private final InputStore inputs;
  private final SubmissionReader submissions;
  private final CodingRules rules;
  private final @Nullable SubmissionChecker checker;
  private final ProjectAccess access;
  private final ScaffoldStore scaffolds;

  /**
   * Reads inputs, specs and designs from their stores and the rules from the factory; without a
   * checker, which the design stages bring, there is no schema of a spec.
   */
  public ProjectFileService(
      InputStore inputs,
      SubmissionReader submissions,
      CodingRules rules,
      @Nullable SubmissionChecker checker,
      AccessPorts accessPorts,
      ScaffoldStore scaffolds) {
    this.scaffolds = scaffolds;
    this.inputs = inputs;
    this.submissions = submissions;
    this.rules = rules;
    this.checker = checker;
    this.access = new ProjectAccess(accessPorts.projects(), accessPorts.metrics());
  }

  @Override
  public ProjectFile read(Caller caller, ProjectId projectId, String path) {
    access.requireMember(caller, projectId);
    if (ProjectFilePath.CODING_RULES.equals(path)) {
      return new ProjectFile(path, "text/markdown", rules.markdown());
    }
    if (checker != null && ProjectFilePath.SPEC_SCHEMA.equals(path)) {
      return new ProjectFile(path, "application/schema+json", checker.specSchema());
    }
    OptionalInt spec = ProjectFilePath.specVersion(path);
    if (spec.isPresent()) {
      return new ProjectFile(
          path, "application/json", found(submissions.findSpec(projectId, spec.getAsInt())));
    }
    Optional<ProjectFilePath.DesignFile> design = ProjectFilePath.designFile(path);
    if (design.isPresent()) {
      ProjectFilePath.DesignFile file = design.get();
      return new ProjectFile(
          path,
          "text/plain",
          found(submissions.findDesignFile(projectId, file.version(), file.file())));
    }
    Optional<ProjectFilePath.ScaffoldPath> scaffolded = ProjectFilePath.scaffoldFile(path);
    if (scaffolded.isPresent()) {
      return new ProjectFile(path, "text/plain", scaffoldText(projectId, scaffolded.get()));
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

  private String scaffoldText(ProjectId projectId, ProjectFilePath.ScaffoldPath path) {
    return found(
        scaffolds
            .find(projectId, path.runId())
            .flatMap(scaffold -> scaffold.file(path.file()))
            .map(ScaffoldFile::text));
  }

  private static String found(Optional<String> text) {
    return text.orElseThrow(ProjectFileNotFoundException::new);
  }
}
