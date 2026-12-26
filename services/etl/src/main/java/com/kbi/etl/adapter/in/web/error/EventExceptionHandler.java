package com.kbi.etl.adapter.in.web.error;

import com.kbi.etl.domain.exception.DataUnavailableException;
import com.kbi.etl.domain.exception.EventsNotStoredException;
import com.kbi.etl.domain.exception.EventsUnavailableException;
import com.kbi.etl.domain.exception.RateLimitedException;
import com.kbi.etl.domain.exception.SenderRefusedException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Answers when events are not taken or cannot be read (PRD-018, PRD-019), nor published data
 * (PRD-024).
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class EventExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(EventExceptionHandler.class);

  private static final String RETRY_AFTER_SECONDS = "5";

  @ExceptionHandler(SenderRefusedException.class)
  ResponseEntity<ProblemDetail> senderRefused(
      SenderRefusedException failure, HttpServletRequest request) {
    SecurityEvents.record("sender_refused", request);
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
        .header(HttpHeaders.WWW_AUTHENTICATE, "Signature")
        .body(
            Problems.of(
                HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", String.valueOf(failure.getMessage())));
  }

  @ExceptionHandler(RateLimitedException.class)
  ResponseEntity<ProblemDetail> rateLimited(
      RateLimitedException failure, HttpServletRequest request) {
    SecurityEvents.record("rate_limited", request);
    return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
        .header(HttpHeaders.RETRY_AFTER, Long.toString(failure.retryAfter().toSeconds() + 1))
        .body(
            Problems.of(
                HttpStatus.TOO_MANY_REQUESTS,
                "RATE_LIMITED",
                String.valueOf(failure.getMessage())));
  }

  @ExceptionHandler(EventsUnavailableException.class)
  ResponseEntity<ProblemDetail> unavailable(EventsUnavailableException failure) {
    LOG.warn("Events cannot be read: {}", failure.getMessage());
    return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
        .header(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS)
        .body(
            Problems.of(
                HttpStatus.SERVICE_UNAVAILABLE,
                "EVENTS_UNAVAILABLE",
                String.valueOf(failure.getMessage())));
  }

  @ExceptionHandler(DataUnavailableException.class)
  ResponseEntity<ProblemDetail> dataUnavailable(DataUnavailableException failure) {
    LOG.warn("Published data cannot be read", failure);
    return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
        .header(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS)
        .body(
            Problems.of(
                HttpStatus.SERVICE_UNAVAILABLE,
                "DATA_UNAVAILABLE",
                String.valueOf(failure.getMessage())));
  }

  @ExceptionHandler(EventsNotStoredException.class)
  ResponseEntity<ProblemDetail> notStored(EventsNotStoredException failure) {
    LOG.warn("Events were not stored: {}", failure.getMessage());
    return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
        .header(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS)
        .body(
            Problems.of(
                HttpStatus.SERVICE_UNAVAILABLE,
                "EVENTS_NOT_STORED",
                "The events were not stored; send them again"));
  }
}
