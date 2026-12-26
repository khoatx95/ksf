package com.kbi.etl.adapter.in.messaging;

import com.kbi.etl.application.model.command.RawMessage;
import com.kbi.etl.application.model.command.ReceivedEvent;
import com.kbi.etl.domain.model.DatasetName;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.Objects;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.jspecify.annotations.Nullable;

/** Reads the messages of the raw topics. */
final class RawMessages {

  private RawMessages() {}

  static RawMessage read(DatasetName dataset, ConsumerRecord<byte[], byte[]> message) {
    byte[] value = Objects.requireNonNullElse(message.value(), new byte[0]);
    String text = text(value);
    Instant sentAt = Instant.ofEpochMilli(message.timestamp());
    return new RawMessage(
        new ReceivedEvent(
            dataset,
            message.partition(),
            message.offset(),
            text(message.key()),
            text,
            header(message, "source"),
            header(message, "event-id"),
            time(header(message, "received-at"), sentAt)),
        text == null ? Base64.getEncoder().encodeToString(value) : text);
  }

  private static @Nullable String header(ConsumerRecord<byte[], byte[]> message, String name) {
    Header header = message.headers().lastHeader(name);
    return header == null ? null : text(header.value());
  }

  private static @Nullable String text(byte @Nullable [] bytes) {
    if (bytes == null) {
      return null;
    }
    try {
      return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
    } catch (CharacterCodingException e) {
      return null;
    }
  }

  private static Instant time(@Nullable String text, Instant otherwise) {
    try {
      return text == null ? otherwise : Instant.parse(text);
    } catch (DateTimeParseException e) {
      return otherwise;
    }
  }
}
