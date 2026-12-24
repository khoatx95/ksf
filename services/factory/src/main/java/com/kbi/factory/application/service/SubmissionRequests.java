package com.kbi.factory.application.service;

import com.kbi.factory.application.model.result.SubmissionOutcome;
import com.kbi.factory.application.model.result.SubmissionRecord;
import com.kbi.factory.application.port.out.SubmissionMetrics;
import com.kbi.factory.application.port.out.SubmissionStore;
import com.kbi.factory.domain.exception.ClaimNotHeldException;
import com.kbi.factory.domain.exception.ConcurrentRunChangeException;
import com.kbi.factory.domain.exception.RequestIdReusedException;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.SubmissionError;
import com.kbi.factory.domain.model.SubmissionKind;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * The request IDs of submissions: each stores at most one version and answers the same again. Also
 * counts what was accepted and what was refused.
 */
final class SubmissionRequests {

  /** Why a spec or design is refused once the run has its project. */
  static final SubmissionError APPROVED =
      new SubmissionError(
          "runId", "The design of this run is approved and its project exists: write the code");

  private final SubmissionStore submissions;
  private final SubmissionMetrics metrics;
  private final AuditTrail audit;

  SubmissionRequests(SubmissionStore submissions, SubmissionMetrics metrics, AuditTrail audit) {
    this.submissions = submissions;
    this.metrics = metrics;
    this.audit = audit;
  }

  /**
   * Stores at most once per request ID. A resend answers from the record, also when it lost a race
   * with the first one and finds the run changed or the claim gone.
   */
  SubmissionOutcome once(
      ProjectId projectId,
      SubmissionRecord request,
      Function<SubmissionRecord, SubmissionOutcome> replay,
      Supplier<SubmissionOutcome> store) {
    Optional<SubmissionRecord> first = first(projectId, request);
    if (first.isPresent()) {
      return replay.apply(first.get());
    }
    try {
      return store.get();
    } catch (ClaimNotHeldException | ConcurrentRunChangeException e) {
      return replay.apply(first(projectId, request).orElseThrow(() -> e));
    }
  }

  /** Fails when the record of the request ID is of another claim or other content. */
  static void requireSame(SubmissionRecord stored, SubmissionRecord request) {
    if (!stored.holder().equals(request.holder()) || !stored.claimId().equals(request.claimId())) {
      throw new ClaimNotHeldException();
    }
    if (!stored.stored(0).equals(request)) {
      throw new RequestIdReusedException();
    }
  }

  SubmissionOutcome rejected(SubmissionKind kind, List<SubmissionError> errors) {
    metrics.rejected(kind);
    return new SubmissionOutcome.Rejected(errors);
  }

  /** Logs and counts a stored version; no event means a concurrent resend stored it first. */
  void published(SubmissionKind kind, @Nullable AuditEvent event) {
    if (event != null) {
      audit.published(event);
      metrics.accepted(kind);
    }
  }

  private Optional<SubmissionRecord> first(ProjectId projectId, SubmissionRecord request) {
    Optional<SubmissionRecord> found = submissions.findRequest(projectId, request.requestId());
    found.ifPresent(stored -> requireSame(stored, request));
    return found;
  }
}
