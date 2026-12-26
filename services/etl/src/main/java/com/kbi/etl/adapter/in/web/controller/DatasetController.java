package com.kbi.etl.adapter.in.web.controller;

import com.kbi.etl.adapter.in.web.dto.response.DatasetPageResponse;
import com.kbi.etl.adapter.in.web.dto.response.DatasetResponse;
import com.kbi.etl.adapter.in.web.dto.response.PageResponse;
import com.kbi.etl.adapter.in.web.mapping.DatasetWebMapper;
import com.kbi.etl.adapter.in.web.mapping.PageWebMapper;
import com.kbi.etl.adapter.in.web.security.DataClientResolver;
import com.kbi.etl.application.model.query.DatasetQuery;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.application.model.result.PublishedDataset;
import com.kbi.etl.application.port.in.ReadDatasetsUseCase;
import com.kbi.etl.domain.exception.InvalidRequestException;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Published data for other applications (PRD-024), present only with {@code data-api}. */
@RestController
@RequestMapping(path = "/v1/datasets", produces = MediaType.APPLICATION_JSON_VALUE)
public class DatasetController {

  private static final Set<String> PAGE = Set.of("limit", "cursor");

  private final ReadDatasetsUseCase readDatasets;

  /** Serves the datasets with the use case. */
  public DatasetController(ReadDatasetsUseCase readDatasets) {
    this.readDatasets = readDatasets;
  }

  /** GET /v1/datasets. */
  @GetMapping
  public PageResponse<DatasetResponse> list(
      Authentication authentication,
      @RequestParam(defaultValue = "" + PageQuery.DEFAULT_LIMIT) @Min(1) @Max(PageQuery.MAX_LIMIT)
          int limit,
      @RequestParam(required = false) @Size(min = 1, max = 600) @Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    PageQuery query = PageWebMapper.query(limit, cursor);
    String after = query.after();
    Page<PublishedDataset> page =
        Page.of(
            readDatasets.visible(DataClientResolver.resolve(authentication)).stream()
                .filter(dataset -> after == null || dataset.name().value().compareTo(after) > 0)
                .toList(),
            limit,
            dataset -> dataset.name().value());
    return PageWebMapper.toResponse(
        page,
        dataset ->
            DatasetWebMapper.toResponse(dataset, readDatasets.refreshedAt(dataset).orElse(null)));
  }

  /** GET /v1/datasets/{name}/records; every other parameter is a filter. */
  @GetMapping("/{name}/records")
  public DatasetPageResponse records(
      Authentication authentication,
      @PathVariable String name,
      @RequestParam(defaultValue = "" + PageQuery.DEFAULT_LIMIT) @Min(1) @Max(PageQuery.MAX_LIMIT)
          int limit,
      @RequestParam(required = false) @Size(min = 1, max = 4000) @Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor,
      @RequestParam MultiValueMap<String, String> parameters) {
    Map<String, String> filters = new HashMap<>();
    parameters.forEach((field, values) -> {
      if (!PAGE.contains(field)) {
        if (values.size() != 1) {
          throw new InvalidRequestException("INVALID_FILTER", "A filter has one value");
        }
        filters.put(field, values.getFirst());
      }
    });
    return DatasetWebMapper.toResponse(
        readDatasets.read(
            DataClientResolver.resolve(authentication),
            new DatasetQuery(name, filters, PageWebMapper.query(limit, cursor))));
  }
}
