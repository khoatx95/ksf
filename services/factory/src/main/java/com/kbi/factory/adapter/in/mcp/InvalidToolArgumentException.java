package com.kbi.factory.adapter.in.mcp;

/** An argument of a tool call is missing or has the wrong form. */
final class InvalidToolArgumentException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  InvalidToolArgumentException(String message) {
    super(message);
  }

  InvalidToolArgumentException(String message, Throwable cause) {
    super(message, cause);
  }
}
