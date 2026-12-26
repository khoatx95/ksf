package com.kbi.etl.adapter.in.web.controller;

import com.kbi.etl.adapter.in.web.dto.response.AcceptedEventsResponse;
import com.kbi.etl.application.model.command.ReceiveBatchCommand;
import com.kbi.etl.application.model.command.ReceiveWebhookCommand;
import com.kbi.etl.application.port.in.ReceiveEventsUseCase;
import com.kbi.etl.domain.exception.InvalidRequestException;
import com.kbi.etl.domain.model.WebhookSignature;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Takes events of senders, which prove who they are without an access token (PRD-018). */
@RestController
@RequestMapping(
    path = "/v1/events",
    consumes = MediaType.APPLICATION_JSON_VALUE,
    produces = MediaType.APPLICATION_JSON_VALUE)
@ResponseStatus(HttpStatus.ACCEPTED)
public class EventController {

  private final ReceiveEventsUseCase events;

  /** Hands the events to the use case. */
  public EventController(ReceiveEventsUseCase events) {
    this.events = events;
  }

  /** POST /v1/events/webhooks/{source}, signed as Standard Webhooks define it. */
  @PostMapping("/webhooks/{source}")
  public AcceptedEventsResponse webhook(
      @PathVariable String source,
      @RequestHeader(name = "webhook-id", defaultValue = "") String id,
      @RequestHeader(name = "webhook-timestamp", defaultValue = "") String timestamp,
      @RequestHeader(name = "webhook-signature", defaultValue = "") String signatures,
      @RequestBody byte[] body) {
    events.receiveWebhook(
        new ReceiveWebhookCommand(
            source, new WebhookSignature(id, timestamp, signatures), text(body)));
    return new AcceptedEventsResponse(1);
  }

  /** POST /v1/events/clickstream/{source}, a JSON list of events. */
  @PostMapping("/clickstream/{source}")
  public AcceptedEventsResponse clickstream(
      @PathVariable String source,
      @RequestHeader(name = "X-Api-Key", defaultValue = "") String key,
      @RequestBody byte[] body) {
    return new AcceptedEventsResponse(
        events.receiveBatch(new ReceiveBatchCommand(source, key, text(body))));
  }

  /** JSON is UTF-8; anything else could not be stored unchanged. */
  private static String text(byte[] body) {
    try {
      return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(body)).toString();
    } catch (CharacterCodingException e) {
      throw new InvalidRequestException("INVALID_ENCODING", "The body is not UTF-8", e);
    }
  }
}
