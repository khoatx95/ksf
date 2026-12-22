package com.kbi.factory.domain.exception;

/** The project has no input version with this number. */
public class InputVersionNotFoundException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** No such version. */
  public InputVersionNotFoundException() {
    super("Input version not found");
  }
}
