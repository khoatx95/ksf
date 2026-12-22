package com.kbi.factory.adapter.in.web.error;

import com.kbi.factory.domain.exception.ContentTooLargeException;
import com.kbi.factory.domain.exception.InputVersionNotFoundException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * The failures of stored content. It is asked first: {@link ApiExceptionHandler} answers every
 * other failure, including the unexpected ones.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class InputExceptionHandler {

  @ExceptionHandler(InputVersionNotFoundException.class)
  ProblemDetail inputNotFound() {
    return Problems.of(HttpStatus.NOT_FOUND, "INPUT_NOT_FOUND", "Input version not found");
  }

  @ExceptionHandler(ContentTooLargeException.class)
  ProblemDetail tooLarge() {
    return Problems.of(
        HttpStatus.CONTENT_TOO_LARGE, "REQUEST_TOO_LARGE", "The request body is too large");
  }
}
