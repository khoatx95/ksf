package com.kbi.etl.domain.exception;

import org.jspecify.annotations.Nullable;

/** The sender of an event could not prove who it is; the message never says why. */
public class SenderRefusedException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Refuses the sender; the cause, if there is one, is for the log only. */
  public SenderRefusedException(@Nullable Throwable cause) {
    super("The sender is not known or its proof is not valid", cause);
  }
}
