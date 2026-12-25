package com.kbi.factory.adapter.in.web.error;

import com.kbi.factory.domain.exception.ActiveRunLimitException;
import com.kbi.factory.domain.exception.BuildNotFoundException;
import com.kbi.factory.domain.exception.ConcurrentRunChangeException;
import com.kbi.factory.domain.exception.InvalidRunTransitionException;
import com.kbi.factory.domain.exception.ReviewNotFoundException;
import com.kbi.factory.domain.exception.RunNotFoundException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** The failures of runs; asked before the handler that answers every other failure. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RunExceptionHandler {

  @ExceptionHandler(RunNotFoundException.class)
  ProblemDetail runNotFound() {
    return Problems.of(HttpStatus.NOT_FOUND, "RUN_NOT_FOUND", "Run not found");
  }

  @ExceptionHandler(BuildNotFoundException.class)
  ProblemDetail buildNotFound() {
    return Problems.of(HttpStatus.NOT_FOUND, "BUILD_NOT_FOUND", "No build waits for this result");
  }

  @ExceptionHandler(ReviewNotFoundException.class)
  ProblemDetail reviewNotFound() {
    return Problems.of(HttpStatus.NOT_FOUND, "REVIEW_NOT_FOUND", "The run has no code review");
  }

  @ExceptionHandler(InvalidRunTransitionException.class)
  ProblemDetail stateConflict() {
    return Problems.of(
        HttpStatus.CONFLICT, "RUN_STATE_CONFLICT", "The run is in no state that allows this");
  }

  @ExceptionHandler(ConcurrentRunChangeException.class)
  ProblemDetail concurrentChange() {
    return Problems.of(
        HttpStatus.CONFLICT, "CONCURRENT_CHANGE", "The run changed; read it and try again");
  }

  @ExceptionHandler(ActiveRunLimitException.class)
  ProblemDetail activeRunLimit() {
    return Problems.of(
        HttpStatus.CONFLICT,
        "ACTIVE_RUN_LIMIT",
        "The project has as many unfinished runs as it may have");
  }
}
