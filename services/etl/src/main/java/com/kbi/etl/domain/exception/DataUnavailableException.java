package com.kbi.etl.domain.exception;

/** The store behind the published data does not answer in time. */
public class DataUnavailableException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Keeps what happened, which clients do not see. */
  public DataUnavailableException(Throwable cause) {
    super("The data cannot be read at the moment", cause);
  }
}
