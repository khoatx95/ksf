package com.kbi.factory.domain.exception;

/** The spec behind a design still asks something only a person answers (PRD-006 FR-008). */
public class UnansweredQuestionsException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  private final int count;

  /** {@code count} questions have no answer. */
  public UnansweredQuestionsException(int count) {
    super("The spec has unanswered questions");
    this.count = count;
  }

  /** How many questions have no answer. */
  public int count() {
    return count;
  }
}
