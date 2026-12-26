package com.kbi.etl.adapter.in.web.error;

import com.kbi.etl.domain.exception.ConflictException;
import com.kbi.etl.domain.exception.EndpointRefusedException;
import com.kbi.etl.domain.exception.InvalidCursorException;
import com.kbi.etl.domain.exception.InvalidRequestException;
import com.kbi.etl.domain.exception.InvalidSourceException;
import com.kbi.etl.domain.exception.OperationNotPermittedException;
import com.kbi.etl.domain.exception.ResourceNotFoundException;
import com.kbi.etl.domain.exception.SecretMissingException;
import com.kbi.etl.domain.exception.SecretUnavailableException;
import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Turns the refusals of the use cases into problem details. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class DomainExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(DomainExceptionHandler.class);

  @ExceptionHandler(ResourceNotFoundException.class)
  ProblemDetail notFound(ResourceNotFoundException failure) {
    return Problems.of(HttpStatus.NOT_FOUND, "NOT_FOUND", message(failure));
  }

  @ExceptionHandler(OperationNotPermittedException.class)
  ProblemDetail forbidden(HttpServletRequest request) {
    securityEvent("authorization_denied", request);
    return Problems.of(
        HttpStatus.FORBIDDEN, "OPERATION_NOT_PERMITTED", "Your role does not allow this operation");
  }

  @ExceptionHandler(ConflictException.class)
  ProblemDetail conflict(ConflictException failure) {
    return Problems.of(HttpStatus.CONFLICT, failure.code(), message(failure));
  }

  @ExceptionHandler(InvalidSourceException.class)
  ProblemDetail invalidSource(InvalidSourceException failure) {
    return Problems.of(HttpStatus.BAD_REQUEST, "INVALID_SOURCE", message(failure));
  }

  @ExceptionHandler(InvalidRequestException.class)
  ProblemDetail invalidRequest(InvalidRequestException failure) {
    return Problems.of(HttpStatus.BAD_REQUEST, failure.code(), message(failure));
  }

  @ExceptionHandler(EndpointRefusedException.class)
  ProblemDetail refusedEndpoint(EndpointRefusedException failure, HttpServletRequest request) {
    securityEvent("endpoint_refused", request);
    return Problems.of(HttpStatus.BAD_REQUEST, "ENDPOINT_REFUSED", message(failure));
  }

  @ExceptionHandler(InvalidCursorException.class)
  ProblemDetail invalidCursor() {
    return Problems.of(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Invalid cursor");
  }

  @ExceptionHandler(SecretUnavailableException.class)
  ProblemDetail secretUnavailable(SecretUnavailableException failure) {
    if (failure instanceof SecretMissingException) {
      return Problems.of(HttpStatus.NOT_FOUND, "CREDENTIAL_MISSING", message(failure));
    }
    LOG.warn("A credential cannot be read: {}", failure.getMessage());
    return Problems.of(HttpStatus.SERVICE_UNAVAILABLE, "CREDENTIAL_UNAVAILABLE", message(failure));
  }

  private static String message(Exception failure) {
    return Objects.requireNonNullElse(failure.getMessage(), "The request was refused");
  }

  private static void securityEvent(String event, HttpServletRequest request) {
    Principal principal = request.getUserPrincipal();
    LOG.atInfo()
        .addKeyValue("security.event", event)
        .addKeyValue("user.id", principal == null ? "" : principal.getName())
        .addKeyValue("http.request.method", request.getMethod())
        .addKeyValue("url.path", request.getRequestURI())
        .log("security event");
  }
}
