package com.kbi.factory.adapter.in.web.controller;

import com.kbi.factory.adapter.in.web.error.Problems;
import com.kbi.factory.application.port.in.ReceiveWebhookUseCase;
import com.kbi.factory.domain.model.RepositoryName;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * GitHub's webhooks (PRD-013). The signature is the only authentication, and of the body only the
 * repository's name is used: what happened there is read from GitHub.
 */
@RestController
public class GitHubWebhookController {

  private static final Logger LOG = LoggerFactory.getLogger(GitHubWebhookController.class);

  private final ReceiveWebhookUseCase webhooks;
  private final ObjectMapper json;

  /** Serves webhooks with the use case. */
  public GitHubWebhookController(ReceiveWebhookUseCase webhooks, ObjectMapper json) {
    this.webhooks = webhooks;
    this.json = json;
  }

  /** POST /v1/webhooks/github. */
  @PostMapping(path = "/v1/webhooks/github", consumes = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<Object> receive(
      @RequestHeader(name = "X-Hub-Signature-256", required = false) @Nullable String signed,
      @RequestBody byte[] body) {
    if (!webhooks.accepts(body, signed)) {
      LOG.atWarn().addKeyValue("security.event", "webhook_rejected").log("security event");
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
          .body(
              Problems.of(
                  HttpStatus.UNAUTHORIZED,
                  "SIGNATURE_REJECTED",
                  "The signature of the webhook is missing or wrong"));
    }
    webhooks.received(repository(body));
    return ResponseEntity.accepted().build();
  }

  private @Nullable RepositoryName repository(byte[] body) {
    try {
      JsonNode name = json.readTree(body).path("repository").path("full_name");
      return name.isString() ? RepositoryName.parse(name.stringValue()) : null;
    } catch (JacksonException | IllegalArgumentException e) {
      // A signed event that names no repository the factory could publish to asks for nothing.
      LOG.atInfo().setCause(e).log("webhook without a repository");
      return null;
    }
  }
}
