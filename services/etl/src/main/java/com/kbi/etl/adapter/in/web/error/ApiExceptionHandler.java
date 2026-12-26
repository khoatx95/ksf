package com.kbi.etl.adapter.in.web.error;

import org.apache.tomcat.util.http.InvalidParameterException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.InvalidPropertyPathException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Turns every failure into a problem detail that reveals no internals. */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

  /** A query string the container cannot read; the exception carries the status to answer. */
  @ExceptionHandler(InvalidParameterException.class)
  ProblemDetail unreadableParameters(InvalidParameterException failure) {
    return Problems.of(
        HttpStatusCode.valueOf(failure.getErrorCode()),
        "INVALID_REQUEST",
        "The request parameters are not valid");
  }

  /** A parameter whose name has control characters, which Spring Security does not let through. */
  @ExceptionHandler(RequestRejectedException.class)
  ProblemDetail rejected(RequestRejectedException failure) {
    return Problems.of(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "The request is not valid");
  }

  /**
   * An option that breaks a rule and has a name that Spring cannot put into the path of the field,
   * such as one with a quote. No valid name has such characters.
   */
  @ExceptionHandler(InvalidPropertyPathException.class)
  ProblemDetail unreadableName(InvalidPropertyPathException failure) {
    return Problems.of(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "The request is not valid");
  }

  @ExceptionHandler(Exception.class)
  ProblemDetail unexpected(Exception failure) {
    LOG.error("Unexpected failure", failure);
    return Problems.of(
        HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "The request could not be completed");
  }

  /** Adds the code and trace ID to the problems Spring MVC builds itself. */
  @Override
  protected @Nullable ResponseEntity<Object> handleExceptionInternal(
      Exception failure,
      @Nullable Object body,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    ResponseEntity<Object> response =
        super.handleExceptionInternal(failure, body, headers, status, request);
    if (response != null && response.getBody() instanceof ProblemDetail problem) {
      Problems.decorate(problem, status.is4xxClientError() ? "INVALID_REQUEST" : "INTERNAL_ERROR");
    }
    return response;
  }
}
