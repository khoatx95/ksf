package com.kbi.factory.domain.model;

import java.time.Instant;

/**
 * The right of one agent to work on a run (PRD-004 FR-004). The holder is the person and sign-in
 * session the agent acts in; the claim ends when it expires without a call from the holder.
 */
public record RunClaim(
    RunId runId,
    ProjectId projectId,
    ClaimId claimId,
    String holder,
    String session,
    Instant claimedAt,
    Instant expiresAt) {

  /** Whether the holder has been silent for too long. */
  public boolean isExpired(Instant now) {
    return !expiresAt.isAfter(now);
  }

  /** Whether this person presents the claim ID of this claim, while it lasts. */
  public boolean isHeldBy(String subject, ClaimId presented, Instant now) {
    return holder.equals(subject) && claimId.equals(presented) && !isExpired(now);
  }

  /** This claim with a later end. */
  public RunClaim renewedUntil(Instant until) {
    return new RunClaim(runId, projectId, claimId, holder, session, claimedAt, until);
  }
}
