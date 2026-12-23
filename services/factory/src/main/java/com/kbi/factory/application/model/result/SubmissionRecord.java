package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.SubmissionKind;
import java.util.UUID;

/**
 * What a request ID stored (PRD-005 FR-004).
 *
 * @param digest of everything the request asked to store
 * @param version the spec or design version it stored
 */
public record SubmissionRecord(
    UUID requestId,
    SubmissionKind kind,
    RunId runId,
    ClaimId claimId,
    String holder,
    ContentDigest digest,
    int version) {

  /** This record with the version it got. */
  public SubmissionRecord stored(int assigned) {
    return new SubmissionRecord(requestId, kind, runId, claimId, holder, digest, assigned);
  }
}
