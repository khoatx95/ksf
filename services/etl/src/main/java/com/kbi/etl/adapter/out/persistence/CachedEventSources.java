package com.kbi.etl.adapter.out.persistence;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.kbi.etl.application.port.out.EventSources;
import com.kbi.etl.application.port.out.SourceStore;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceType;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Reads a source at most once in a few seconds, whatever the number of requests. */
public final class CachedEventSources implements EventSources {

  /** A source that is disabled is refused after at most this time. */
  private static final Duration KEPT = Duration.ofSeconds(5);

  private static final int MAX_NAMES = 10_000;

  private final SourceStore sources;

  /** Unknown names are kept as well, so guessing them does not reach the database. */
  private final Cache<SourceName, Optional<Source>> current =
      Caffeine.newBuilder().maximumSize(MAX_NAMES).expireAfterWrite(KEPT).build();

  /** Reads from the store. */
  public CachedEventSources(SourceStore sources) {
    this.sources = sources;
  }

  @Override
  public Optional<Source> find(SourceName name) {
    return Objects.requireNonNull(current.get(name, sources::find));
  }

  @Override
  public List<Source> enabled(SourceType type) {
    return sources.enabled(type);
  }
}
