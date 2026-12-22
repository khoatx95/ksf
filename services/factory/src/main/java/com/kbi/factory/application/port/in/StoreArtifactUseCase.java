package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.command.StoreArtifactCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.Artifact;

/** Stores an artifact of a project the caller belongs to. */
public interface StoreArtifactUseCase {

  /** Stores the content and returns its artifact. */
  Artifact store(Caller caller, StoreArtifactCommand command);
}
