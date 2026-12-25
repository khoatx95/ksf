package com.kbi.factory.adapter.in.web.controller;

import com.kbi.factory.adapter.in.web.dto.response.PublicationResponse;
import com.kbi.factory.adapter.in.web.security.CallerResolver;
import com.kbi.factory.application.port.in.ReadPublicationUseCase;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Publication;
import com.kbi.factory.domain.model.RunId;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The publication of a run (PRD-012). */
@RestController
public class PublicationController {

  private final ReadPublicationUseCase publications;

  /** Serves publications with the use case. */
  public PublicationController(ReadPublicationUseCase publications) {
    this.publications = publications;
  }

  /** GET the publication of the run. */
  @GetMapping(
      path = "/v1/projects/{projectId}/runs/{runId}/publication",
      produces = MediaType.APPLICATION_JSON_VALUE)
  public PublicationResponse publication(
      Authentication authentication, @PathVariable UUID projectId, @PathVariable UUID runId) {
    Publication found =
        publications.read(
            CallerResolver.resolve(authentication), new ProjectId(projectId), new RunId(runId));
    Publication.PullRequest pull = found.pullRequest();
    return new PublicationResponse(
        found.state().name(),
        found.repository().full(),
        found.branch(),
        found.commits().codeVersion(),
        pull == null ? null : pull.number(),
        pull == null ? null : pull.url(),
        found.problem(),
        found.unreviewedCommit(),
        found.updatedAt());
  }
}
