package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunTransition;
import java.util.List;

/** A run with its history. */
public record RunDetails(Run run, List<RunTransition> history) {

  /** Copies the history. */
  public RunDetails {
    history = List.copyOf(history);
  }
}
