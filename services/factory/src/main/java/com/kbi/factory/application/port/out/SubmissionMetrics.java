package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.SubmissionKind;

/** The business counts of submissions (PRD-005). */
public interface SubmissionMetrics {

  /** A version was stored. */
  void accepted(SubmissionKind kind);

  /** A submission was refused for its errors. */
  void rejected(SubmissionKind kind);
}
