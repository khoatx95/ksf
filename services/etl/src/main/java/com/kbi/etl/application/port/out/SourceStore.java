package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceType;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** Keeps every version of every source. */
public interface SourceStore {

  /** Stores version 1 with its audit event; a conflict when the name is taken. */
  void insert(Source source, AuditEvent event);

  /** Stores the next version with its audit event; a conflict when another change was first. */
  void update(Source source, AuditEvent event);

  /** The current version. */
  Optional<Source> find(SourceName name);

  /** One version. */
  Optional<Source> findVersion(SourceName name, int version);

  /** The current versions whose names follow {@code after}, in name order. */
  List<Source> list(int limit, @Nullable String after);

  /** The current versions of the sources of a type that are enabled, in name order. */
  List<Source> enabled(SourceType type);
}
