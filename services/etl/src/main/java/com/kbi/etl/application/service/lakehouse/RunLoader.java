package com.kbi.etl.application.service.lakehouse;

import com.kbi.etl.application.model.command.TableChange;
import com.kbi.etl.application.model.result.BronzeRecord;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.ExtractionManifest;
import com.kbi.etl.application.model.result.LakePart;
import com.kbi.etl.application.model.result.RuleResult;
import com.kbi.etl.application.model.result.TableInput;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.port.out.TransformEngine;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.application.service.ports.LoadPorts;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.LakeColumn;
import com.kbi.etl.domain.model.LakeDataset;
import com.kbi.etl.domain.model.QualityRule.Kind;
import com.kbi.etl.domain.model.QualityRule.Severity;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceName;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Loads finished runs of the extractor (PRD-021 FR-002). A run without a manifest is not finished,
 * and one whose files do not match the manifest is reported and left out, as is one with a key more
 * than once (PRD-023 FR-002).
 */
final class RunLoader {

  private static final Logger LOG = LoggerFactory.getLogger(RunLoader.class);
  private static final String MANIFEST = "/" + ExtractionManifest.NAME;
  private static final Pattern RUN = Pattern.compile("/run_id=([0-9a-f-]{36})/");
  private static final int PAGE = 100;

  /** Notes whether the latest run of a source had a key more than once. */
  private static final String REPEATS = "repeats/";

  private record StoredRun(ExtractionManifest manifest, List<DataFile> files) {}

  private record FinishedRun(String folder, ExtractionManifest manifest) {}

  private final LakehousePorts ports;
  private final LoadPorts inputs;
  private final BronzeTable bronze;
  private final QualityCheck quality;

  RunLoader(LakehousePorts ports, LoadPorts inputs, QualityCheck quality) {
    this.quality = quality;
    this.ports = ports;
    this.inputs = inputs;
    this.bronze = new BronzeTable(ports);
  }

  /** Loads the runs of the dataset that its table does not have yet, the oldest first. */
  void load(LakeDataset dataset, TransformEngine engine) {
    List<FinishedRun> runs = missing(dataset);
    List<StoredRun> stored = runs.stream().flatMap(run -> store(dataset, run).stream()).toList();
    Set<UUID> repeating =
        quality.repeating(
            dataset, engine, stored.stream().flatMap(run -> run.files().stream()).toList());
    stored.forEach(run -> add(dataset, run, repeating.contains(run.manifest().runId())));
    Map<String, Long> positions =
        ports.tables().find(dataset.bronze()).map(TableSnapshot::positions).orElse(Map.of());
    boolean isRepeating =
        positions.entrySet().stream()
            .anyMatch(position -> position.getKey().startsWith(REPEATS) && position.getValue() > 0);
    ports
        .quality()
        .record(
            List.of(
                quality.ofRun(
                    dataset,
                    RuleResult.COMPLETE_RUN,
                    Severity.BLOCKING,
                    stored.size() == runs.size()),
                quality.ofRun(
                    dataset,
                    RuleResult.UNIQUE_IN_RUN,
                    dataset.care().rule(Kind.UNIQUE).severity(),
                    !isRepeating)));
  }

  private List<FinishedRun> missing(LakeDataset dataset) {
    Set<String> known =
        ports
            .tables()
            .find(dataset.bronze())
            .map(table -> table.positions().keySet())
            .orElse(Set.of());
    List<FinishedRun> runs = new ArrayList<>();
    for (SourceName source : sources(dataset.name())) {
      for (String key : ports.lake().list("raw/source=" + source.value() + "/")) {
        Matcher run = RUN.matcher(key);
        if (key.endsWith(MANIFEST)
            && run.find()
            && !known.contains(TableInput.run(source.value(), run.group(1)))) {
          read(key).ifPresent(runs::add);
        }
      }
    }
    return runs.stream()
        .filter(run -> run.manifest().dataset().equals(dataset.name().value()))
        .sorted(Comparator.comparing(run -> run.manifest().createdAt()))
        .toList();
  }

  private Optional<FinishedRun> read(String key) {
    return ports
        .lake()
        .read(key)
        .map(text ->
            new FinishedRun(
                key.substring(0, key.length() - MANIFEST.length() + 1),
                inputs.documents().manifest(new String(text, StandardCharsets.UTF_8))));
  }

  private List<SourceName> sources(DatasetName dataset) {
    List<SourceName> found = new ArrayList<>();
    String after = null;
    List<Source> page;
    do {
      page = inputs.sources().list(PAGE, after);
      for (Source source : page) {
        if (source.definition().dataset().equals(dataset)) {
          found.add(source.name());
        }
        after = source.name().value();
      }
    } while (page.size() == PAGE);
    return found;
  }

  /** Writes the files of a run, which no table has yet; empty when it is not complete. */
  private Optional<StoredRun> store(LakeDataset dataset, FinishedRun run) {
    ExtractionManifest manifest = run.manifest();
    List<List<BronzeRecord>> parts = new ArrayList<>();
    for (LakePart part : manifest.parts()) {
      Optional<List<BronzeRecord>> records = records(run, part);
      if (records.isEmpty()) {
        LOG.atError()
            .addKeyValue("dataset.name", dataset.name().value())
            .addKeyValue("run.id", manifest.runId())
            .addKeyValue("file.name", part.name())
            .log("a file does not match its manifest; the run is not loaded");
        ports.metrics().runRefused(dataset.name());
        return Optional.empty();
      }
      parts.add(records.get());
    }
    LocalDate day = LocalDate.ofInstant(manifest.createdAt(), ZoneOffset.UTC);
    List<DataFile> files = new ArrayList<>();
    for (int i = 0; i < parts.size(); i++) {
      if (!parts.get(i).isEmpty()) {
        files.add(
            bronze.store(
                dataset.bronze(),
                manifest.source(),
                day,
                manifest.runId() + "-" + i,
                parts.get(i)));
      }
    }
    return Optional.of(new StoredRun(manifest, files));
  }

  /** Adds the run to the table, or only the note that it was refused. */
  private void add(LakeDataset dataset, StoredRun run, boolean isRepeating) {
    ExtractionManifest manifest = run.manifest();
    boolean isRefused = isRepeating && quality.refusesRepeating(dataset);
    if (isRefused) {
      LOG.atError()
          .addKeyValue("dataset.name", dataset.name().value())
          .addKeyValue("run.id", manifest.runId())
          .log("records of the run have the same key; it is not loaded");
      ports.metrics().runRefused(dataset.name());
    }
    List<LakeColumn> columns = columns(manifest);
    bronze.append(
        dataset.bronze(),
        current -> {
          Map<String, String> properties = current.map(TableSnapshot::properties).orElse(Map.of());
          return Optional.of(
              new TableChange(
                  isRefused ? "REFUSE" : "LOAD",
                  ports.files().columns(),
                  isRefused
                      ? properties
                      : InputColumns.accept(properties, manifest.source(), columns, dataset),
                  isRefused ? List.of() : run.files(),
                  List.of(),
                  Map.of(
                      TableInput.run(manifest.source(), manifest.runId()),
                      isRefused ? 0L : manifest.sourceVersion(),
                      REPEATS + manifest.source(),
                      isRepeating ? 1L : 0L)));
        });
    if (isRefused) {
      run.files().forEach(file -> ports.lake().delete(file.path()));
    }
  }

  private List<LakeColumn> columns(ExtractionManifest manifest) {
    return inputs
        .schemas()
        .find(new SourceName(manifest.source()), manifest.schemaVersion())
        .map(schema -> inputs.recordSchemas().columns(schema.document()))
        .orElseThrow(() -> new StepFailedException("The schema of a run is missing", null));
  }

  /** The records of a part; empty when the file is not the one of the manifest. */
  private Optional<List<BronzeRecord>> records(FinishedRun run, LakePart part) {
    String key = run.folder() + part.name();
    Optional<byte[]> content = ports.lake().read(key);
    if (content.isEmpty()
        || !ports.lake().describe(key, content.get()).sha256().equals(part.sha256())) {
      return Optional.empty();
    }
    String origin = "run/" + run.manifest().runId() + "/" + part.name();
    List<BronzeRecord> records = new ArrayList<>();
    try (BufferedReader lines =
        new BufferedReader(
            new InputStreamReader(
                new GZIPInputStream(new ByteArrayInputStream(content.get())),
                StandardCharsets.UTF_8))) {
      String line = lines.readLine();
      while (line != null) {
        records.add(
            new BronzeRecord(
                origin,
                records.size(),
                null,
                run.manifest().createdAt(),
                null,
                null,
                line,
                null,
                null));
        line = lines.readLine();
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return Optional.of(records);
  }
}
