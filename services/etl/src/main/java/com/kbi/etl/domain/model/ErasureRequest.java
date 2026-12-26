package com.kbi.etl.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A request to erase a person, without the person (PRD-023 FR-007).
 *
 * @param completedAt when nothing was found in any store any more; absent until then
 */
public record ErasureRequest(
    UUID id,
    String personKind,
    Instant requestedAt,
    String requestedBy,
    @Nullable Instant completedAt,
    List<Result> results) {

  /** How long the service may take (NFR-002). */
  public static final Duration LIMIT = Duration.ofDays(14);

  /**
   * What was done in one store.
   *
   * @param erased how many records so far
   * @param isClean whether the last search found nothing
   */
  public record Result(String store, long erased, boolean isClean, Instant checkedAt) {}

  /** Copies the results. */
  public ErasureRequest {
    results = List.copyOf(results);
  }

  /** The last day on which it must be complete. */
  public Instant dueAt() {
    return requestedAt.plus(LIMIT);
  }

  /** What was done in the store so far. */
  public Optional<Result> result(String store) {
    return results.stream().filter(result -> result.store().equals(store)).findFirst();
  }
}
