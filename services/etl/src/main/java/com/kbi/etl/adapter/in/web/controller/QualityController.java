package com.kbi.etl.adapter.in.web.controller;

import com.kbi.etl.adapter.in.web.dto.response.PageResponse;
import com.kbi.etl.adapter.in.web.dto.response.QualityResultResponse;
import com.kbi.etl.adapter.in.web.mapping.PageWebMapper;
import com.kbi.etl.adapter.in.web.mapping.QualityWebMapper;
import com.kbi.etl.adapter.in.web.security.CallerResolver;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.port.in.ReadQualityUseCase;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The quality of the datasets (PRD-023 FR-001), present only with the lakehouse. */
@RestController
@RequestMapping(path = "/v1/quality-results", produces = MediaType.APPLICATION_JSON_VALUE)
public class QualityController {

  private final ReadQualityUseCase readQuality;

  /** Serves the results with the use case. */
  public QualityController(ReadQualityUseCase readQuality) {
    this.readQuality = readQuality;
  }

  /** GET /v1/quality-results. */
  @GetMapping
  public PageResponse<QualityResultResponse> list(
      Authentication authentication,
      @RequestParam(defaultValue = "" + PageQuery.DEFAULT_LIMIT) @Min(1) @Max(PageQuery.MAX_LIMIT)
          int limit,
      @RequestParam(required = false) @Size(min = 1, max = 600) @Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    return PageWebMapper.toResponse(
        readQuality.list(
            CallerResolver.resolve(authentication), PageWebMapper.query(limit, cursor)),
        result -> QualityWebMapper.toResponse(result, readQuality.isMet(result)));
  }
}
