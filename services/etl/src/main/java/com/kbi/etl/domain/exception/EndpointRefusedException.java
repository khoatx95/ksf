package com.kbi.etl.domain.exception;

/** The host of an endpoint is not one that the operator allows. */
public class EndpointRefusedException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Says why the endpoint is refused, without its address. */
  public EndpointRefusedException(String reason) {
    super(reason);
  }
}
