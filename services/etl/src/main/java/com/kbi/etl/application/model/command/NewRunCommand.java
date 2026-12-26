package com.kbi.etl.application.model.command;

import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.JobKind;
import com.kbi.etl.domain.model.Run;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A run to add with everything that must hold together with it.
 *
 * @param kind the kind of its job
 * @param inputs the runs that this one reads
 * @param advance the schedule that this run answers, moved to its next time
 * @param audit the event, when a person asked for the run
 */
public record NewRunCommand(
    Run run,
    JobKind kind,
    String actor,
    List<UUID> inputs,
    @Nullable ScheduleAdvance advance,
    @Nullable AuditEvent audit) {

  /** Copies the inputs. */
  public NewRunCommand {
    inputs = List.copyOf(inputs);
  }

  /** Moves the schedule from one time to the next, unless another instance did. */
  public record ScheduleAdvance(Instant from, Instant to) {}
}
