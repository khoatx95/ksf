package com.kbi.factory.bootstrap.publish;

import com.kbi.factory.domain.model.ProjectName;
import com.kbi.factory.domain.model.RepositoryName;
import java.net.URI;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * What publishing needs from the operator (PRD-012).
 *
 * @param apiUrl GitHub's REST API, of github.com or of a GitHub Enterprise server
 * @param appId the ID or client ID of the factory's GitHub App
 * @param privateKey the App's private key in PEM; a secret, given by the environment
 * @param repositories {@code projectName=owner/name} for each project that is published
 */
@ConfigurationProperties("factory.publish")
public record PublishProperties(
    @DefaultValue("https://api.github.com") URI apiUrl,
    @Nullable String appId,
    @Nullable String privateKey,
    @DefaultValue List<String> repositories) {

  /** Keeps its own copy of the repositories. */
  public PublishProperties {
    repositories = List.copyOf(repositories);
  }

  /** Each project's repository; a project and a repository are named once. */
  public Map<ProjectName, RepositoryName> mapping() {
    Map<ProjectName, RepositoryName> mapping = new HashMap<>();
    Set<RepositoryName> taken = new HashSet<>();
    for (String entry : repositories) {
      // A project name holds neither "=" nor ",".
      int equals = entry.indexOf('=');
      if (equals < 0) {
        throw new IllegalStateException(
            "factory.publish.repositories entries are projectName=owner/name");
      }
      ProjectName project = new ProjectName(entry.substring(0, equals).strip());
      RepositoryName repository = RepositoryName.parse(entry.substring(equals + 1).strip());
      if (mapping.put(project, repository) != null || !taken.add(repository)) {
        throw new IllegalStateException(
            "factory.publish.repositories names each project and each repository once");
      }
    }
    return mapping;
  }
}
