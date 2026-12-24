package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.BreakingChange;
import java.util.List;

/** An earlier design and what the current one breaks of it. */
public record DesignComparison(DesignSnapshot earlier, List<BreakingChange> breaking) {

  /** Keeps its own copy of the list. */
  public DesignComparison {
    breaking = List.copyOf(breaking);
  }
}
