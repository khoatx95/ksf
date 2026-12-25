package com.kbi.factory.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.factory.domain.exception.InvalidRunTransitionException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The state machine is exactly the one PRD-003 and PRD-011 declare. */
class RunStateTest {

  @Test
  void allowsExactlyTheDeclaredTransitions() {
    List<String> allowed = new ArrayList<>();
    for (RunState from : RunState.values()) {
      for (RunEvent event : RunEvent.values()) {
        from.on(event).ifPresent(to -> allowed.add(from + " " + event + " " + to));
      }
    }

    assertThat(allowed)
        .containsExactlyInAnyOrder(
            "CREATED START WAITING_FOR_AGENT",
            "WAITING_FOR_AGENT CLAIM AGENT_WORKING",
            "AGENT_WORKING CLAIM_EXPIRED WAITING_FOR_AGENT",
            "AGENT_WORKING SUBMIT FACTORY_RUNNING",
            "AGENT_WORKING PROBLEM_REPORTED PAUSED",
            "FACTORY_RUNNING NEEDS_AGENT WAITING_FOR_AGENT",
            "FACTORY_RUNNING NEEDS_APPROVAL WAITING_FOR_APPROVAL",
            "FACTORY_RUNNING LIMIT_REACHED PAUSED",
            "FACTORY_RUNNING COMPLETE COMPLETED",
            "FACTORY_RUNNING PUBLISH_CONFLICT WAITING_FOR_AGENT",
            "FACTORY_RUNNING PUBLISH_BLOCKED PAUSED",
            "WAITING_FOR_APPROVAL APPROVE FACTORY_RUNNING",
            "WAITING_FOR_APPROVAL REJECT WAITING_FOR_AGENT",
            "WAITING_FOR_APPROVAL DESIGN_WRONG PAUSED",
            "WAITING_FOR_AGENT ALARMS_CLEARED WAITING_FOR_APPROVAL",
            "PAUSED RESUME WAITING_FOR_AGENT",
            "PAUSED RETRY FACTORY_RUNNING",
            "PAUSED ALARMS_CLEARED WAITING_FOR_APPROVAL",
            "PAUSED REDO_DESIGN WAITING_FOR_AGENT",
            "CREATED STOP STOPPED",
            "WAITING_FOR_AGENT STOP STOPPED",
            "AGENT_WORKING STOP STOPPED",
            "FACTORY_RUNNING STOP STOPPED",
            "WAITING_FOR_APPROVAL STOP STOPPED",
            "PAUSED STOP STOPPED",
            "FACTORY_RUNNING AWAIT_MERGE WAITING_FOR_MERGE",
            "WAITING_FOR_MERGE CHECKS_FAILED WAITING_FOR_AGENT",
            "WAITING_FOR_MERGE STOP STOPPED",
            "WAITING_FOR_AGENT MERGED COMPLETED",
            "WAITING_FOR_AGENT CLOSED STOPPED",
            "AGENT_WORKING MERGED COMPLETED",
            "AGENT_WORKING CLOSED STOPPED",
            "FACTORY_RUNNING MERGED COMPLETED",
            "FACTORY_RUNNING CLOSED STOPPED",
            "WAITING_FOR_APPROVAL MERGED COMPLETED",
            "WAITING_FOR_APPROVAL CLOSED STOPPED",
            "PAUSED MERGED COMPLETED",
            "PAUSED CLOSED STOPPED",
            "WAITING_FOR_MERGE MERGED COMPLETED",
            "WAITING_FOR_MERGE CLOSED STOPPED",
            "WAITING_FOR_AGENT MAIN_CHANGED PAUSED",
            "FACTORY_RUNNING MAIN_CHANGED PAUSED");
  }

  @Test
  void countsEachTransitionAndRefusesUndeclaredOnes() {
    Instant at = Instant.parse("2026-12-22T10:00:00Z");
    Run created = Run.created(RunId.random(), new ProjectId(UUID.randomUUID()), 1, "dev", at);

    Run started = created.on(RunEvent.START, at.plusSeconds(1));

    assertThat(started.version()).isEqualTo(1);
    assertThat(started.updatedAt()).isEqualTo(at.plusSeconds(1));
    assertThat(RunTransition.of(created, RunEvent.START, started, "dev"))
        .isEqualTo(
            new RunTransition(
                1,
                RunState.CREATED,
                RunEvent.START,
                RunState.WAITING_FOR_AGENT,
                "dev",
                at.plusSeconds(1),
                null));
    assertThat(started.numbered(4).number()).isEqualTo(4);
    assertThatThrownBy(() -> started.on(RunEvent.APPROVE, at))
        .isInstanceOf(InvalidRunTransitionException.class);
    assertThat(RunState.COMPLETED.isTerminal()).isTrue();
    assertThat(RunState.STOPPED.isTerminal()).isTrue();
    assertThat(RunState.PAUSED.isTerminal()).isFalse();
  }
}
