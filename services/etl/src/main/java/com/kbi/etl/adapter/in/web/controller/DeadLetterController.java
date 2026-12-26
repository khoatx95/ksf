package com.kbi.etl.adapter.in.web.controller;

import com.kbi.etl.adapter.in.web.dto.request.ReplayRequest;
import com.kbi.etl.adapter.in.web.dto.response.DeadLetterDetailsResponse;
import com.kbi.etl.adapter.in.web.dto.response.DeadLetterResponse;
import com.kbi.etl.adapter.in.web.dto.response.PageResponse;
import com.kbi.etl.adapter.in.web.dto.response.ReplayResponse;
import com.kbi.etl.adapter.in.web.mapping.DeadLetterWebMapper;
import com.kbi.etl.adapter.in.web.mapping.PageWebMapper;
import com.kbi.etl.adapter.in.web.security.CallerResolver;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.port.in.ReadDeadLettersUseCase;
import com.kbi.etl.application.port.in.ReplayDeadLettersUseCase;
import com.kbi.etl.domain.model.DatasetName;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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

/** Dead letters (PRD-019), present only with {@code etl.features.stream-processing}. */
@RestController
@RequestMapping(path = "/v1/dead-letters", produces = MediaType.APPLICATION_JSON_VALUE)
public class DeadLetterController {

  private final ReadDeadLettersUseCase readLetters;
  private final ReplayDeadLettersUseCase replayLetters;

  /** Serves the dead letters with the use cases. */
  public DeadLetterController(
      ReadDeadLettersUseCase readLetters, ReplayDeadLettersUseCase replayLetters) {
    this.readLetters = readLetters;
    this.replayLetters = replayLetters;
  }

  /** GET /v1/dead-letters/{dataset}. */
  @GetMapping("/{dataset}")
  public PageResponse<DeadLetterResponse> list(
      Authentication authentication,
      @PathVariable String dataset,
      @RequestParam(defaultValue = "" + PageQuery.DEFAULT_LIMIT) @Min(1) @Max(PageQuery.MAX_LIMIT)
          int limit,
      @RequestParam(required = false)
          @Size(min = 1, max = 600)
          @jakarta.validation.constraints.Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    return PageWebMapper.toResponse(
        readLetters.list(
            CallerResolver.resolve(authentication),
            new DatasetName(dataset),
            PageWebMapper.query(limit, cursor)),
        DeadLetterWebMapper::toResponse);
  }

  /** GET /v1/dead-letters/{dataset}/{offset}. */
  @GetMapping("/{dataset}/{offset}")
  public DeadLetterDetailsResponse get(
      Authentication authentication,
      @PathVariable String dataset,
      @PathVariable @Min(0) long offset) {
    return DeadLetterWebMapper.toDetails(
        readLetters.read(CallerResolver.resolve(authentication), new DatasetName(dataset), offset));
  }

  /** POST /v1/dead-letters/{dataset}/replays. */
  @PostMapping(path = "/{dataset}/replays", consumes = MediaType.APPLICATION_JSON_VALUE)
  public ReplayResponse replay(
      Authentication authentication,
      @PathVariable String dataset,
      @Valid @RequestBody ReplayRequest request) {
    return DeadLetterWebMapper.toResult(
        replayLetters.replay(
            CallerResolver.resolve(authentication),
            new DatasetName(dataset),
            DeadLetterWebMapper.toCommands(request)));
  }
}
