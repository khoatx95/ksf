package com.kbi.etl.application.model.command;

/**
 * A message of a raw topic.
 *
 * @param content its text, or its bytes in Base64 when the event has no text
 */
public record RawMessage(ReceivedEvent event, String content) {}
