package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.InputVersion;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A page of input versions; {@code nextAfterNumber} is null on the last page. */
public record InputPage(List<InputVersion> items, @Nullable Integer nextAfterNumber) {

  /** Copies the items so the page cannot change. */
  public InputPage {
    items = List.copyOf(items);
  }
}
