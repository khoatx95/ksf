package com.kbi.etl.application.service.extraction;

import com.kbi.etl.application.model.result.ExtractionProgress;
import com.kbi.etl.application.model.result.SourceRecord;
import com.kbi.etl.domain.model.ChangeMarkers;
import com.kbi.etl.domain.model.DateRange;
import com.kbi.etl.domain.model.ExtractionSettings;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.Source;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** One run of the extractor and where its files are. */
record Extraction(
    Run run, Source source, ExtractionSettings settings, ExtractionProgress progress) {

  /** Where the files of the run are; the date is the run's, so a repeated step finds them. */
  String path() {
    return "raw/source=%s/dt=%s/run_id=%s/"
        .formatted(
            source.name().value(), LocalDate.ofInstant(run.createdAt(), ZoneOffset.UTC), run.id());
  }

  /** Where the steps keep what each partition did, until the manifest is stored. */
  String workPath() {
    return "work/run_id=%s/".formatted(run.id());
  }

  /** The first change to ask for. */
  @Nullable String since() {
    DateRange range = run.range();
    return range == null
        ? progress.from().marker()
        : range.from().atStartOfDay(ZoneOffset.UTC).toInstant().toString();
  }

  /** Whether the run should store the record. */
  boolean wants(SourceRecord record) {
    DateRange range = run.range();
    if (range == null) {
      return !progress.from().covers(record.marker(), record.fingerprint());
    }
    return Optional.ofNullable(record.marker())
        .flatMap(ChangeMarkers::time)
        .map(time -> LocalDate.ofInstant(time, ZoneOffset.UTC))
        .filter(day -> !day.isBefore(range.from()) && !day.isAfter(range.to()))
        .isPresent();
  }
}
