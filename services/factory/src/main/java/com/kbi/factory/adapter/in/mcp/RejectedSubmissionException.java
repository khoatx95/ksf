package com.kbi.factory.adapter.in.mcp;

/** A submission with errors: the call fails and its answer lists them. */
final class RejectedSubmissionException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  RejectedSubmissionException(String errors) {
    super(errors);
  }
}
