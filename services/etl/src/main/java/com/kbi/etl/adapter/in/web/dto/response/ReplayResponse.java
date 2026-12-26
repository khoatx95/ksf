package com.kbi.etl.adapter.in.web.dto.response;

import com.kbi.etl.application.model.result.ReplayOutcome;
import java.util.List;

/** What became of each letter, in the order of the request. */
public record ReplayResponse(List<Outcome> outcomes) {

  /** What became of one letter. */
  public record Outcome(long offset, ReplayOutcome.Status status) {}
}
