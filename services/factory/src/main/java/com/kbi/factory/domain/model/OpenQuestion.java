package com.kbi.factory.domain.model;

/** A question the spec leaves open; only a person answers it (PRD-005 FR-006). */
public record OpenQuestion(String question, String answer) {

  /** Whether nobody answered it yet. */
  public boolean isUnanswered() {
    return answer.isBlank();
  }
}
