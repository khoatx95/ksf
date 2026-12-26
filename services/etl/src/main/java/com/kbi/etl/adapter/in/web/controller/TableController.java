package com.kbi.etl.adapter.in.web.controller;

import com.kbi.etl.adapter.in.web.dto.request.RestoreRequest;
import com.kbi.etl.adapter.in.web.dto.response.PageResponse;
import com.kbi.etl.adapter.in.web.dto.response.TableInputResponse;
import com.kbi.etl.adapter.in.web.dto.response.TableResponse;
import com.kbi.etl.adapter.in.web.dto.response.TableVersionResponse;
import com.kbi.etl.adapter.in.web.mapping.PageWebMapper;
import com.kbi.etl.adapter.in.web.mapping.TableWebMapper;
import com.kbi.etl.adapter.in.web.security.CallerResolver;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.port.in.ReadTablesUseCase;
import com.kbi.etl.application.port.in.RestoreTableUseCase;
import com.kbi.etl.domain.model.TableName;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The tables of the lake (PRD-021), present only with {@code etl.features.lakehouse}. */
@RestController
@RequestMapping(path = "/v1/tables/{layer}", produces = MediaType.APPLICATION_JSON_VALUE)
public class TableController {

  private static final String LAYERS = "silver|gold";

  private final ReadTablesUseCase readTables;
  private final RestoreTableUseCase restoreTable;

  /** Serves the tables with the use cases. */
  public TableController(ReadTablesUseCase readTables, RestoreTableUseCase restoreTable) {
    this.readTables = readTables;
    this.restoreTable = restoreTable;
  }

  /** GET /v1/tables/{layer}. */
  @GetMapping
  public PageResponse<TableResponse> list(
      Authentication authentication,
      @PathVariable @Pattern(regexp = LAYERS) String layer,
      @RequestParam(defaultValue = "" + PageQuery.DEFAULT_LIMIT) @Min(1) @Max(PageQuery.MAX_LIMIT)
          int limit,
      @RequestParam(required = false) @Size(min = 1, max = 600) @Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    return PageWebMapper.toResponse(
        readTables.list(
            CallerResolver.resolve(authentication),
            TableWebMapper.layer(layer),
            PageWebMapper.query(limit, cursor)),
        TableWebMapper::toResponse);
  }

  /** GET /v1/tables/{layer}/{name}/versions. */
  @GetMapping("/{name}/versions")
  public PageResponse<TableVersionResponse> versions(
      Authentication authentication,
      @PathVariable @Pattern(regexp = LAYERS) String layer,
      @PathVariable String name,
      @RequestParam(defaultValue = "" + PageQuery.DEFAULT_LIMIT) @Min(1) @Max(PageQuery.MAX_LIMIT)
          int limit,
      @RequestParam(required = false) @Size(min = 1, max = 600) @Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    PageQuery page = PageWebMapper.query(limit, cursor);
    return PageWebMapper.toResponse(
        readTables.versions(
            CallerResolver.resolve(authentication),
            new TableName(TableWebMapper.layer(layer), name),
            page.limit(),
            TableWebMapper.before(page.after())),
        TableWebMapper::toResponse);
  }

  /** GET /v1/tables/{layer}/{name}/versions/{version}/inputs. */
  @GetMapping("/{name}/versions/{version}/inputs")
  public PageResponse<TableInputResponse> inputs(
      Authentication authentication,
      @PathVariable @Pattern(regexp = LAYERS) String layer,
      @PathVariable String name,
      @PathVariable @Min(0) long version,
      @RequestParam(defaultValue = "" + PageQuery.DEFAULT_LIMIT) @Min(1) @Max(PageQuery.MAX_LIMIT)
          int limit,
      @RequestParam(required = false) @Size(min = 1, max = 600) @Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    return PageWebMapper.toResponse(
        readTables.inputs(
            CallerResolver.resolve(authentication),
            new TableName(TableWebMapper.layer(layer), name),
            version,
            PageWebMapper.query(limit, cursor)),
        TableWebMapper::toResponse);
  }

  /** POST /v1/tables/{layer}/{name}/restores. */
  @PostMapping(path = "/{name}/restores", consumes = MediaType.APPLICATION_JSON_VALUE)
  public TableResponse restore(
      Authentication authentication,
      @PathVariable @Pattern(regexp = LAYERS) String layer,
      @PathVariable String name,
      @Valid @RequestBody RestoreRequest request) {
    return TableWebMapper.toResponse(
        restoreTable.restore(
            CallerResolver.resolve(authentication),
            new TableName(TableWebMapper.layer(layer), name),
            request.version()));
  }
}
