package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.RunTransition;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** One page of a run's history, oldest first; the number is null on the last page. */
public record RunHistoryPage(List<RunTransition> items, @Nullable Long nextAfterNumber) {

  /** Copies the items so the page cannot change. */
  public RunHistoryPage {
    items = List.copyOf(items);
  }
}
