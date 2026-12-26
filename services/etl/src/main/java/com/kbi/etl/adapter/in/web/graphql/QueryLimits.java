package com.kbi.etl.adapter.in.web.graphql;

import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.port.in.AdmitQueryUseCase;
import com.kbi.etl.domain.exception.InvalidRequestException;
import graphql.ExecutionResult;
import graphql.GraphqlErrorBuilder;
import graphql.analysis.QueryComplexityCalculator;
import graphql.analysis.QueryTraverser;
import graphql.analysis.QueryVisitorFieldEnvironment;
import graphql.execution.AbortExecutionException;
import graphql.execution.ExecutionContext;
import graphql.execution.instrumentation.InstrumentationContext;
import graphql.execution.instrumentation.InstrumentationState;
import graphql.execution.instrumentation.SimplePerformantInstrumentation;
import graphql.execution.instrumentation.parameters.InstrumentationExecuteOperationParameters;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** Measures a valid query and has it admitted before anything of it runs (PRD-024 FR-005). */
final class QueryLimits extends SimplePerformantInstrumentation {

  private final AdmitQueryUseCase admit;

  QueryLimits(AdmitQueryUseCase admit) {
    this.admit = admit;
  }

  @Override
  public @Nullable InstrumentationContext<ExecutionResult> beginExecuteOperation(
      InstrumentationExecuteOperationParameters parameters, @Nullable InstrumentationState state) {
    ExecutionContext query = parameters.getExecutionContext();
    try {
      admit.admit(depth(query), cost(query));
    } catch (InvalidRequestException e) {
      AbortExecutionException refused =
          new AbortExecutionException(
              List.of(
                  GraphqlErrorBuilder.newError()
                      .message("%s", e.getMessage())
                      .extensions(Map.of("code", e.code()))
                      .build()));
      refused.initCause(e);
      throw refused;
    }
    return null;
  }

  private static int depth(ExecutionContext query) {
    return QueryTraverser.newQueryTraverser()
        .schema(query.getGraphQLSchema())
        .document(query.getDocument())
        .operationName(query.getExecutionInput().getOperationName())
        .coercedVariables(query.getCoercedVariables())
        .build()
        .reducePreOrder((field, deepest) -> Math.max(deepest, level(field)), 0);
  }

  private static int level(QueryVisitorFieldEnvironment field) {
    int level = 0;
    for (QueryVisitorFieldEnvironment at = field; at != null; at = at.getParentEnvironment()) {
      level++;
    }
    return level;
  }

  /** One for each field, and those of a record as often as the page may have records. */
  private static int cost(ExecutionContext query) {
    return QueryComplexityCalculator.newCalculator()
        .schema(query.getGraphQLSchema())
        .document(query.getDocument())
        .operationName(query.getExecutionInput().getOperationName())
        .variables(query.getCoercedVariables())
        .fieldComplexityCalculator((field, inner) ->
            field.getArguments().get(DatasetSchema.LIMIT) instanceof Integer limit
                // More than a page can have is refused later on.
                ? 1 + Math.clamp(limit, 1, PageQuery.MAX_LIMIT) * inner
                : 1 + inner)
        .build()
        .calculate();
  }
}
