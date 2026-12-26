package com.kbi.etl.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.etl.domain.exception.ConflictException;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The state machine of PRD-016, transition by transition. */
class RunStateTest {

  private static final Map<RunState, Map<RunEvent, RunState>> ALLOWED =
      Map.of(
          RunState.QUEUED,
              Map.of(RunEvent.START, RunState.RUNNING, RunEvent.STOP, RunState.STOPPED),
          RunState.RUNNING,
              Map.of(
                  RunEvent.WORKER_LOST, RunState.QUEUED,
                  RunEvent.COMPLETE, RunState.COMPLETED,
                  RunEvent.ATTEMPTS_EXHAUSTED, RunState.FAILED,
                  RunEvent.STOP, RunState.STOPPED),
          RunState.FAILED,
              Map.of(RunEvent.RESTART, RunState.QUEUED, RunEvent.ABANDON, RunState.STOPPED),
          RunState.COMPLETED, Map.of(),
          RunState.STOPPED, Map.of());

  @ParameterizedTest
  @EnumSource(RunState.class)
  @DisplayName("FR-003: only the declared transitions exist")
  void allowsOnlyDeclaredTransitions(RunState state) {
    Map<RunEvent, RunState> allowed = Objects.requireNonNull(ALLOWED.get(state));
    for (RunEvent event : RunEvent.values()) {
      RunState next = allowed.get(event);
      if (next == null) {
        assertThatThrownBy(() -> state.on(event))
            .as("%s on %s", state, event)
            .isInstanceOfSatisfying(
                ConflictException.class, e -> assertThat(e.code()).isEqualTo("INVALID_TRANSITION"));
      } else {
        assertThat(state.on(event)).as("%s on %s", state, event).isEqualTo(next);
      }
    }
  }
}
