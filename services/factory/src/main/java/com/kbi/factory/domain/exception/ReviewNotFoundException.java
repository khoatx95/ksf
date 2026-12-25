package com.kbi.factory.domain.exception;

/** The run has no review: nothing of it passed a build that was reviewed. */
public final class ReviewNotFoundException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** A run without a review. */
  public ReviewNotFoundException() {
    super("The run has no code review");
  }
}
