package com.kbi.etl.application.service.live;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.result.EventDataset;
import com.kbi.etl.application.model.result.LiveView;
import com.kbi.etl.application.port.in.CountLiveEventsUseCase;
import com.kbi.etl.application.port.in.ReadLiveBoardUseCase;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.domain.exception.ResourceNotFoundException;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Counts the events of the last hour in memory; a new start reads them from Kafka again. */
public final class LiveBoards implements CountLiveEventsUseCase, ReadLiveBoardUseCase {

  /** How many minutes a board shows, with the one that is not over yet. */
  public static final int MINUTES = 60;

  private final Map<DatasetName, Board> boards;
  private final Clock clock;

  /** What is known of a dataset; guarded by itself. */
  private static final class Board {
    private final NavigableMap<Instant, Long> minutes = new TreeMap<>();
    private Instant latest = Instant.MIN;
  }

  /** Counts for the datasets of the contract. */
  public LiveBoards(TopicContract contract, Clock clock) {
    this.boards =
        contract.datasets().stream()
            .collect(Collectors.toMap(EventDataset::name, dataset -> new Board()));
    this.clock = clock;
  }

  @Override
  public Set<DatasetName> datasets() {
    return boards.keySet();
  }

  @Override
  public void count(DatasetName dataset, Instant receivedAt) {
    Board board = Objects.requireNonNull(boards.get(dataset));
    synchronized (board) {
      board.minutes.merge(receivedAt.truncatedTo(ChronoUnit.MINUTES), 1L, Long::sum);
      board.minutes.headMap(first(clock.instant())).clear();
      if (receivedAt.isAfter(board.latest)) {
        board.latest = receivedAt;
      }
    }
  }

  private static Instant first(Instant now) {
    return now.truncatedTo(ChronoUnit.MINUTES).minus(MINUTES - 1L, ChronoUnit.MINUTES);
  }

  @Override
  public List<String> boards() {
    return boards.keySet().stream().map(DatasetName::value).sorted().toList();
  }

  @Override
  public LiveView read(Caller caller, String dataset) {
    caller.require(Role.READER);
    Map.Entry<DatasetName, Board> found =
        boards.entrySet().stream()
            .filter(entry -> entry.getKey().value().equals(dataset))
            .findFirst()
            .orElseThrow(() -> new ResourceNotFoundException("Live board"));
    Board board = found.getValue();
    Instant now = clock.instant();
    Instant first = first(now);
    synchronized (board) {
      return new LiveView(
          found.getKey(),
          now,
          board.latest.isBefore(first) ? null : board.latest,
          IntStream.range(0, MINUTES)
              .mapToObj(minute -> first.plus(minute, ChronoUnit.MINUTES))
              .map(minute -> new LiveView.Count(minute, board.minutes.getOrDefault(minute, 0L)))
              .toList());
    }
  }
}
