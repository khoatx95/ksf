package com.kbi.etl.application.model.result;

import java.util.Map;

/**
 * Something with an owner and how it is (PRD-023 FR-003).
 *
 * @param dataset the dataset, or a word that tells that there is none
 * @param owner who answers for it
 * @param labels what else names it
 * @param value how many; 0 when all is well
 */
public record QualityFinding(String dataset, String owner, Map<String, String> labels, long value) {

  /** Copies the labels. */
  public QualityFinding {
    labels = Map.copyOf(labels);
  }
}
