package com.kbi.etl.application.service.deletion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.etl.adapter.out.contract.AsyncApiTopics;
import com.kbi.etl.application.model.command.ErasureTask;
import com.kbi.etl.application.port.out.TopicCleaner;
import com.kbi.etl.domain.model.DataCare;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.ErasureRequest;
import com.kbi.etl.domain.model.LakeDataset;
import com.kbi.etl.domain.model.Person;
import com.kbi.etl.support.DataCares;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

@DisplayName("PRD-023: the retention of topics")
class TopicKeeperTest {

  private static final Instant NOW = Instant.parse("2026-12-26T00:00:00Z");

  private final Map<String, Instant> expired = new HashMap<>();
  private final Set<String> dropped = new HashSet<>();
  private Set<String> older = Set.of();

  private final TopicCleaner cleaner =
      new TopicCleaner() {
        @Override
        public long expire(String topic, Instant before, boolean isDeleting) {
          expired.put(topic, before);
          return 1;
        }

        @Override
        public boolean hasOlder(Collection<String> topics, Instant time) {
          return topics.stream().anyMatch(older::contains);
        }

        @Override
        public void drop(String topic) {
          dropped.add(topic);
        }
      };

  private static LakeDataset dataset(
      String name, Map<String, String> persons, @Nullable LocalDate retiredOn) {
    return new LakeDataset(
        new DatasetName(name),
        "owner",
        "Of the test.",
        List.of("id"),
        null,
        Map.of(),
        Set.of(),
        List.of(),
        new DataCare(DataCares.rules("id"), persons, retiredOn));
  }

  private TopicKeeper keeper(LakeDataset... datasets) {
    return new TopicKeeper(
        cleaner,
        new AsyncApiTopics(
            new ClassPathResource("contract/asyncapi.yaml"), JsonMapper.builder().build()),
        () -> List.of(datasets));
  }

  @Test
  @DisplayName("NFR-004: events are deleted after the retention that the contract gives a topic")
  void expiresByContract() {
    keeper().expire(NOW, true);

    assertThat(expired)
        .containsEntry("etl.raw-orders.v1", NOW.minus(Duration.ofDays(3)))
        .containsEntry("etl.clean-orders.v1", NOW.minus(Duration.ofDays(3)))
        .containsEntry("etl.raw-orders.v1.dlt", NOW.minus(Duration.ofDays(7)));
  }

  @Test
  @DisplayName("FR-006: the topics of a retired dataset are emptied")
  void emptiesRetiredTopics() {
    keeper(dataset("orders", Map.of(), LocalDate.of(2026, 12, 26))).expire(NOW, true);

    assertThat(expired)
        .containsEntry("etl.raw-orders.v1", NOW)
        .containsEntry("etl.clean-orders.v1", NOW);
  }

  @Test
  @DisplayName("FR-007: a person is gone when every event from before the request is")
  void waitsForRetention() {
    TopicKeeper keeper = keeper(dataset("orders", Map.of("customer", "id"), null));
    ErasureTask task =
        new ErasureTask(
            new ErasureRequest(UUID.randomUUID(), "customer", NOW, "admin", null, List.of()),
            new Person("customer", "7"),
            NOW);

    older = Set.of("etl.raw-orders.v1.dlt");
    assertThat(keeper.erase(task, true).isClean()).isFalse();
    older = Set.of("etl.raw-devices.v1.dlt");
    assertThat(keeper.erase(task, true).isClean()).isTrue();
  }

  @Test
  @DisplayName("FR-007: persons may not be in a topic that keeps its latest events for ever")
  void refusesPersonsInCompactedTopics() {
    LakeDataset devices = dataset("devices", Map.of("customer", "id"), null);

    assertThatThrownBy(() -> keeper(devices)).isInstanceOf(IllegalStateException.class);
  }
}
