package com.kbi.factory.application.service.ports;

import com.kbi.factory.domain.model.ProjectName;
import com.kbi.factory.domain.model.RepositoryName;
import java.util.Map;
import java.util.Optional;

/** The repository of each project that is published, by project name, as the operator set it. */
public record PublishSettings(Map<ProjectName, RepositoryName> repositories) {

  /** Keeps its own copy. */
  public PublishSettings {
    repositories = Map.copyOf(repositories);
  }

  /** The repository of the project; empty when none is set. */
  public Optional<RepositoryName> repository(ProjectName project) {
    return Optional.ofNullable(repositories.get(project));
  }
}
