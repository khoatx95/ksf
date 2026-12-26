package com.kbi.etl.adapter.in.web.controller;

import com.kbi.etl.adapter.in.web.dto.request.ChangeSourceRequest;
import com.kbi.etl.adapter.in.web.dto.request.RegisterSourceRequest;
import com.kbi.etl.adapter.in.web.dto.response.CredentialResponse;
import com.kbi.etl.adapter.in.web.dto.response.PageResponse;
import com.kbi.etl.adapter.in.web.dto.response.SourceResponse;
import com.kbi.etl.adapter.in.web.mapping.PageWebMapper;
import com.kbi.etl.adapter.in.web.mapping.SourceWebMapper;
import com.kbi.etl.adapter.in.web.security.CallerResolver;
import com.kbi.etl.application.model.command.ChangeSourceCommand;
import com.kbi.etl.application.model.command.RegisterSourceCommand;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.CredentialStatus;
import com.kbi.etl.application.port.in.ChangeSourceUseCase;
import com.kbi.etl.application.port.in.CheckCredentialUseCase;
import com.kbi.etl.application.port.in.ListSourcesUseCase;
import com.kbi.etl.application.port.in.ReadSourceUseCase;
import com.kbi.etl.application.port.in.RegisterSourceUseCase;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceName;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.net.URI;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The source registry of PRD-015, present only with {@code etl.features.source-registry}. */
@RestController
@RequestMapping(path = "/v1/sources", produces = MediaType.APPLICATION_JSON_VALUE)
public class SourceController {

  private final RegisterSourceUseCase registerSource;
  private final ChangeSourceUseCase changeSource;
  private final ReadSourceUseCase readSource;
  private final ListSourcesUseCase listSources;
  private final CheckCredentialUseCase checkCredential;

  /** Serves the registry with the use cases. */
  public SourceController(
      RegisterSourceUseCase registerSource,
      ChangeSourceUseCase changeSource,
      ReadSourceUseCase readSource,
      ListSourcesUseCase listSources,
      CheckCredentialUseCase checkCredential) {
    this.registerSource = registerSource;
    this.changeSource = changeSource;
    this.readSource = readSource;
    this.listSources = listSources;
    this.checkCredential = checkCredential;
  }

  /** POST /v1/sources. */
  @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<SourceResponse> register(
      Authentication authentication, @Valid @RequestBody RegisterSourceRequest request) {
    Source source =
        registerSource.register(
            CallerResolver.resolve(authentication),
            new RegisterSourceCommand(
                new SourceName(request.name()),
                SourceWebMapper.toDefinition(request.definition())));
    return ResponseEntity.created(URI.create("/v1/sources/" + source.name().value()))
        .body(SourceWebMapper.toResponse(source));
  }

  /** GET /v1/sources. */
  @GetMapping
  public PageResponse<SourceResponse> list(
      Authentication authentication,
      @RequestParam(defaultValue = "" + PageQuery.DEFAULT_LIMIT) @Min(1) @Max(PageQuery.MAX_LIMIT)
          int limit,
      @RequestParam(required = false)
          @Size(min = 1, max = 600)
          @jakarta.validation.constraints.Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    return PageWebMapper.toResponse(
        listSources.list(
            CallerResolver.resolve(authentication), PageWebMapper.query(limit, cursor)),
        SourceWebMapper::toResponse);
  }

  /** GET /v1/sources/{name}. */
  @GetMapping("/{name}")
  public SourceResponse get(Authentication authentication, @PathVariable String name) {
    return SourceWebMapper.toResponse(
        readSource.read(CallerResolver.resolve(authentication), new SourceName(name), null));
  }

  /** GET /v1/sources/{name}/versions/{version}. */
  @GetMapping("/{name}/versions/{version}")
  public SourceResponse getVersion(
      Authentication authentication, @PathVariable String name, @PathVariable @Min(1) int version) {
    return SourceWebMapper.toResponse(
        readSource.read(CallerResolver.resolve(authentication), new SourceName(name), version));
  }

  /** PUT /v1/sources/{name}. */
  @PutMapping(path = "/{name}", consumes = MediaType.APPLICATION_JSON_VALUE)
  public SourceResponse change(
      Authentication authentication,
      @PathVariable String name,
      @Valid @RequestBody ChangeSourceRequest request) {
    return SourceWebMapper.toResponse(
        changeSource.change(
            CallerResolver.resolve(authentication),
            new ChangeSourceCommand(
                new SourceName(name),
                request.version(),
                SourceWebMapper.toDefinition(request.definition()))));
  }

  /** GET /v1/sources/{name}/credential. */
  @GetMapping("/{name}/credential")
  public CredentialResponse credential(Authentication authentication, @PathVariable String name) {
    CredentialStatus status =
        checkCredential.check(CallerResolver.resolve(authentication), new SourceName(name));
    return new CredentialResponse(status.version(), status.readAt());
  }
}
