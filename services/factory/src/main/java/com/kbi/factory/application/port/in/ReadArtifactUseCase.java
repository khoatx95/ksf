package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.ArtifactContent;
import com.kbi.factory.domain.model.ArtifactId;
import com.kbi.factory.domain.model.ProjectId;

/** Reads an artifact of a project the caller belongs to. */
public interface ReadArtifactUseCase {

  /** The artifact with its content, after its digest was verified. */
  ArtifactContent read(Caller caller, ProjectId projectId, ArtifactId artifactId);
}
