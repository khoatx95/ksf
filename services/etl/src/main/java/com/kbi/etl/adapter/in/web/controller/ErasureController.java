package com.kbi.etl.adapter.in.web.controller;

import com.kbi.etl.adapter.in.web.dto.request.ErasureRequestBody;
import com.kbi.etl.adapter.in.web.dto.response.ErasureResponse;
import com.kbi.etl.adapter.in.web.dto.response.PageResponse;
import com.kbi.etl.adapter.in.web.mapping.PageWebMapper;
import com.kbi.etl.adapter.in.web.mapping.QualityWebMapper;
import com.kbi.etl.adapter.in.web.security.CallerResolver;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.port.in.RequestErasureUseCase;
import com.kbi.etl.domain.model.ErasureRequest;
import com.kbi.etl.domain.model.Person;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Requests to erase a person, present only with {@code etl.features.data-quality}. */
@RestController
@RequestMapping(path = "/v1/erasures", produces = MediaType.APPLICATION_JSON_VALUE)
public class ErasureController {

  private final RequestErasureUseCase erasures;

  /** Serves the requests with the use case. */
  public ErasureController(RequestErasureUseCase erasures) {
    this.erasures = erasures;
  }

  /** POST /v1/erasures. */
  @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<ErasureResponse> request(
      Authentication authentication, @Valid @RequestBody ErasureRequestBody body) {
    ErasureRequest request =
        erasures.request(
            CallerResolver.resolve(authentication),
            new Person(body.personKind(), body.identifier()));
    return ResponseEntity.created(URI.create("/v1/erasures/" + request.id()))
        .body(QualityWebMapper.toResponse(request));
  }

  /** GET /v1/erasures. */
  @GetMapping
  public PageResponse<ErasureResponse> list(
      Authentication authentication,
      @RequestParam(defaultValue = "" + PageQuery.DEFAULT_LIMIT) @Min(1) @Max(PageQuery.MAX_LIMIT)
          int limit,
      @RequestParam(required = false) @Size(min = 1, max = 600) @Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    return PageWebMapper.toResponse(
        erasures.list(CallerResolver.resolve(authentication), PageWebMapper.query(limit, cursor)),
        QualityWebMapper::toResponse);
  }

  /** GET /v1/erasures/{id}. */
  @GetMapping("/{id}")
  public ErasureResponse get(Authentication authentication, @PathVariable UUID id) {
    return QualityWebMapper.toResponse(erasures.read(CallerResolver.resolve(authentication), id));
  }
}
