package com.kbi.factory.adapter.in.web.error;

import com.kbi.factory.domain.exception.AlarmNotFoundException;
import com.kbi.factory.domain.exception.ContentChangedException;
import com.kbi.factory.domain.exception.DesignNotFoundException;
import com.kbi.factory.domain.exception.InvalidDecisionException;
import com.kbi.factory.domain.exception.PasskeyLimitException;
import com.kbi.factory.domain.exception.PasskeyNotFoundException;
import com.kbi.factory.domain.exception.PasskeyRefusedException;
import com.kbi.factory.domain.exception.PublicationNotFoundException;
import com.kbi.factory.domain.exception.ReauthenticationRequiredException;
import com.kbi.factory.domain.exception.UnansweredQuestionsException;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * The failures of passkeys and decisions; asked before the handler that answers every other one.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class DecisionExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(DecisionExceptionHandler.class);

  @ExceptionHandler(PasskeyRefusedException.class)
  ProblemDetail refused() {
    LOG.atInfo().addKeyValue("security.event", "passkey_refused").log("security event");
    return Problems.of(
        HttpStatus.FORBIDDEN, "PASSKEY_REFUSED", "The passkey confirmation was not accepted");
  }

  @ExceptionHandler(ReauthenticationRequiredException.class)
  ProblemDetail reauthentication() {
    return Problems.of(
        HttpStatus.FORBIDDEN,
        "REAUTHENTICATION_REQUIRED",
        "Sign in again: this needs a sign-in of the last 5 minutes");
  }

  @ExceptionHandler(PasskeyNotFoundException.class)
  ProblemDetail passkeyNotFound() {
    return Problems.of(HttpStatus.NOT_FOUND, "PASSKEY_NOT_FOUND", "Passkey not found");
  }

  @ExceptionHandler(PasskeyLimitException.class)
  ProblemDetail passkeyLimit() {
    return Problems.of(
        HttpStatus.CONFLICT,
        "PASSKEY_NOT_ADDED",
        "You have 10 passkeys already, or this one is registered");
  }

  @ExceptionHandler(DesignNotFoundException.class)
  ProblemDetail designNotFound() {
    return Problems.of(HttpStatus.NOT_FOUND, "DESIGN_NOT_FOUND", "The run has no design");
  }

  @ExceptionHandler(ContentChangedException.class)
  ProblemDetail contentChanged() {
    return Problems.of(
        HttpStatus.CONFLICT, "CONTENT_CHANGED", "What you reviewed changed; review it again");
  }

  @ExceptionHandler(UnansweredQuestionsException.class)
  ProblemDetail unanswered(UnansweredQuestionsException failure) {
    return Problems.of(
        HttpStatus.CONFLICT,
        "UNANSWERED_QUESTIONS",
        "The spec has " + failure.count() + " unanswered questions; reject with the answers");
  }

  @ExceptionHandler(AlarmNotFoundException.class)
  ProblemDetail alarmNotFound() {
    return Problems.of(
        HttpStatus.NOT_FOUND, "ALARM_NOT_FOUND", "The latest review has no such open alarm");
  }

  @ExceptionHandler(PublicationNotFoundException.class)
  ProblemDetail publicationNotFound() {
    return Problems.of(
        HttpStatus.NOT_FOUND, "PUBLICATION_NOT_FOUND", "Nothing was published for the run");
  }

  @ExceptionHandler(InvalidDecisionException.class)
  ProblemDetail invalid(InvalidDecisionException failure) {
    return Problems.of(
        HttpStatus.BAD_REQUEST,
        "INVALID_REQUEST",
        Objects.requireNonNullElse(failure.getMessage(), "Invalid request"));
  }
}
