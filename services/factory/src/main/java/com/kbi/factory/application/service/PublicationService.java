package com.kbi.factory.application.service;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.port.in.ReadPublicationUseCase;
import com.kbi.factory.application.port.out.PublicationStore;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.domain.exception.PublicationNotFoundException;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Publication;
import com.kbi.factory.domain.model.RunId;

/** Shows the members of a project what was published for a run. */
public final class PublicationService implements ReadPublicationUseCase {

  private final PublicationStore publications;
  private final ProjectAccess access;

  /** Reads from the store. */
  public PublicationService(PublicationStore publications, AccessPorts accessPorts) {
    this.publications = publications;
    this.access = new ProjectAccess(accessPorts.projects(), accessPorts.metrics());
  }

  @Override
  public Publication read(Caller caller, ProjectId projectId, RunId runId) {
    access.requireMember(caller, projectId);
    return publications.find(projectId, runId).orElseThrow(PublicationNotFoundException::new);
  }
}
