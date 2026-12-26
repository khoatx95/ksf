package com.kbi.etl.adapter.in.spark;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Answers {@code POST /jobs} once the job is done; only the service knows the password. */
public final class JobHandler implements HttpHandler {

  private static final Logger LOG = LoggerFactory.getLogger(JobHandler.class);
  private static final int MAX_BYTES = 16 * 1024 * 1024;

  private final ObjectMapper json =
      new ObjectMapper().enable(DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES);
  private final SparkJobs jobs;
  private final byte[] expected;

  /** Runs jobs for whoever sends the password. */
  public JobHandler(SparkJobs jobs, String password) {
    this.jobs = jobs;
    this.expected = bytes("Bearer " + password);
  }

  private static byte[] bytes(String text) {
    return text.getBytes(StandardCharsets.UTF_8);
  }

  @Override
  public void handle(HttpExchange exchange) throws IOException {
    try (exchange) {
      String sent =
          Objects.requireNonNullElse(exchange.getRequestHeaders().getFirst("Authorization"), "");
      if (!MessageDigest.isEqual(expected, bytes(sent))) {
        answer(exchange, 401, Map.of("error", "The password is missing or wrong"));
      } else if (!exchange.getRequestMethod().equals("POST")) {
        answer(exchange, 405, Map.of("error", "Send a job with POST"));
      } else {
        run(exchange);
      }
    }
  }

  private void run(HttpExchange exchange) throws IOException {
    byte[] body = exchange.getRequestBody().readNBytes(MAX_BYTES + 1);
    if (body.length > MAX_BYTES) {
      answer(exchange, 413, Map.of("error", "The job is too large"));
      return;
    }
    SparkJob job;
    try {
      job = json.readValue(body, SparkJob.class);
    } catch (JsonProcessingException e) {
      LOG.warn("a job is not valid", e);
      answer(exchange, 400, Map.of("error", "The job is not valid"));
      return;
    }
    try {
      answer(exchange, 200, jobs.run(job));
    } catch (Exception e) {
      // Spark throws checked exceptions that it does not declare, such as AnalysisException. The
      // message can hold data of the lake, so it stays here.
      LOG.error("a job failed", e);
      answer(exchange, 500, Map.of("error", e.getClass().getSimpleName()));
    }
  }

  private void answer(HttpExchange exchange, int status, Object content) throws IOException {
    byte[] body = json.writeValueAsBytes(content);
    exchange.getResponseHeaders().set("Content-Type", "application/json");
    exchange.sendResponseHeaders(status, body.length);
    exchange.getResponseBody().write(body);
  }
}
