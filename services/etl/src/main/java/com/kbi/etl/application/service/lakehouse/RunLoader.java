package com.kbi.etl.application.service.lakehouse;

import com.kbi.etl.application.model.command.TableChange;
import com.kbi.etl.application.model.result.BronzeRecord;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.ExtractionManifest;
import com.kbi.etl.application.model.result.LakePart;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.application.service.ports.LoadPorts;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.LakeColumn;
import com.kbi.etl.domain.model.LakeDataset;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Loads finished runs of the extractor (PRD-021 FR-002). A run without a manifest is not finished,
 * and one whose files do not match the manifest is reported and left out.
 */
final class RunLoader {

  private static final Logger LOG = LoggerFactory.getLogger(RunLoader.class);
  private static final String MANIFEST = "/_manifest.json";
  private static final Pattern RUN = Pattern.compile("/run_id=([0-9a-f-]{36})/");
  private static final int PAGE = 100;

  private record FinishedRun(String folder, ExtractionManifest manifest) {}

  private final LakehousePorts ports;
  private final LoadPorts inputs;
  private final BronzeTable bronze;

  RunLoader(LakehousePorts ports, LoadPorts inputs) {
    this.ports = ports;
    this.inputs = inputs;
    this.bronze = new BronzeTable(ports);
  }

  /** Loads the runs of the dataset that its table does not have yet, the oldest first. */
  void load(LakeDataset dataset) {
    Set<String> loaded =
        ports
            .tables()
            .find(dataset.bronze())
            .map(table -> table.positions().keySet())
            .orElse(Set.of());
    List<FinishedRun> runs = new ArrayList<>();
    for (SourceName source : sources(dataset.name())) {
      for (String key : ports.lake().list("raw/source=" + source.value() + "/")) {
        Matcher run = RUN.matcher(key);
        if (key.endsWith(MANIFEST) && run.find() && !loaded.contains(position(run.group(1)))) {
          read(key).ifPresent(runs::add);
        }
      }
    }
    runs.stream()
        .filter(run -> run.manifest().dataset().equals(dataset.name().value()))
        .sorted(Comparator.comparing(run -> run.manifest().createdAt()))
        .forEach(run -> store(dataset, run));
  }

  private static String position(Object run) {
    return "run/" + run;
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

  private void store(LakeDataset dataset, FinishedRun run) {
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
        return;
      }
      parts.add(records.get());
    }
    List<LakeColumn> columns = columns(manifest);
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
    bronze.append(
        dataset.bronze(),
        current ->
            Optional.of(
                new TableChange(
                    "LOAD",
                    ports.files().columns(),
                    InputColumns.accept(
                        current.map(TableSnapshot::properties).orElse(Map.of()),
                        manifest.source(),
                        columns,
                        dataset),
                    files,
                    List.of(),
                    Map.of(position(manifest.runId()), 1L))));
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
