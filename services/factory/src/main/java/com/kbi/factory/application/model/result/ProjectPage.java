package com.kbi.factory.application.model.result;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** A page of projects; {@code nextAfterName} is null on the last page. */
public record ProjectPage(List<ProjectSummary> items, @Nullable String nextAfterName) {

  /** Copies the items so the page cannot change. */
  public ProjectPage {
    items = List.copyOf(items);
  }
}
