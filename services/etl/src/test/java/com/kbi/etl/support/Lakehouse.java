package com.kbi.etl.support;

import com.kbi.etl.adapter.out.contract.AsyncApiTopics;
import com.kbi.etl.adapter.out.contract.YamlLakeDesign;
import com.kbi.etl.adapter.out.json.JacksonEventFormats;
import com.kbi.etl.adapter.out.json.JacksonExtractionDocuments;
import com.kbi.etl.adapter.out.json.JsonSchemaColumns;
import com.kbi.etl.adapter.out.metrics.MicrometerLakehouseMetrics;
import com.kbi.etl.adapter.out.persistence.DeltaTables;
import com.kbi.etl.adapter.out.persistence.DuckDbBronzeFiles;
import com.kbi.etl.adapter.out.persistence.DuckDbEngine;
import com.kbi.etl.adapter.out.validation.JsonSchemaChecks;
import com.kbi.etl.application.model.command.EngineJob;
import com.kbi.etl.application.model.command.RawMessage;
import com.kbi.etl.application.model.command.ReceivedEvent;
import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.EngineResult;
import com.kbi.etl.application.model.result.ExtractionManifest;
import com.kbi.etl.application.model.result.LakeObject;
import com.kbi.etl.application.model.result.LakePart;
import com.kbi.etl.application.model.result.StepContext;
import com.kbi.etl.application.model.result.StepResult;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.application.port.out.TransformEngine;
import com.kbi.etl.application.service.lakehouse.EventArchiver;
import com.kbi.etl.application.service.lakehouse.TransformRunner;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.application.service.ports.LoadPorts;
import com.kbi.etl.domain.model.Classification;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.DateRange;
import com.kbi.etl.domain.model.JobDefinition;
import com.kbi.etl.domain.model.JobKind;
import com.kbi.etl.domain.model.JobName;
import com.kbi.etl.domain.model.LakeDataset;
import com.kbi.etl.domain.model.Role;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunProgress;
import com.kbi.etl.domain.model.RunState;
import com.kbi.etl.domain.model.RunTrigger;
import com.kbi.etl.domain.model.Source;
import com.kbi.etl.domain.model.SourceDefinition;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceSchema;
import com.kbi.etl.domain.model.SourceType;
import com.kbi.etl.domain.model.TableName;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import tools.jackson.databind.json.JsonMapper;

/**
 * The transforms with a lake in memory, the contract and the reviewed files of the service, and
 * sources that the test makes up.
 */
public final class Lakehouse {

  public static final DatasetName ORDERS = new DatasetName("orders");

  /** How often the steps of the next runs were tried before. */
  public int failedAttempts;

  private static final String TOPIC = "topic-of-the-test";

  public final MutableClock clock;
  public final MemoryLake lake;
  public final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  public final DeltaTables tables;
  public final TransformEngine engine;
  public final LakehousePorts ports;
  public final LoadPorts inputs;
  public final MemoryQuality quality = new MemoryQuality();

  private final JsonMapper json = JsonMapper.builder().build();
  private final JacksonExtractionDocuments documents = new JacksonExtractionDocuments(json);
  private final MemorySources sources;
  private final MemorySchemas schemas;
  private final Path folder;
  private final LocalDate started;
  private final TopicContract contract;
  private final Map<DatasetName, Long> offsets = new HashMap<>();
  private final EventArchiver archiver;
  private final TransformRunner runner;

  /** Uses the folder for copies of files. */
  public Lakehouse(Path folder, LakeDataset... own) throws IOException {
    this(folder, new MutableClock(), new MemorySources(), new MemorySchemas(), null, false, own);
  }

  private Lakehouse(
      Path folder,
      MutableClock clock,
      MemorySources sources,
      MemorySchemas schemas,
      @Nullable MemoryLake existing,
      boolean isBlocking,
      LakeDataset... own)
      throws IOException {
    this.folder = folder;
    this.clock = clock;
    this.started = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
    this.sources = sources;
    this.schemas = schemas;
    this.lake = existing == null ? new MemoryLake(clock) : existing;
    this.tables = new DeltaTables(lake, json, clock, folder);
    this.engine = new DuckDbEngine(lake, folder, "256MB");
    List<LakeDataset> design =
        own.length > 0
            ? List.of(own)
            : new YamlLakeDesign(
                    List.of(
                        new PathMatchingResourcePatternResolver()
                            .getResources("classpath:lakehouse/*.yaml")),
                    json)
                .datasets();
    this.ports =
        new LakehousePorts(
            lake,
            tables,
            () -> design,
            new DuckDbBronzeFiles(folder, "256MB"),
            new MicrometerLakehouseMetrics(meters, List.of()),
            quality);
    this.contract = new AsyncApiTopics(new ClassPathResource("contract/asyncapi.yaml"), json);
    this.archiver =
        new EventArchiver(
            ports, contract, new JacksonEventFormats(), new JsonSchemaChecks(), clock);
    this.inputs = new LoadPorts(sources, schemas, documents, new JsonSchemaColumns(json));
    this.runner =
        new TransformRunner(
            ports,
            inputs,
            contract,
            dataset -> engine,
            new TransformRunner.Settings(3, Duration.ofDays(8), isBlocking, clock));
  }

  /** The same with rules that keep data from readers. */
  public static Lakehouse blocking(Path folder, LakeDataset... own) throws IOException {
    return new Lakehouse(
        folder, new MutableClock(), new MemorySources(), new MemorySchemas(), null, true, own);
  }

  /** The same lake and sources with another reviewed file. */
  public Lakehouse with(LakeDataset changed) throws IOException {
    return new Lakehouse(folder, clock, sources, schemas, lake, false, changed);
  }

  /** An operator. */
  public static Caller operator() {
    return new Caller("operator", Set.of(Role.OPERATOR, Role.READER));
  }

  /** An audit trail that nobody reads. */
  public static AuditPorts audit() {
    return audit(Clock.systemUTC());
  }

  /** The same with the clock. */
  public static AuditPorts audit(Clock clock) {
    return new AuditPorts(new NoAudit(), event -> {}, () -> "", clock);
  }

  /** Archives an event as if it was the next one of its topic. */
  public void send(String dataset, String source, String body) {
    sendAt(dataset, source, clock.instant(), body);
  }

  /** Archives an event that was received at the time. */
  public void sendAt(String dataset, String source, Instant receivedAt, String... bodies) {
    DatasetName name = new DatasetName(dataset);
    List<RawMessage> messages = new ArrayList<>();
    for (String body : bodies) {
      long offset = offsets.merge(name, 1L, Long::sum) - 1;
      messages.add(
          new RawMessage(
              new ReceivedEvent(name, 0, offset, "key", body, source, null, receivedAt), body));
    }
    archive(name, messages);
  }

  /** Archives the messages. */
  public void archive(DatasetName dataset, List<RawMessage> messages) {
    archiver.archive(dataset, TOPIC, messages);
  }

  /** The offset that the lake expects next. */
  public long next(String dataset) {
    return Objects.requireNonNull(archiver.next(new DatasetName(dataset), TOPIC, Set.of(0)).get(0));
  }

  /** Gives a source the schema with the version. */
  public void schema(String source, String dataset, int version, String schema) {
    SourceName name = new SourceName(source);
    sources.put(
        new Source(
            name,
            1,
            new SourceDefinition(
                SourceType.REST_API,
                URI.create("https://api.example.com/v1/records"),
                new DatasetName(dataset),
                null,
                "data-team@example.com",
                null,
                Classification.INTERNAL,
                null,
                Map.of(),
                true),
            clock.instant(),
            "test"));
    schemas.put(new SourceSchema(name, version, schema, clock.instant(), "test"));
  }

  /**
   * Stores the files of a run as the extractor does, and returns the manifest without storing it.
   */
  public ExtractionManifest extracted(
      String source, String dataset, int schemaVersion, String... records) {
    UUID run = UUID.randomUUID();
    ByteArrayOutputStream compressed = new ByteArrayOutputStream();
    try (GZIPOutputStream out = new GZIPOutputStream(compressed)) {
      out.write((String.join("\n", records) + "\n").getBytes(StandardCharsets.UTF_8));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    String name = "part-00001.jsonl.gz";
    LakeObject part = lake.put(folder(source, run) + name, compressed.toByteArray());
    return new ExtractionManifest(
        source,
        1,
        schemaVersion,
        dataset,
        Classification.INTERNAL,
        run,
        clock.instant(),
        RunTrigger.OPERATOR,
        null,
        null,
        records.length,
        0,
        List.of(new LakePart(name, records.length, part.bytes(), part.sha256())),
        List.of());
  }

  /** Where the files of a run are. */
  public String folder(String source, UUID run) {
    return "raw/source=" + source + "/dt=" + started + "/run_id=" + run + "/";
  }

  /** Stores the manifest, which completes the run. */
  public void complete(ExtractionManifest manifest) {
    lake.put(
        folder(manifest.source(), manifest.runId()) + "_manifest.json",
        documents.write(manifest).getBytes(StandardCharsets.UTF_8));
  }

  /** Runs the job of the dataset to its end. */
  public void transform(String dataset) {
    transform(dataset, null);
  }

  /** Runs the job of the dataset for what was received on the days. */
  public void transform(String dataset, @Nullable DateRange range) {
    JobDefinition job =
        new JobDefinition(
            new JobName("transform-" + dataset),
            1,
            JobKind.TRANSFORM,
            null,
            List.of(),
            Map.of("dataset", dataset),
            true);
    Run run =
        new Run(
            UUID.randomUUID(),
            job.name(),
            1,
            range == null ? RunTrigger.OPERATOR : RunTrigger.BACKFILL,
            range,
            RunState.RUNNING,
            new RunProgress(0, null, failedAttempts, null),
            null,
            clock.instant(),
            clock.instant(),
            null);
    int step = 1;
    StepResult result = runner.run(new StepContext(job, run, step, null));
    while (!result.last()) {
      run = run.with(run.progress().committed(result.checkpoint()));
      step++;
      result = runner.run(new StepContext(job, run, step, null));
    }
  }

  /** The rows of the latest version of a table, which the query calls {@code t}. */
  public List<List<String>> rows(TableName table, String sql) {
    return rows(ports.tables().find(table).orElseThrow(), sql);
  }

  /** The rows of a version of a table, which the query calls {@code t}. */
  public List<List<String>> rows(TableSnapshot table, String sql) {
    EngineResult result =
        engine.run(
            new EngineJob(
                List.of(
                    new EngineJob.Table(
                        "t", table.columns(), table.files().stream().map(DataFile::path).toList())),
                List.of(),
                List.of(new EngineJob.Query("rows", sql)),
                "select 1 as nothing where false",
                "nothing"));
    return Objects.requireNonNull(result.lists().get("rows"));
  }

  /** The value of a counter of the dataset. */
  public double counted(String name, String dataset) {
    return meters.counter("kbi.etl.lakehouse." + name, "dataset.name", dataset).count();
  }
}
