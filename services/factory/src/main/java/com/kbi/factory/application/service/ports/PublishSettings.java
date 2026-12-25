package com.kbi.factory.application.service.ports;

import com.kbi.factory.domain.model.ProjectName;
import com.kbi.factory.domain.model.RepositoryName;
import java.util.Map;
import java.util.Optional;

/**
 * How runs are published: the repository of each project, by project name, as the operator set it,
 * and whether a published run waits for what becomes of its pull request (PRD-013).
 */
public record PublishSettings(Map<ProjectName, RepositoryName> repositories, boolean awaitsMerge) {

  /** Keeps its own copy. */
  public PublishSettings {
    repositories = Map.copyOf(repositories);
  }

  /** The repository of the project; empty when none is set. */
  public Optional<RepositoryName> repository(ProjectName project) {
    return Optional.ofNullable(repositories.get(project));
  }
}
