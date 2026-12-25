package com.kbi.sandbox.domain.exception;

/**
 * The sandbox, the mirror or the factory could not do its part. The code being built is not to
 * blame, so this is an outage and not a failed build.
 */
public final class SandboxUnavailableException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** With what failed. */
  public SandboxUnavailableException(String message) {
    super(message);
  }

  /** With what failed and why. */
  public SandboxUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
