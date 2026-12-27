package com.kbi.etl.application.service.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.etl.adapter.out.contract.AsyncApiTopics;
import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.result.LiveView;
import com.kbi.etl.domain.exception.OperationNotPermittedException;
import com.kbi.etl.domain.exception.ResourceNotFoundException;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

@DisplayName("PRD-026 FR-003: the counts of a live board")
class LiveBoardsTest {

  private static final DatasetName ORDERS = new DatasetName("orders");
  private static final Caller READER = new Caller("ann", Set.of(Role.READER));

  private Instant now = Instant.parse("2026-06-01T12:00:30Z");

  private final LiveBoards boards =
      new LiveBoards(
          new AsyncApiTopics(new ClassPathResource("contract/asyncapi.yaml"), new JsonMapper()),
          new Clock() {
            @Override
            public Instant instant() {
              return now;
            }

            @Override
            public ZoneId getZone() {
              return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
              return this;
            }
          });

  private long total() {
    return boards.read(READER, "orders").minutes().stream().mapToLong(LiveView.Count::events).sum();
  }

  @Test
  @DisplayName("A board shows 60 minutes and forgets what is older, with the age of the newest")
  void countsMinutes() {
    assertThat(boards.read(READER, "orders").latestEventAt()).isNull();

    boards.count(ORDERS, now.minusSeconds(61 * 60));
    boards.count(ORDERS, now.minusSeconds(59 * 60));
    boards.count(ORDERS, now.minusSeconds(5));
    boards.count(ORDERS, now.minusSeconds(9));

    LiveView view = boards.read(READER, "orders");
    assertThat(view.minutes()).hasSize(LiveBoards.MINUTES);
    assertThat(view.minutes().getFirst())
        .isEqualTo(new LiveView.Count(Instant.parse("2026-06-01T11:01:00Z"), 1));
    assertThat(view.minutes().getLast())
        .isEqualTo(new LiveView.Count(Instant.parse("2026-06-01T12:00:00Z"), 2));
    assertThat(view.latestEventAt()).isEqualTo(now.minusSeconds(5));

    now = now.plusSeconds(60);
    assertThat(total()).isEqualTo(2);
    now = now.plusSeconds(3600);
    assertThat(total()).isZero();
    assertThat(boards.read(READER, "orders").latestEventAt()).isNull();
  }

  @Test
  @DisplayName("Only readers see a board, and only of a dataset that has events")
  void asksForRole() {
    assertThatExceptionOfType(ResourceNotFoundException.class)
        .isThrownBy(() -> boards.read(READER, "no-such-one"));
    assertThatThrownBy(() -> boards.read(new Caller("ann", Set.of()), "orders"))
        .isInstanceOf(OperationNotPermittedException.class);
  }
}
