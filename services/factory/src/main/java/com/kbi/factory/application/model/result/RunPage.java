package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.Run;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** One page of runs, newest first; the number is null on the last page. */
public record RunPage(List<Run> items, @Nullable Integer nextBeforeNumber) {

  /** Copies the items so the page cannot change. */
  public RunPage {
    items = List.copyOf(items);
  }
}
