package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Publication;
import com.kbi.factory.domain.model.RunId;
import java.util.Optional;

/** Stores what was published for each run. */
public interface PublicationStore {

  /** The publication of the run in this project, if publishing began. */
  Optional<Publication> find(ProjectId projectId, RunId runId);

  /** Saves the publication, replacing what was stored for its run. */
  void save(Publication publication);
}
