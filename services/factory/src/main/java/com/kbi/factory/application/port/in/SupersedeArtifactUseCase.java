package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.Artifact;
import com.kbi.factory.domain.model.ArtifactId;
import com.kbi.factory.domain.model.ProjectId;

/** Records that later code replaced an artifact, which starts its retention period. */
public interface SupersedeArtifactUseCase {

  /** Marks the code artifact as superseded. */
  Artifact supersede(Caller caller, ProjectId projectId, ArtifactId artifactId);
}
