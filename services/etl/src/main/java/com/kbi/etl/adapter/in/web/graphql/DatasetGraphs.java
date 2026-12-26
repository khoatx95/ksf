package com.kbi.etl.adapter.in.web.graphql;

import com.kbi.etl.adapter.in.web.dto.request.GraphQlRequest;
import com.kbi.etl.application.model.identity.DataClient;
import com.kbi.etl.application.model.result.PublishedDataset;
import com.kbi.etl.application.port.in.AdmitQueryUseCase;
import com.kbi.etl.application.port.in.ReadDatasetsUseCase;
import graphql.ExecutionInput;
import graphql.ExecutionResult;
import graphql.GraphQL;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/** Runs queries on a graph of just the datasets and fields that the client may see (FR-002). */
public final class DatasetGraphs {

  private final ReadDatasetsUseCase readDatasets;
  private final AdmitQueryUseCase admit;

  /** One for each set of scopes, of which there are few, as the catalog is short. */
  private final Map<List<PublishedDataset>, GraphQL> graphs = new ConcurrentHashMap<>();

  /** Reads and admits with the use cases. */
  public DatasetGraphs(ReadDatasetsUseCase readDatasets, AdmitQueryUseCase admit) {
    this.readDatasets = readDatasets;
    this.admit = admit;
  }

  /** The answer as the specification has it; when a store is away there is none. */
  public Map<String, Object> run(DataClient client, GraphQlRequest request) {
    ExecutionInput input =
        ExecutionInput.newExecutionInput(request.query())
            .operationName(request.operationName())
            .variables(Objects.requireNonNullElse(request.variables(), Map.of()))
            .graphQLContext(Map.of(DataClient.class, client))
            .build();
    ExecutionResult result =
        graphs.computeIfAbsent(readDatasets.visible(client), this::graph).execute(input);
    RuntimeException failure = input.getGraphQLContext().get(RuntimeException.class);
    if (failure != null) {
      throw failure;
    }
    return result.toSpecification();
  }

  private GraphQL graph(List<PublishedDataset> datasets) {
    return GraphQL.newGraphQL(new DatasetSchema(readDatasets).of(datasets))
        .instrumentation(new QueryLimits(admit))
        .defaultDataFetcherExceptionHandler(new QueryFailures())
        .build();
  }
}
