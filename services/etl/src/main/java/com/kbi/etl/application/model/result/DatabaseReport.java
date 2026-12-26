package com.kbi.etl.application.model.result;

import java.util.List;

/**
 * What a source database says about the capture.
 *
 * @param retainedBytes how much of its log the replication slot holds back; 0 without a slot
 * @param excessRights what the user of the connector may do but must not (PRD-020 FR-005)
 */
public record DatabaseReport(long retainedBytes, List<String> excessRights) {

  /** Copies the rights. */
  public DatabaseReport {
    excessRights = List.copyOf(excessRights);
  }
}
