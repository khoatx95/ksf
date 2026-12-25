package com.kbi.factory.application.port.in;

/** Sends the mails of the outbox (PRD-011 FR-007). */
public interface DeliverMailUseCase {

  /** How many mails the server took. */
  int deliver();
}
