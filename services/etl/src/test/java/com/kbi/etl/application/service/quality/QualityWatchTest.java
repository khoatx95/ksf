package com.kbi.etl.application.service.quality;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.etl.adapter.out.contract.AsyncApiTopics;
import com.kbi.etl.adapter.out.metrics.MicrometerQualityMetrics;
import com.kbi.etl.application.model.result.ExtractionManifest;
import com.kbi.etl.application.model.result.RuleResult;
import com.kbi.etl.application.port.out.EventBacklog;
import com.kbi.etl.application.service.ports.WatchPorts;
import com.kbi.etl.domain.exception.EventsUnavailableException;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.JobDefinition;
import com.kbi.etl.domain.model.JobKind;
import com.kbi.etl.domain.model.JobName;
import com.kbi.etl.domain.model.QualityRule.Severity;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunState;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.support.Lakehouse;
import com.kbi.etl.support.MemoryRuns;
import com.kbi.etl.support.MutableClock;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

@DisplayName("PRD-023: what is wrong with the data is shown to its owner")
class QualityWatchTest {

  private static final DatasetName ORDERS = new DatasetName("orders");

  private final MutableClock clock = new MutableClock();
  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final MemoryRuns runs = new MemoryRuns();
  private final Map<String, Long> waiting = new HashMap<>();
  private final List<String> asked = new ArrayList<>();
  private boolean isKafkaDown;

  @TempDir Path folder;

  private Lakehouse lakehouse;
  private QualityWatch watch;

  @BeforeEach
  void open() throws IOException {
    lakehouse = new Lakehouse(folder);
    EventBacklog backlog =
        new EventBacklog() {
          @Override
          public Map<String, Long> waiting(
              String group, Collection<String> topics, Instant before) {
            if (isKafkaDown) {
              throw new EventsUnavailableException("down", null);
            }
            asked.add(group);
            return group.equals("etl-stream") ? waiting : Map.of();
          }

          @Override
          public Map<String, Long> since(Collection<String> topics, Instant time) {
            return Map.of("etl.raw-orders.v1.dlt", 11L);
          }
        };
    watch =
        new QualityWatch(
            new WatchPorts(
                lakehouse.ports.design(),
                lakehouse.quality,
                runs,
                runs,
                lakehouse.inputs.sources(),
                lakehouse.lake,
                new AsyncApiTopics(
                    new ClassPathResource("contract/asyncapi.yaml"), JsonMapper.builder().build()),
                backlog,
                new MicrometerQualityMetrics(meters)),
            clock);
  }

  private double shown(String name, String... tags) {
    return meters
        .get("kbi.etl.quality." + name)
        .tags("dataset.name", "orders", "owner.name", "@khoatx95")
        .tags(tags)
        .gauge()
        .value();
  }

  @Test
  @DisplayName("FR-003: a rule that is broken is shown with its dataset, owner and severity")
  void showsRules() {
    long now = clock.instant().getEpochSecond();
    lakehouse.quality.record(
        List.of(
            new RuleResult(ORDERS, "rows", Severity.BLOCKING, false, 0, 1, clock.instant()),
            new RuleResult(ORDERS, "fresh", Severity.WARNING, true, now, 3600, clock.instant())));
    watch.check();
    assertThat(shown("rules-failed", "rule.name", "rows", "rule.severity", "blocking"))
        .isEqualTo(1);
    assertThat(shown("rules-failed", "rule.name", "fresh")).isZero();

    // Nobody checks again, and the data becomes too old.
    clock.advance(Duration.ofHours(2));
    lakehouse.quality.record(
        List.of(new RuleResult(ORDERS, "rows", Severity.BLOCKING, true, 1, 1, clock.instant())));
    watch.check();
    assertThat(shown("rules-failed", "rule.name", "rows")).isZero();
    assertThat(shown("rules-failed", "rule.name", "fresh")).isEqualTo(1);
  }

  @Test
  @DisplayName("FR-003: waiting events and dead letters are shown; without Kafka the rest is")
  void showsEvents() {
    waiting.put("etl.raw-orders.v1", 5L);
    watch.check();
    assertThat(asked).containsExactly("etl-stream", "etl-lakehouse", "etl-warehouse");
    assertThat(shown("events-overdue", "consumer.name", "etl-stream")).isEqualTo(5);
    assertThat(shown("dead-letters")).isEqualTo(11);

    isKafkaDown = true;
    lakehouse.quality.record(
        List.of(new RuleResult(ORDERS, "rows", Severity.BLOCKING, false, 0, 1, clock.instant())));
    watch.check();
    assertThat(shown("events-overdue", "consumer.name", "etl-stream")).isEqualTo(5);
    assertThat(shown("rules-failed", "rule.name", "rows")).isEqualTo(1);
  }

  private static JobDefinition job(String name, JobKind kind, boolean enabled) {
    return new JobDefinition(
        new JobName(name), 1, kind, null, List.of(), Map.of("dataset", "orders"), enabled);
  }

  @Test
  @DisplayName("FR-003: a job whose last run failed is shown until a run succeeds or it is off")
  void showsFailedJobs() {
    runs.ended(job("transform-orders", JobKind.TRANSFORM, true), RunState.FAILED, clock.instant());
    watch.check();
    assertThat(shown("jobs-failed", "job.name", "transform-orders")).isEqualTo(1);

    runs.ended(job("transform-orders", JobKind.TRANSFORM, false), RunState.FAILED, clock.instant());
    watch.check();
    assertThat(shown("jobs-failed", "job.name", "transform-orders")).isZero();
  }

  @Test
  @DisplayName("FR-003: a run of a source that ended without its manifest is shown")
  void showsMissingManifest() {
    lakehouse.schema("shop", "orders", 1, "{}");
    JobDefinition job = job("extract-shop", JobKind.EXTRACT, true);
    Run run = runs.ended(job, RunState.COMPLETED, clock.instant());
    watch.check();
    assertThat(missing()).isEqualTo(1);

    lakehouse.lake.put(ExtractionManifest.key(new SourceName("shop"), run), new byte[1]);
    watch.check();
    assertThat(missing()).isZero();
  }

  private double missing() {
    return meters
        .get("kbi.etl.quality.manifests-missing")
        .tags(
            "source.name", "shop", "dataset.name", "orders", "owner.name", "data-team@example.com")
        .gauge()
        .value();
  }
}
