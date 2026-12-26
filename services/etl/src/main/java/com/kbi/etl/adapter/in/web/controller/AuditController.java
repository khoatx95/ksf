package com.kbi.etl.adapter.in.web.controller;

import com.kbi.etl.adapter.in.web.dto.response.AuditEventResponse;
import com.kbi.etl.adapter.in.web.dto.response.PageResponse;
import com.kbi.etl.adapter.in.web.mapping.PageWebMapper;
import com.kbi.etl.adapter.in.web.security.CallerResolver;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.port.in.ListAuditEventsUseCase;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The audit trail, which administrators read (PRD-015 FR-007). */
@RestController
@RequestMapping(path = "/v1/audit-events", produces = MediaType.APPLICATION_JSON_VALUE)
public class AuditController {

  private final ListAuditEventsUseCase listEvents;

  /** Serves the trail with the use case. */
  public AuditController(ListAuditEventsUseCase listEvents) {
    this.listEvents = listEvents;
  }

  /** GET /v1/audit-events. */
  @GetMapping
  public PageResponse<AuditEventResponse> list(
      Authentication authentication,
      @RequestParam(defaultValue = "" + PageQuery.DEFAULT_LIMIT) @Min(1) @Max(PageQuery.MAX_LIMIT)
          int limit,
      @RequestParam(required = false)
          @Size(min = 1, max = 600)
          @jakarta.validation.constraints.Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    return PageWebMapper.toResponse(
        listEvents.list(CallerResolver.resolve(authentication), PageWebMapper.query(limit, cursor)),
        event ->
            new AuditEventResponse(
                event.id(),
                event.actor(),
                event.action(),
                event.target(),
                event.occurredAt(),
                event.traceId()));
  }
}
