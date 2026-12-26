package com.kbi.etl.application.service.extraction;

import com.kbi.etl.application.model.query.SourcePageQuery;
import com.kbi.etl.application.model.result.LakeObject;
import com.kbi.etl.application.model.result.LakePart;
import com.kbi.etl.application.model.result.PartitionProgress;
import com.kbi.etl.application.model.result.SourcePage;
import com.kbi.etl.application.model.result.SourceRecord;
import com.kbi.etl.application.service.ports.ExtractionPorts;
import com.kbi.etl.domain.model.ExtractionCursor;
import com.kbi.etl.domain.model.Source;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/** Reads the next chunk of one partition into at most one part and one rejected part. */
final class ChunkReader {

  /** A slow source leaves a checkpoint this often. */
  private static final Duration MAX_TIME = Duration.ofMinutes(5);

  private final ExtractionPorts ports;
  private final Clock clock;
  private final int chunkBytes;

  ChunkReader(ExtractionPorts ports, Clock clock, int chunkBytes) {
    this.ports = ports;
    this.clock = clock;
    this.chunkBytes = chunkBytes;
  }

  /** The progress after the chunk; one that an earlier attempt of the step stored is reused. */
  PartitionProgress next(Extraction extraction, int step, int index) {
    PartitionProgress before = extraction.progress().partitions().get(index);
    if (before.done()) {
      return before;
    }
    String key = extraction.workPath() + "step-%d-%d.json".formatted(step, index);
    Optional<byte[]> stored = ports.lake().read(key);
    if (stored.isPresent()) {
      return ports.documents().partition(new String(stored.get(), StandardCharsets.UTF_8));
    }
    // The number depends only on the step and the partition, so a repeated step writes over it.
    int number = (step - 1) * extraction.progress().partitions().size() + index + 1;
    PartitionProgress after = read(extraction, before, number);
    ports.lake().put(key, ports.documents().write(after).getBytes(StandardCharsets.UTF_8));
    return after;
  }

  private PartitionProgress read(Extraction extraction, PartitionProgress before, int number) {
    Source source = extraction.source();
    Function<String, List<String>> check =
        ports
            .checks()
            .of(
                ports
                    .schemas()
                    .find(source.name(), extraction.progress().schemaVersion())
                    .orElseThrow()
                    .document());
    PartFile valid = new PartFile();
    PartFile rejected = new PartFile();
    ExtractionCursor high = before.high();
    String position = before.position();
    Instant end = clock.instant().plus(MAX_TIME);
    do {
      SourcePage page =
          ports
              .records()
              .read(
                  new SourcePageQuery(
                      source,
                      extraction.settings(),
                      before.partition(),
                      extraction.since(),
                      position));
      for (SourceRecord record : page.records()) {
        if (extraction.wants(record)) {
          List<String> violations = check.apply(record.json());
          if (violations.isEmpty()) {
            valid.add(record.json());
          } else {
            rejected.add(ports.documents().rejected(record.json(), violations));
          }
          high = high.after(record.marker(), record.fingerprint());
        }
      }
      position = page.next();
    } while (position != null
        && valid.size() + rejected.size() < chunkBytes
        && clock.instant().isBefore(end));
    return new PartitionProgress(
        before.partition(),
        position == null,
        position,
        high,
        store(extraction, "part-%04d.jsonl.gz".formatted(number), valid, before.parts()),
        store(extraction, "rejected-%04d.jsonl.gz".formatted(number), rejected, before.rejected()));
  }

  private List<LakePart> store(
      Extraction extraction, String name, PartFile file, List<LakePart> earlier) {
    if (file.records() == 0) {
      return earlier;
    }
    LakeObject stored = ports.lake().put(extraction.path() + name, file.close());
    List<LakePart> all = new ArrayList<>(earlier);
    all.add(new LakePart(name, file.records(), stored.bytes(), stored.sha256()));
    return all;
  }
}
