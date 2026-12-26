package com.kbi.etl.support;

import com.kbi.etl.application.port.out.SourceStore;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceType;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentSkipListMap;
import org.jspecify.annotations.Nullable;

/** Sources without a database; only what the transforms ask for works. */
final class MemorySources implements SourceStore {

  private final Map<String, Source> sources = new ConcurrentSkipListMap<>();

  void put(Source source) {
    sources.put(source.name().value(), source);
  }

  @Override
  public Optional<Source> find(SourceName name) {
    return Optional.ofNullable(sources.get(name.value()));
  }

  @Override
  public List<Source> list(int limit, @Nullable String after) {
    return sources.values().stream()
        .filter(source -> after == null || source.name().value().compareTo(after) > 0)
        .limit(limit)
        .toList();
  }

  @Override
  public void insert(Source source, AuditEvent event) {
    throw new UnsupportedOperationException();
  }

  @Override
  public void update(Source source, AuditEvent event) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Optional<Source> findVersion(SourceName name, int version) {
    throw new UnsupportedOperationException();
  }

  @Override
  public List<Source> enabled(SourceType type) {
    throw new UnsupportedOperationException();
  }
}
