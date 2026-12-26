package com.kbi.etl.domain.exception;

/** The state of a resource does not allow the change; {@code code} is stable for clients. */
public class ConflictException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  private final String code;

  /** Names the conflict for clients and for people. */
  public ConflictException(String code, String message) {
    super(message);
    this.code = code;
  }

  /** Names the conflict that another failure revealed. */
  public ConflictException(String code, String message, Throwable cause) {
    super(message, cause);
    this.code = code;
  }

  /** The stable code of the conflict. */
  public String code() {
    return code;
  }
}
