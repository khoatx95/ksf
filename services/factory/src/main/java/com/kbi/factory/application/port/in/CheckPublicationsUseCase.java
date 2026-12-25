package com.kbi.factory.application.port.in;

/** Looks at the open pull requests and acts on what became of them (PRD-013). */
public interface CheckPublicationsUseCase {

  /** Looks at those that are due. */
  void checkDue();
}
