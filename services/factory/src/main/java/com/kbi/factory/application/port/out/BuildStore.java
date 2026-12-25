package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.ClearedAlarm;
import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.CodeReview;
import com.kbi.factory.domain.model.RunId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The builds of runs, as the factory steps see them. */
public interface BuildStore {

  /** The latest attempt at the latest code version of the run that was built. */
  Optional<CodeBuild> latest(RunId runId);

  /**
   * How many attempts at this code version of the run ended in an outage since the run was last
   * resumed.
   */
  int outages(RunId runId, int codeVersion);

  /** The review of this build; empty when it was not reviewed. */
  Optional<CodeReview> review(UUID buildId);

  /** The review of the run's latest code version that was reviewed. */
  Optional<CodeReview> latestReview(RunId runId);

  /** The alarms of the run that approvers cleared, oldest first. */
  List<ClearedAlarm> clearedAlarms(RunId runId);

  /** Queues a new attempt. */
  void add(CodeBuild build);

  /** When the runner last asked for work; empty while it never did. */
  Optional<Instant> runnerSeen();
}
