package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.Classification;
import com.kbi.etl.domain.model.RunTrigger;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What a finished run stored; a run without one is not to be read (PRD-017 FR-004). */
public record ExtractionManifest(
    String source,
    int sourceVersion,
    int schemaVersion,
    String dataset,
    Classification classification,
    UUID runId,
    Instant createdAt,
    RunTrigger trigger,
    @Nullable String cursorFrom,
    @Nullable String cursorTo,
    int records,
    int rejectedRecords,
    List<LakePart> parts,
    List<LakePart> rejected) {

  /** Copies the parts. */
  public ExtractionManifest {
    parts = List.copyOf(parts);
    rejected = List.copyOf(rejected);
  }
}
