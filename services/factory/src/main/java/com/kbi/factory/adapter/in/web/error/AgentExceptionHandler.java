package com.kbi.factory.adapter.in.web.error;

import com.kbi.factory.domain.exception.AgentAccessUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** The failures of agent access; asked before the handler that answers every other failure. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AgentExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(AgentExceptionHandler.class);

  @ExceptionHandler(AgentAccessUnavailableException.class)
  ProblemDetail unavailable(AgentAccessUnavailableException failure) {
    LOG.atError().setCause(failure).log("identity provider failed to prepare agent access");
    return Problems.of(
        HttpStatus.SERVICE_UNAVAILABLE,
        "AGENT_ACCESS_UNAVAILABLE",
        "The identity provider is unavailable; try again later");
  }
}
