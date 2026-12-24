package com.kbi.factory.application.service;

import com.kbi.factory.application.model.result.AgentTask;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.application.port.out.SubmissionReader;
import com.kbi.factory.domain.model.ProjectFilePath;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunClaim;
import com.kbi.factory.domain.model.Scaffold;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.jspecify.annotations.Nullable;

/**
 * What the agent that holds a run may read for it: the input and the rules, with the design stages
 * the spec and design it has (PRD-005), and once scaffolded the project and its locked list
 * (PRD-007 FR-005).
 */
public final class TaskFiles {

  private final SubmissionReader submissions;
  private final ScaffoldStore scaffolds;
  private final boolean designStages;

  /** Reads from the stores; {@code designStages} as PRD-005 sets it. */
  public TaskFiles(SubmissionReader submissions, ScaffoldStore scaffolds, boolean designStages) {
    this.submissions = submissions;
    this.scaffolds = scaffolds;
    this.designStages = designStages;
  }

  AgentTask task(Run run, RunClaim claim, @Nullable String rejection) {
    List<String> files = new ArrayList<>();
    files.add(ProjectFilePath.input(run.inputVersion()));
    files.add(ProjectFilePath.CODING_RULES);
    Integer specVersion = designStages ? designFiles(run, files) : null;
    Optional<Scaffold> scaffold = scaffolds.find(run.projectId(), run.id());
    scaffold.ifPresent(project ->
        project
            .files()
            .forEach(file -> files.add(ProjectFilePath.scaffold(run.id(), file.path()))));
    List<String> locked = scaffold.map(Scaffold::locked).orElse(List.of());
    return new AgentTask(run, claim, files, specVersion, rejection, locked);
  }

  /** Adds the spec schema, spec and design of the run; returns its latest spec version. */
  private @Nullable Integer designFiles(Run run, List<String> files) {
    files.add(ProjectFilePath.SPEC_SCHEMA);
    OptionalInt spec = submissions.latestSpec(run.id());
    if (spec.isPresent()) {
      files.add(ProjectFilePath.spec(spec.getAsInt()));
    }
    OptionalInt design = submissions.latestDesign(run.id());
    if (design.isPresent()) {
      int version = design.getAsInt();
      submissions
          .designFiles(run.projectId(), version)
          .forEach(file -> files.add(ProjectFilePath.design(version, file)));
    }
    return spec.isPresent() ? spec.getAsInt() : null;
  }
}
