package com.kbi.etl.application.model.command;

/** A batch of clickstream events and the key of its client. Its text form hides the key. */
public record ReceiveBatchCommand(String source, String key, String body) {

  @Override
  public String toString() {
    return "ReceiveBatchCommand[source=" + source + "]";
  }
}
