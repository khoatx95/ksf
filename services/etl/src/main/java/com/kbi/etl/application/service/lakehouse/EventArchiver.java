package com.kbi.etl.application.service.lakehouse;

import com.kbi.etl.application.model.command.RawMessage;
import com.kbi.etl.application.model.command.ReceivedEvent;
import com.kbi.etl.application.model.command.TableChange;
import com.kbi.etl.application.model.result.BronzeRecord;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.EventDataset;
import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.application.model.result.RowChange;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.port.in.ArchiveEventsUseCase;
import com.kbi.etl.application.port.out.EventFormats;
import com.kbi.etl.application.port.out.EventFormats.EventDocument;
import com.kbi.etl.application.port.out.RecordChecks;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.application.service.events.EventRules;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.domain.exception.InvalidEventException;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.LakeDataset;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.TableName;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Writes raw events to the lake (PRD-021 FR-001). The table itself holds how far each partition of
 * the topic was read, in the same version as the events, so each event is there once.
 */
public final class EventArchiver implements ArchiveEventsUseCase {

  /** The source of an event that does not name one. */
  private static final String UNKNOWN = "unknown";

  private final LakehousePorts ports;
  private final BronzeTable bronze;
  private final Map<DatasetName, EventRules> rules;
  private final Clock clock;

  private record Place(String source, LocalDate day) {}

  /** Keeps the events of all datasets of the contract. */
  public EventArchiver(
      LakehousePorts ports,
      TopicContract contract,
      EventFormats formats,
      RecordChecks checks,
      Clock clock) {
    this.ports = ports;
    this.bronze = new BronzeTable(ports);
    this.rules =
        contract.datasets().stream()
            .collect(
                Collectors.toMap(
                    EventDataset::name, dataset -> new EventRules(dataset, formats, checks)));
    this.clock = clock;
  }

  @Override
  public List<DatasetName> datasets() {
    return List.copyOf(rules.keySet());
  }

  @Override
  public Map<Integer, Long> next(DatasetName dataset, String topicId, Set<Integer> partitions) {
    Optional<TableSnapshot> table = ports.tables().find(LakeDataset.bronze(dataset));
    return partitions.stream()
        .collect(
            Collectors.toMap(partition -> partition, partition -> next(table, topicId, partition)));
  }

  private static long next(Optional<TableSnapshot> table, String topicId, int partition) {
    return table
        .map(at -> at.positions().getOrDefault(position(topicId, partition), 0L))
        .orElse(0L);
  }

  /** A topic that was made anew has another ID, and its offsets start again. */
  private static String position(String topicId, int partition) {
    return "topic/" + topicId + "/" + partition;
  }

  @Override
  public void archive(DatasetName dataset, String topicId, List<RawMessage> messages) {
    TableName table = LakeDataset.bronze(dataset);
    // The files are written once, also when another writer is faster and the change starts over.
    Map<List<RawMessage>, List<DataFile>> written = new HashMap<>();
    bronze.append(
        table,
        current -> {
          List<RawMessage> missing =
              messages.stream()
                  .filter(message ->
                      message.event().offset()
                          >= next(current, topicId, message.event().partition()))
                  .toList();
          if (missing.isEmpty()) {
            return Optional.empty();
          }
          return Optional.of(
              new TableChange(
                  "STREAM",
                  ports.files().columns(),
                  current.map(TableSnapshot::properties).orElse(Map.of()),
                  written.computeIfAbsent(missing, events -> store(table, dataset, events)),
                  List.of(),
                  positions(topicId, missing)));
        });
    messages.stream()
        .map(message -> message.event().receivedAt())
        .min(Comparator.naturalOrder())
        .ifPresent(oldest ->
            ports
                .metrics()
                .archived(dataset, messages.size(), Duration.between(oldest, clock.instant())));
  }

  private static Map<String, Long> positions(String topicId, List<RawMessage> messages) {
    return messages.stream()
        .collect(
            Collectors.toMap(
                message -> position(topicId, message.event().partition()),
                message -> message.event().offset() + 1,
                Math::max));
  }

  private List<DataFile> store(TableName table, DatasetName dataset, List<RawMessage> messages) {
    EventRules rule = Objects.requireNonNull(rules.get(dataset));
    Map<Place, List<BronzeRecord>> places = new LinkedHashMap<>();
    for (RawMessage message : messages) {
      ReceivedEvent event = message.event();
      String source = event.source();
      places
          .computeIfAbsent(
              new Place(
                  source != null && SourceName.isValid(source) ? source : UNKNOWN,
                  LocalDate.ofInstant(event.receivedAt(), ZoneOffset.UTC)),
              place -> new ArrayList<>())
          .add(record(message, rule));
    }
    return places.entrySet().stream()
        .map(place ->
            bronze.store(
                table,
                place.getKey().source(),
                place.getKey().day(),
                UUID.randomUUID().toString(),
                place.getValue()))
        .toList();
  }

  private static BronzeRecord record(RawMessage message, EventRules rule) {
    ReceivedEvent event = message.event();
    RowChange change = null;
    String document = null;
    String violation = null;
    try {
      EventDocument read = rule.read(event.key(), event.body());
      change = read.change().orElse(null);
      String data = read.data();
      document = data.equals(message.content()) ? null : data;
    } catch (InvalidEventException e) {
      violation = e.code();
    }
    return new BronzeRecord(
        EventTopic.raw(rule.dataset().name()) + "/" + event.partition(),
        event.offset(),
        event.id(),
        event.receivedAt(),
        change == null ? null : change.operation(),
        change == null ? null : change.changedAt(),
        message.content(),
        document,
        violation);
  }
}
