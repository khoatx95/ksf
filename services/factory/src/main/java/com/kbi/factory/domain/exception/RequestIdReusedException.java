package com.kbi.factory.domain.exception;

/** A request ID that already stored a version arrives with something else to store. */
public class RequestIdReusedException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** The request ID belongs to another submission. */
  public RequestIdReusedException() {
    super("Request ID already used for another submission");
  }
}
