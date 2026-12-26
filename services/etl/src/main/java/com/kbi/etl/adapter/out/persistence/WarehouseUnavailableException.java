package com.kbi.etl.adapter.out.persistence;

/** The warehouse did not take or give data; the caller tries again. */
public class WarehouseUnavailableException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Tells what could not be done. */
  public WarehouseUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
