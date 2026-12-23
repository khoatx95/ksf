package com.kbi.factory.domain.exception;

/** The identity provider could not prepare the project's agent access. */
public class AgentAccessUnavailableException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** The identity provider failed or did not answer. */
  public AgentAccessUnavailableException(Throwable cause) {
    super("Agent access unavailable", cause);
  }
}
