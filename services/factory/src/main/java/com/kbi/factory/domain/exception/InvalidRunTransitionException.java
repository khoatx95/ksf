package com.kbi.factory.domain.exception;

/** The run is in no state that allows this. */
public class InvalidRunTransitionException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** The run is in no state that allows this. */
  public InvalidRunTransitionException() {
    super("Transition not allowed");
  }
}
