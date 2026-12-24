package com.kbi.factory.domain.exception;

/** The person signed in too long ago to change their passkeys. */
public class ReauthenticationRequiredException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Only a fresh sign-in may do this. */
  public ReauthenticationRequiredException() {
    super("A recent sign-in is required");
  }
}
