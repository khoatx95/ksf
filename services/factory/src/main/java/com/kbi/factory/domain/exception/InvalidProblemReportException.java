package com.kbi.factory.domain.exception;

/** A problem report needs a description of 1 to 4000 characters. */
public class InvalidProblemReportException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** A problem report needs a description of 1 to 4000 characters. */
  public InvalidProblemReportException() {
    super("Invalid problem report");
  }
}
