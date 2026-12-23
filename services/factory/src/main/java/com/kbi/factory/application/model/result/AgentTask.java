package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunClaim;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The work on a run that an agent now holds, with the files it may read for it.
 *
 * @param specVersion the latest spec of the run; null while it has none
 */
public record AgentTask(
    Run run, RunClaim claim, List<String> files, @Nullable Integer specVersion) {

  /** Keeps its own copy of the files. */
  public AgentTask {
    files = List.copyOf(files);
  }
}
