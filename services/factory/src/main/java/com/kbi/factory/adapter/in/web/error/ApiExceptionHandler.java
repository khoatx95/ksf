package com.kbi.factory.adapter.in.web.error;

import com.kbi.factory.domain.exception.ConcurrentProjectChangeException;
import com.kbi.factory.domain.exception.DuplicateProjectNameException;
import com.kbi.factory.domain.exception.InvalidMembershipException;
import com.kbi.factory.domain.exception.OperationNotPermittedException;
import com.kbi.factory.domain.exception.ProjectNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;
import java.util.Objects;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Turns every failure into a problem detail that reveals no internals. */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

  @ExceptionHandler(ProjectNotFoundException.class)
  ProblemDetail notFound(HttpServletRequest request) {
    securityEvent("project_access_refused", request);
    return Problems.of(HttpStatus.NOT_FOUND, "PROJECT_NOT_FOUND", "Project not found");
  }

  @ExceptionHandler(OperationNotPermittedException.class)
  ProblemDetail forbidden(HttpServletRequest request) {
    securityEvent("authorization_denied", request);
    return Problems.of(
        HttpStatus.FORBIDDEN, "OPERATION_NOT_PERMITTED", "Your roles do not allow this operation");
  }

  @ExceptionHandler(DuplicateProjectNameException.class)
  ProblemDetail duplicateName() {
    return Problems.of(HttpStatus.CONFLICT, "PROJECT_NAME_TAKEN", "Project name already in use");
  }

  @ExceptionHandler(ConcurrentProjectChangeException.class)
  ProblemDetail concurrentChange() {
    return Problems.of(
        HttpStatus.CONFLICT, "CONCURRENT_CHANGE", "The project changed; read it and try again");
  }

  @ExceptionHandler(InvalidMembershipException.class)
  ProblemDetail invalidMembership(InvalidMembershipException failure) {
    return Problems.of(
        HttpStatus.BAD_REQUEST,
        "INVALID_MEMBERSHIP",
        Objects.requireNonNullElse(failure.getMessage(), "Invalid members"));
  }

  /** A query string the container cannot read; the exception carries the status to answer. */
  @ExceptionHandler(InvalidParameterException.class)
  ProblemDetail unreadableParameters(InvalidParameterException failure) {
    return Problems.of(
        HttpStatusCode.valueOf(failure.getErrorCode()),
        "INVALID_REQUEST",
        "The request parameters are not valid");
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
