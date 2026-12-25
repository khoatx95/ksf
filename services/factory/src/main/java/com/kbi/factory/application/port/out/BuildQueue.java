package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.BuildResult;
import com.kbi.factory.domain.model.CodeBuild;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The builds as the runner takes and ends them. */
public interface BuildQueue {

  /** Records that the runner is alive and still holds these builds. */
  void seen(List<UUID> holding, Instant at);

  /** Takes the oldest due build of a run that still waits for it. */
  Optional<CodeBuild> claimNext(Instant now);

  /** The build with this identifier. */
  Optional<CodeBuild> find(UUID buildId);

  /** Ends an open build with its result; false when it has ended already. */
  boolean finish(UUID buildId, BuildResult result, Instant at);
}
