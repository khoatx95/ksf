package com.kbi.etl.application.service.deletion;

import com.kbi.etl.application.model.command.ErasureTask;
import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.application.port.out.LakeDesign;
import com.kbi.etl.application.port.out.TopicCleaner;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.application.service.deletion.StoreKeeper.Erased;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.LakeDataset;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Watches over the events in Kafka. */
public final class TopicKeeper implements StoreKeeper {

  private static final String RETENTION = "retention.ms";

  private final TopicCleaner cleaner;
  private final TopicContract contract;
  private final LakeDesign design;

  /** Refuses persons in a topic that keeps its latest events for ever. */
  public TopicKeeper(TopicCleaner cleaner, TopicContract contract, LakeDesign design) {
    this.cleaner = cleaner;
    this.contract = contract;
    this.design = design;
    Set<String> endless =
        contract.topics().stream()
            .filter(topic -> !expires(topic))
            .map(EventTopic::name)
            .collect(Collectors.toSet());
    for (LakeDataset dataset : design.datasets()) {
      if (!dataset.care().persons().isEmpty()
          && topics(dataset.name()).anyMatch(endless::contains)) {
        throw new IllegalStateException(
            "The dataset " + dataset.name().value() + " has persons in a topic without retention");
      }
    }
  }

  private static boolean expires(EventTopic topic) {
    return topic.settings().containsKey(RETENTION)
        && !topic.settings().getOrDefault("cleanup.policy", "delete").contains("compact");
  }

  private static Stream<String> topics(DatasetName dataset) {
    return Stream.of(EventTopic.raw(dataset), EventTopic.clean(dataset), EventTopic.dead(dataset));
  }

  @Override
  public String store() {
    return "event-topics";
  }

  /** Kafka deletes whole segments, which can keep an event for days more. */
  @Override
  public long expire(Instant now, boolean isDeleting) {
    Set<String> retired =
        design.datasets().stream()
            .filter(dataset -> dataset.care().isRetired(LocalDate.ofInstant(now, ZoneOffset.UTC)))
            .flatMap(dataset -> topics(dataset.name()))
            .collect(Collectors.toSet());
    long records = 0;
    for (EventTopic topic : contract.topics()) {
      boolean isRetired = retired.contains(topic.name());
      if (expires(topic)) {
        Duration kept =
            isRetired
                ? Duration.ZERO
                : Duration.ofMillis(
                    Long.parseLong(Objects.requireNonNull(topic.settings().get(RETENTION))));
        records += cleaner.expire(topic.name(), now.minus(kept), isDeleting);
      } else if (isRetired && isDeleting) {
        cleaner.drop(topic.name());
      }
    }
    return records;
  }

  /** An event cannot be taken out of a topic, but it is gone after its retention. */
  @Override
  public Erased erase(ErasureTask task, boolean isDeleting) {
    List<String> topics =
        design.datasets().stream()
            .filter(dataset -> dataset.care().persons().containsKey(task.person().kind()))
            .flatMap(dataset -> topics(dataset.name()))
            .toList();
    return new Erased(0, !cleaner.hasOlder(topics, task.request().requestedAt()));
  }
}
