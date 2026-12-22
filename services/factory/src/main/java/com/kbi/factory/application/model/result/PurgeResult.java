package com.kbi.factory.application.model.result;

import java.util.List;

/** What one run of the purge did; each failure names an artifact that the next run takes again. */
public record PurgeResult(int deleted, List<String> failures) {

  /** Copies the failures so the result cannot change. */
  public PurgeResult {
    failures = List.copyOf(failures);
  }
}
