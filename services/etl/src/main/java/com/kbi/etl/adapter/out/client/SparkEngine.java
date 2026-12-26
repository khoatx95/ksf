package com.kbi.etl.adapter.out.client;

import com.kbi.etl.application.model.command.EngineJob;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.EngineResult;
import com.kbi.etl.application.port.out.TransformEngine;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.ColumnType;
import java.util.List;
import java.util.Map;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Transforms datasets in the container that runs Spark (PRD-021 FR-006). */
public final class SparkEngine implements TransformEngine {

  private record Job(
      List<Table> tables,
      List<EngineJob.Query> steps,
      List<EngineJob.Query> lists,
      List<Output> outputs) {}

  private record Output(String sql, String folder) {}

  private record Table(String name, List<Column> columns, List<String> files) {}

  private record Column(String name, String type) {}

  private record Result(Map<String, List<List<String>>> lists, List<NewFile> files) {}

  private record NewFile(String path, long bytes, long records) {}

  private final RestClient http;

  /** Sends jobs with the client, which waits as long as a job may take. */
  public SparkEngine(RestClient http) {
    this.http = http;
  }

  @Override
  public String name() {
    return "spark";
  }

  @Override
  public String quoted(String column) {
    return "`" + column + "`";
  }

  @Override
  public String field(String document, String field) {
    return "get_json_object(" + document + ", '$." + field + "')";
  }

  @Override
  public String type(ColumnType type) {
    return type.name();
  }

  @Override
  public String seconds(String time) {
    return "unix_timestamp(" + time + ")";
  }

  @Override
  public EngineResult run(EngineJob job) {
    String sql = job.output();
    Result result;
    try {
      result =
          http.post()
              .uri("/jobs")
              .body(
                  new Job(
                      job.tables().stream().map(this::table).toList(),
                      job.steps(),
                      job.lists(),
                      sql == null ? List.of() : List.of(new Output(sql, job.folder()))))
              .retrieve()
              .body(Result.class);
    } catch (RestClientException e) {
      throw new StepFailedException("The transform failed in Spark, whose log tells why", e);
    }
    if (result == null) {
      throw new StepFailedException("Spark gave no answer", null);
    }
    return new EngineResult(
        result.lists(),
        result.files().stream()
            .map(file -> new DataFile(file.path(), Map.of(), file.bytes(), file.records()))
            .toList());
  }

  private Table table(EngineJob.Table table) {
    return new Table(
        table.name(),
        table.columns().stream()
            .map(column -> new Column(column.name(), type(column.type())))
            .toList(),
        table.files());
  }
}
