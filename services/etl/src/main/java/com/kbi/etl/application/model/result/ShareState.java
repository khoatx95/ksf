package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.Share;
import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** A share as the service applied it; a revoked one never comes back. */
public record ShareState(Share share, @Nullable Instant revokedAt) {

  /** Whether the recipient may read on the day. */
  public boolean isActive(LocalDate day) {
    return revokedAt == null && share.isActive(day);
  }
}
