package com.kbi.etl.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A live board as the API shows it. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LiveBoardResponse(
    String dataset,
    Instant measuredAt,
    @Nullable Instant latestEventAt,
    @Nullable Long ageSeconds,
    List<Minute> minutes) {

  /** The events of one minute. */
  public record Minute(Instant startedAt, long events) {}
}
