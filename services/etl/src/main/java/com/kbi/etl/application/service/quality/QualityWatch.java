package com.kbi.etl.application.service.quality;

import com.kbi.etl.application.model.result.EventDataset;
import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.application.model.result.ExtractionManifest;
import com.kbi.etl.application.model.result.QualityCondition;
import com.kbi.etl.application.model.result.QualityFinding;
import com.kbi.etl.application.port.in.WatchQualityUseCase;
import com.kbi.etl.application.service.ports.WatchPorts;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.JobDefinition;
import com.kbi.etl.domain.model.JobName;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunState;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Finds what is wrong with data, for alerts to its owners (PRD-023 FR-003). */
public final class QualityWatch implements WatchQualityUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(QualityWatch.class);
  private static final Duration LETTERS = Duration.ofHours(1);
  private static final int PAGE = 100;

  /** A run whose files may have expired is not looked for. */
  private static final Duration MANIFESTS = Duration.ofDays(29);

  /** The consumers of events and how long an event may wait for them. */
  private static final List<Reader> READERS =
      List.of(
          new Reader("etl-stream", EventTopic::raw, Duration.ofMinutes(2)),
          // It writes a file every few minutes.
          new Reader("etl-lakehouse", EventTopic::raw, Duration.ofMinutes(5)),
          new Reader("etl-warehouse", EventTopic::clean, Duration.ofMinutes(2)));

  private record Reader(String group, Function<DatasetName, String> topic, Duration patience) {}

  private final WatchPorts ports;
  private final Clock clock;
  private final Subjects subjects;

  /** Watches with the clock. */
  public QualityWatch(WatchPorts ports, Clock clock) {
    this.ports = ports;
    this.clock = clock;
    this.subjects = new Subjects(ports.design(), ports.sources());
  }

  @Override
  public void check() {
    guarded(QualityCondition.RULES_FAILED, this::rules);
    guarded(QualityCondition.EVENTS_OVERDUE, this::events);
    guarded(QualityCondition.DEAD_LETTERS, this::letters);
    List<Run> finished = new ArrayList<>();
    guarded(QualityCondition.JOBS_FAILED, () -> jobs(finished));
    guarded(QualityCondition.MANIFESTS_MISSING, () -> manifests(finished));
  }

  /** What cannot be asked keeps its last state, and the other conditions are still looked at. */
  private void guarded(QualityCondition condition, Supplier<List<QualityFinding>> findings) {
    try {
      ports.metrics().show(condition, findings.get());
    } catch (RuntimeException e) {
      LOG.atWarn()
          .addKeyValue("quality.condition", condition.name())
          .log("the state of the data is not known: {}", e.getMessage());
    }
  }

  private List<QualityFinding> rules() {
    Instant now = clock.instant();
    return ports.quality().list().stream()
        .map(result ->
            subjects
                .dataset(result.dataset().value())
                .finding(
                    Map.of(
                        "rule.name",
                        result.rule(),
                        "rule.severity",
                        result.severity().name().toLowerCase(Locale.ROOT)),
                    result.isMetAt(now) ? 0 : 1))
        .toList();
  }

  private List<QualityFinding> events() {
    List<QualityFinding> findings = new ArrayList<>();
    for (Reader reader : READERS) {
      Map<String, DatasetName> topics = topics(reader.topic());
      ports
          .backlog()
          .waiting(reader.group(), topics.keySet(), clock.instant().minus(reader.patience()))
          .forEach((topic, events) ->
              findings.add(
                  subjects
                      .dataset(Objects.requireNonNull(topics.get(topic)).value())
                      .finding(Map.of("consumer.name", reader.group()), events)));
    }
    return findings;
  }

  private Map<String, DatasetName> topics(Function<DatasetName, String> topic) {
    return ports.contract().datasets().stream()
        .map(EventDataset::name)
        .collect(Collectors.toMap(topic, name -> name));
  }

  private List<QualityFinding> letters() {
    Map<String, DatasetName> topics = topics(EventTopic::dead);
    return ports
        .backlog()
        .since(topics.keySet(), clock.instant().minus(LETTERS))
        .entrySet()
        .stream()
        .map(letters ->
            subjects
                .dataset(Objects.requireNonNull(topics.get(letters.getKey())).value())
                .finding(Map.of(), letters.getValue()))
        .toList();
  }

  private List<QualityFinding> jobs(List<Run> finished) {
    finished.addAll(ports.runs().latestFinished());
    Map<JobName, JobDefinition> jobs = new HashMap<>();
    String after = null;
    List<JobDefinition> page;
    do {
      page = ports.jobs().list(PAGE, after);
      for (JobDefinition job : page) {
        jobs.put(job.name(), job);
        after = job.name().value();
      }
    } while (page.size() == PAGE);
    finished.removeIf(run -> !jobs.containsKey(run.job()));
    return finished.stream()
        .map(run -> {
          JobDefinition job = Objects.requireNonNull(jobs.get(run.job()));
          return subjects
              .job(job)
              .finding(
                  Map.of("job.name", run.job().value()),
                  job.enabled() && run.state() == RunState.FAILED ? 1 : 0);
        })
        .toList();
  }

  private List<QualityFinding> manifests(List<Run> finished) {
    Instant oldest = clock.instant().minus(MANIFESTS);
    return finished.stream()
        .filter(run -> run.state() == RunState.COMPLETED && run.createdAt().isAfter(oldest))
        .flatMap(run ->
            run.job().source().flatMap(ports.sources()::find).stream()
                .map(source -> {
                  String key = ExtractionManifest.key(source.name(), run);
                  return Subjects.source(source)
                      .finding(
                          Map.of("source.name", source.name().value()),
                          ports.lake().list(key).isEmpty() ? 1 : 0);
                }))
        .toList();
  }
}
