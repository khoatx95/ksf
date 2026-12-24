package com.kbi.factory.adapter.in.web.controller;

import com.kbi.factory.adapter.in.web.dto.response.ConsoleConfigResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** What the console reads before anyone is signed in; it holds nothing secret. */
@RestController
public class ConsoleConfigController {

  private final ConsoleConfigResponse config;

  /** Answers with where the console signs people in. */
  public ConsoleConfigController(String issuer, String clientId) {
    this.config = new ConsoleConfigResponse(issuer, clientId);
  }

  /** GET /console/config.json. */
  @GetMapping(path = "/console/config.json", produces = MediaType.APPLICATION_JSON_VALUE)
  public ConsoleConfigResponse config() {
    return config;
  }
}
