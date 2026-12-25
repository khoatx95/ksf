package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.RunId;
import java.time.Instant;
import java.util.Optional;

/** The builds of runs, as the factory steps see them. */
public interface BuildStore {

  /** The latest attempt at the latest code version of the run that was built. */
  Optional<CodeBuild> latest(RunId runId);

  /** How many attempts at this code version of the run ended in an outage. */
  int outages(RunId runId, int codeVersion);

  /** Queues a new attempt. */
  void add(CodeBuild build);

  /** When the runner last asked for work; empty while it never did. */
  Optional<Instant> runnerSeen();
}
