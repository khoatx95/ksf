package com.kbi.etl.adapter.in.web.graphql;

import com.kbi.etl.domain.exception.InvalidCursorException;
import com.kbi.etl.domain.exception.InvalidRequestException;
import com.kbi.etl.domain.exception.ResourceNotFoundException;
import graphql.GraphqlErrorBuilder;
import graphql.execution.DataFetcherExceptionHandler;
import graphql.execution.DataFetcherExceptionHandlerParameters;
import graphql.execution.DataFetcherExceptionHandlerResult;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Tells the client what is wrong with its query; any other failure ends the whole request. */
final class QueryFailures implements DataFetcherExceptionHandler {

  @Override
  public CompletableFuture<DataFetcherExceptionHandlerResult> handleException(
      DataFetcherExceptionHandlerParameters failed) {
    Throwable failure = failed.getException();
    String code = code(failure);
    if ("INTERNAL_ERROR".equals(code)) {
      failed
          .getDataFetchingEnvironment()
          .getGraphQlContext()
          .put(
              RuntimeException.class,
              failure instanceof RuntimeException known
                  ? known
                  : new IllegalStateException(failure));
    }
    return CompletableFuture.completedFuture(
        DataFetcherExceptionHandlerResult.newResult(
                GraphqlErrorBuilder.newError(failed.getDataFetchingEnvironment())
                    .message("%s", failure.getMessage())
                    .extensions(Map.of("code", code))
                    .build())
            .build());
  }

  private static String code(Throwable failure) {
    if (failure instanceof InvalidRequestException invalid) {
      return invalid.code();
    }
    if (failure instanceof InvalidCursorException) {
      return "INVALID_REQUEST";
    }
    return failure instanceof ResourceNotFoundException ? "NOT_FOUND" : "INTERNAL_ERROR";
  }
}
