package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunClaim;
import java.util.List;

/** The work on a run that an agent now holds, with the files it may read for it. */
public record AgentTask(Run run, RunClaim claim, List<String> files) {

  /** Keeps its own copy of the files. */
  public AgentTask {
    files = List.copyOf(files);
  }
}
