package com.kbi.factory.domain.exception;

/** A decision names content that is no longer the one waiting (PRD-006 FR-005). */
public class ContentChangedException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** The decision is about another version than the current one. */
  public ContentChangedException() {
    super("The reviewed content changed");
  }
}
