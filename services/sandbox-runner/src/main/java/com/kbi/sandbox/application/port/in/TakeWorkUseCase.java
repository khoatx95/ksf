package com.kbi.sandbox.application.port.in;

/** Reports finished builds and takes the next one when there is room for it. */
public interface TakeWorkUseCase {

  /** One round: what the factory gets to hear, and what it has to build. */
  void takeWork();
}
