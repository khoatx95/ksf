package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.Artifact;
import com.kbi.factory.domain.model.ArtifactId;
import com.kbi.factory.domain.model.ProjectId;

/** Records that an approval names an artifact, which keeps its content longer. */
public interface NameArtifactByApprovalUseCase {

  /** Marks the code artifact as named by an approval. */
  Artifact nameByApproval(Caller caller, ProjectId projectId, ArtifactId artifactId);
}
