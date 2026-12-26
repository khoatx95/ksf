package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.command.ReceiveBatchCommand;
import com.kbi.etl.application.model.command.ReceiveWebhookCommand;

/** Takes events over HTTP. When a method returns, its events are durable (PRD-018 FR-004). */
public interface ReceiveEventsUseCase {

  /** Stores one signed webhook. */
  void receiveWebhook(ReceiveWebhookCommand command);

  /** Stores a batch of clickstream events and returns how many there were. */
  int receiveBatch(ReceiveBatchCommand command);
}
