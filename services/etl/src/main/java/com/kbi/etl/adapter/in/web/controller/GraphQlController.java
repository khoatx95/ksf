package com.kbi.etl.adapter.in.web.controller;

import com.kbi.etl.adapter.in.web.dto.request.GraphQlRequest;
import com.kbi.etl.adapter.in.web.graphql.DatasetGraphs;
import com.kbi.etl.adapter.in.web.security.DataClientResolver;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The published datasets over GraphQL (PRD-024 FR-005). */
@RestController
@RequestMapping(path = "/v1/graphql", produces = MediaType.APPLICATION_JSON_VALUE)
public class GraphQlController {

  private final DatasetGraphs graphs;

  /** Runs the queries on the graphs. */
  public GraphQlController(DatasetGraphs graphs) {
    this.graphs = graphs;
  }

  /** POST /v1/graphql. */
  @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
  public Map<String, Object> run(
      Authentication authentication, @Valid @RequestBody GraphQlRequest request) {
    return graphs.run(DataClientResolver.resolve(authentication), request);
  }
}
