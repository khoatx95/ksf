package com.kbi.etl.application.service.extraction;

import com.kbi.etl.application.model.result.ExtractionManifest;
import com.kbi.etl.application.model.result.ExtractionProgress;
import com.kbi.etl.application.model.result.LakePart;
import com.kbi.etl.application.model.result.PartitionProgress;
import com.kbi.etl.application.model.result.StepContext;
import com.kbi.etl.application.model.result.StepResult;
import com.kbi.etl.application.service.JobRunner;
import com.kbi.etl.application.service.SourceEndpoints;
import com.kbi.etl.application.service.ports.ExtractionPorts;
import com.kbi.etl.domain.exception.EndpointRefusedException;
import com.kbi.etl.domain.exception.InvalidSourceException;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.DateRange;
import com.kbi.etl.domain.model.ExtractionCursor;
import com.kbi.etl.domain.model.ExtractionSettings;
import com.kbi.etl.domain.model.JobKind;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceSchema;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

/**
 * Reads a REST or GraphQL source into the lake (PRD-017). Each step reads one chunk of every
 * partition in parallel, and the last writes the manifest. What a partition did in a step is stored
 * as soon as it is done, so a step that is repeated reads only what is missing.
 */
public final class ExtractionRunner implements JobRunner {

  private final ExtractionPorts ports;
  private final SourceEndpoints endpoints;
  private final ChunkReader chunks;
  private final int parallel;

  /**
   * How much is held at the same time.
   *
   * @param parallel how many partitions are read at the same time
   * @param chunkBytes how much text a chunk, and so a part, holds before it is compressed
   */
  public record Limits(int parallel, int chunkBytes) {}

  /** Reads sources whose hosts are allowed. */
  public ExtractionRunner(
      ExtractionPorts ports, SourceEndpoints endpoints, Clock clock, Limits limits) {
    this.ports = ports;
    this.endpoints = endpoints;
    this.chunks = new ChunkReader(ports, clock, limits.chunkBytes());
    this.parallel = limits.parallel();
  }

  @Override
  public JobKind kind() {
    return JobKind.EXTRACT;
  }

  @Override
  public StepResult run(StepContext context) {
    Run run = context.run();
    SourceName name = run.job().source().orElseThrow();
    Source source = ports.sources().findVersion(name, run.definitionVersion()).orElseThrow();
    String checkpoint = context.checkpoint();
    Extraction extraction;
    ExtractionProgress progress;
    try {
      // The registry checked this too, but the operator's list and the name's address can change.
      endpoints.check(source.definition().endpoint());
      ExtractionSettings settings = ExtractionSettings.of(source.definition());
      endpoints.check(settings.access().endpoint());
      progress =
          checkpoint == null
              ? begin(name, settings, context)
              : ports.documents().progress(checkpoint);
      extraction = new Extraction(run, source, settings, progress);
    } catch (EndpointRefusedException | InvalidSourceException e) {
      throw new StepFailedException(
          Objects.requireNonNullElse(e.getMessage(), "The source is not valid"), e);
    }
    if (progress.partitions().stream().allMatch(PartitionProgress::done)) {
      return finish(extraction);
    }
    ExtractionProgress next =
        new ExtractionProgress(
            progress.from(), progress.schemaVersion(), readChunks(extraction, context.step()));
    return StepResult.next(ports.documents().write(next));
  }

  private ExtractionProgress begin(
      SourceName name, ExtractionSettings settings, StepContext context) {
    int schema =
        ports
            .schemas()
            .latest(name)
            .map(SourceSchema::version)
            .orElseThrow(() -> new StepFailedException("The source has no schema", null));
    DateRange range = context.run().range();
    if (range != null && settings.changes().field() == null) {
      throw new StepFailedException("The source does not tell when a record changed", null);
    }
    String cursor = context.cursor();
    ExtractionCursor from =
        cursor == null || range != null
            ? ExtractionCursor.BEGINNING
            : ports.documents().cursor(cursor);
    List<@Nullable String> partitions =
        settings.partitions().isEmpty()
            ? Collections.singletonList(null)
            : new ArrayList<>(settings.partitions());
    return new ExtractionProgress(
        from,
        schema,
        partitions.stream()
            .map(partition ->
                new PartitionProgress(
                    partition, false, null, ExtractionCursor.BEGINNING, List.of(), List.of()))
            .toList());
  }

  private List<PartitionProgress> readChunks(Extraction extraction, int step) {
    List<PartitionProgress> before = extraction.progress().partitions();
    // Collecting waits for all of them; closing interrupts them when the service stops.
    try (ExecutorService threads =
        Executors.newFixedThreadPool(Math.min(parallel, before.size()))) {
      return collect(
          IntStream.range(0, before.size())
              .mapToObj(index -> threads.submit(() -> chunks.next(extraction, step, index)))
              .toList());
    }
  }

  /** Waits for every partition, so that one that fails costs the others nothing. */
  private static List<PartitionProgress> collect(List<Future<PartitionProgress>> running) {
    List<PartitionProgress> after = new ArrayList<>();
    StepFailedException failure = null;
    for (Future<PartitionProgress> partition : running) {
      try {
        after.add(partition.get());
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new StepFailedException("The extraction was interrupted", e);
      } catch (ExecutionException e) {
        if (e.getCause() instanceof StepFailedException known) {
          failure =
              new StepFailedException(
                  Objects.requireNonNullElse(known.getMessage(), "A partition failed"), e);
        } else if (failure == null) {
          failure = new StepFailedException("A partition failed unexpectedly", e);
        }
      }
    }
    if (failure != null) {
      throw failure;
    }
    return after;
  }

  private StepResult finish(Extraction extraction) {
    ExtractionProgress progress = extraction.progress();
    Run run = extraction.run();
    ExtractionCursor reached =
        progress.partitions().stream()
            .map(PartitionProgress::high)
            .reduce(progress.from(), ExtractionCursor::merge);
    List<LakePart> parts =
        progress.partitions().stream().flatMap(partition -> partition.parts().stream()).toList();
    List<LakePart> rejected =
        progress.partitions().stream().flatMap(partition -> partition.rejected().stream()).toList();
    ExtractionManifest manifest =
        new ExtractionManifest(
            extraction.source().name().value(),
            extraction.source().version(),
            progress.schemaVersion(),
            extraction.source().definition().dataset().value(),
            extraction.source().definition().classification(),
            run.id(),
            run.createdAt(),
            run.trigger(),
            progress.from().marker(),
            reached.marker(),
            parts.stream().mapToInt(LakePart::records).sum(),
            rejected.stream().mapToInt(LakePart::records).sum(),
            parts,
            rejected);
    ports
        .lake()
        .put(
            extraction.path() + ExtractionManifest.NAME,
            ports.documents().write(manifest).getBytes(StandardCharsets.UTF_8));
    ports.lake().list(extraction.workPath()).forEach(ports.lake()::delete);
    ports
        .metrics()
        .extracted(extraction.source().name(), manifest.records(), manifest.rejectedRecords());
    return StepResult.done(reached.marker() == null ? null : ports.documents().write(reached));
  }
}
