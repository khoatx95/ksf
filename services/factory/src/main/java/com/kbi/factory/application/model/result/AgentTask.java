package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunClaim;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The work on a run that an agent now holds, with the files it may read for it.
 *
 * @param specVersion the latest spec of the run; null while it has none
 * @param rejection what the approver wrote when they last rejected the run's design; null if never
 * @param locked what the agent may not change in the scaffolded project; empty before that
 * @param codeVersion the code version to submit against, 0 before the first; null while the run
 *     takes no code
 */
public record AgentTask(
    Run run,
    RunClaim claim,
    List<String> files,
    @Nullable Integer specVersion,
    @Nullable String rejection,
    List<String> locked,
    @Nullable Integer codeVersion) {

  /** Keeps its own copies. */
  public AgentTask {
    files = List.copyOf(files);
    locked = List.copyOf(locked);
  }
}
