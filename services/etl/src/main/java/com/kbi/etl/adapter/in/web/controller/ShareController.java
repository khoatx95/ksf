package com.kbi.etl.adapter.in.web.controller;

import com.kbi.etl.adapter.in.web.dto.response.DataAccessResponse;
import com.kbi.etl.adapter.in.web.dto.response.PageResponse;
import com.kbi.etl.adapter.in.web.dto.response.ShareResponse;
import com.kbi.etl.adapter.in.web.mapping.PageWebMapper;
import com.kbi.etl.adapter.in.web.mapping.ShareWebMapper;
import com.kbi.etl.adapter.in.web.security.CallerResolver;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.port.in.ReadSharesUseCase;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The shares of published data, present only with {@code dashboards-and-sharing}. */
@RestController
@RequestMapping(path = "/v1/shares", produces = MediaType.APPLICATION_JSON_VALUE)
public class ShareController {

  private final ReadSharesUseCase shares;
  private final Clock clock;

  /** Serves the shares with the use case. */
  public ShareController(ReadSharesUseCase shares, Clock clock) {
    this.shares = shares;
    this.clock = clock;
  }

  /** GET /v1/shares. */
  @GetMapping
  public PageResponse<ShareResponse> list(
      Authentication authentication,
      @RequestParam(defaultValue = "" + PageQuery.DEFAULT_LIMIT) @Min(1) @Max(PageQuery.MAX_LIMIT)
          int limit,
      @RequestParam(required = false) @Size(min = 1, max = 600) @Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    return PageWebMapper.toResponse(
        shares.list(CallerResolver.resolve(authentication), PageWebMapper.query(limit, cursor)),
        state -> ShareWebMapper.toResponse(state, LocalDate.now(clock)));
  }

  /** GET /v1/shares/{name}/accesses. */
  @GetMapping("/{name}/accesses")
  public PageResponse<DataAccessResponse> accesses(
      Authentication authentication,
      @PathVariable String name,
      @RequestParam(defaultValue = "" + PageQuery.DEFAULT_LIMIT) @Min(1) @Max(PageQuery.MAX_LIMIT)
          int limit,
      @RequestParam(required = false) @Size(min = 1, max = 600) @Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    return PageWebMapper.toResponse(
        shares.accesses(
            CallerResolver.resolve(authentication), name, PageWebMapper.query(limit, cursor)),
        ShareWebMapper::toResponse);
  }

  /** POST /v1/shares/{name}/revocations. */
  @PostMapping("/{name}/revocations")
  public ShareResponse revoke(Authentication authentication, @PathVariable String name) {
    return ShareWebMapper.toResponse(
        shares.revoke(CallerResolver.resolve(authentication), name), LocalDate.now(clock));
  }
}
