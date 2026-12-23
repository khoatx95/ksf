package com.kbi.factory.adapter.out.persistence.mapping;

import com.kbi.factory.adapter.out.persistence.entity.RunClaimEntity;
import com.kbi.factory.adapter.out.persistence.entity.RunEntity;
import com.kbi.factory.adapter.out.persistence.entity.RunTransitionEntity;
import com.kbi.factory.adapter.out.persistence.entity.RunTransitionKey;
import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunClaim;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.RunState;
import com.kbi.factory.domain.model.RunTransition;
import java.util.UUID;

/** Maps between runs, their history and the rows. */
public final class RunMapper {

  private RunMapper() {}

  /** The run of a row. */
  public static Run toRun(RunEntity row) {
    return new Run(
        new RunId(row.getId()),
        new ProjectId(row.getProjectId()),
        row.getRunNumber(),
        row.getInputVersion(),
        RunState.valueOf(row.getRunState()),
        row.getCreatedBy(),
        row.getCreatedAt(),
        row.getUpdatedAt(),
        row.getRowVersion());
  }

  /** The history entry of a row. */
  public static RunTransition toTransition(RunTransitionEntity row) {
    return new RunTransition(
        row.getId().transitionNumber(),
        RunState.valueOf(row.getFromState()),
        RunEvent.valueOf(row.getEventName()),
        RunState.valueOf(row.getToState()),
        row.getCreatedBy(),
        row.getCreatedAt(),
        row.getNote());
  }

  /** The claim of a row. */
  public static RunClaim toClaim(RunClaimEntity row) {
    return new RunClaim(
        new RunId(row.getId()),
        new ProjectId(row.getProjectId()),
        new ClaimId(row.getClaimId()),
        row.getHolderSubject(),
        row.getHolderSession(),
        row.getClaimedAt(),
        row.getExpiresAt());
  }

  /** The row of a new claim. */
  public static RunClaimEntity toEntity(RunClaim claim) {
    return new RunClaimEntity(
        claim.runId().value(),
        claim.projectId().value(),
        claim.claimId().value(),
        claim.holder(),
        claim.session(),
        claim.claimedAt(),
        claim.expiresAt());
  }

  /** The row of a new run. */
  public static RunEntity toEntity(Run run) {
    return new RunEntity(
        run.id().value(),
        run.projectId().value(),
        run.number(),
        run.inputVersion(),
        run.state().name(),
        run.version(),
        run.createdAt(),
        run.startedBy());
  }

  /** The row of a history entry. */
  public static RunTransitionEntity toEntity(UUID runId, RunTransition transition) {
    return new RunTransitionEntity(
        new RunTransitionKey(runId, transition.number()),
        transition.from().name(),
        transition.event().name(),
        transition.to().name(),
        transition.note(),
        transition.occurredAt(),
        transition.actor());
  }
}
