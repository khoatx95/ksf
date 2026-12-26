package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.Classification;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunTrigger;
import com.kbi.etl.domain.model.SourceName;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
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

  /** Its name in the folder of the run. */
  public static final String NAME = "_manifest.json";

  /** Where the files of a run are; the date is the run's, so a repeated step finds them. */
  public static String folder(SourceName source, Run run) {
    return "raw/source=%s/dt=%s/run_id=%s/"
        .formatted(source.value(), LocalDate.ofInstant(run.createdAt(), ZoneOffset.UTC), run.id());
  }

  /** Where the manifest of a run is. */
  public static String key(SourceName source, Run run) {
    return folder(source, run) + NAME;
  }

  /** The manifest with other files. */
  public ExtractionManifest with(List<LakePart> valid, List<LakePart> refused) {
    return new ExtractionManifest(
        source,
        sourceVersion,
        schemaVersion,
        dataset,
        classification,
        runId,
        createdAt,
        trigger,
        cursorFrom,
        cursorTo,
        valid.stream().mapToInt(LakePart::records).sum(),
        refused.stream().mapToInt(LakePart::records).sum(),
        valid,
        refused);
  }

  /** Copies the parts. */
  public ExtractionManifest {
    parts = List.copyOf(parts);
    rejected = List.copyOf(rejected);
  }
}
