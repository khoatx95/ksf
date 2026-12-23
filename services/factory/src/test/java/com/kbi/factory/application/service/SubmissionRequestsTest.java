package com.kbi.factory.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.factory.application.model.result.SubmissionOutcome;
import com.kbi.factory.application.model.result.SubmissionRecord;
import com.kbi.factory.application.port.out.SubmissionMetrics;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.domain.exception.ClaimNotHeldException;
import com.kbi.factory.domain.exception.ConcurrentRunChangeException;
import com.kbi.factory.domain.exception.RequestIdReusedException;
import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.SubmissionKind;
import java.time.Clock;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** A request ID is answered once, also when two identical requests run at the same time. */
class SubmissionRequestsTest {

  private final InMemorySubmissions submissions = new InMemorySubmissions();
  private final ProjectId project = new ProjectId(UUID.randomUUID());
  private final SubmissionRecord request =
      record("dev", new ContentDigest("a".repeat(64)), ClaimId.random(), RunId.random());
  private final SubmissionRequests requests =
      new SubmissionRequests(
          submissions,
          new SubmissionMetrics() {
            @Override
            public void accepted(SubmissionKind kind) {}

            @Override
            public void rejected(SubmissionKind kind) {}
          },
          new AuditTrail(new AuditPorts(event -> {}, () -> "trace", Clock.systemUTC())));

  private SubmissionRecord record(String holder, ContentDigest digest, ClaimId claim, RunId run) {
    return new SubmissionRecord(
        UUID.randomUUID(), SubmissionKind.SPEC, run, claim, holder, digest, 0);
  }

  private SubmissionOutcome once(Supplier<SubmissionOutcome> store) {
    return requests.once(
        project, request, stored -> new SubmissionOutcome.DesignStored(stored.version(), 1), store);
  }

  private Supplier<SubmissionOutcome> losesTheRaceTo(SubmissionRecord winner) {
    return () -> {
      submissions.requests.put(winner.requestId(), winner);
      throw new ConcurrentRunChangeException();
    };
  }

  @Test
  void answersTheResendThatLostTheRaceWithTheFirstResult() {
    assertThat(once(losesTheRaceTo(request.stored(3))))
        .isEqualTo(new SubmissionOutcome.DesignStored(3, 1));
  }

  @Test
  void keepsTheFailureWhenNobodyStoredTheRequest() {
    assertThatThrownBy(() ->
            once(() -> {
              throw new ClaimNotHeldException();
            }))
        .isInstanceOf(ClaimNotHeldException.class);
  }

  @Test
  void refusesRequestIdUsedByAnotherClaimOrContent() {
    var otherClaim =
        new SubmissionRecord(
            request.requestId(),
            request.kind(),
            request.runId(),
            ClaimId.random(),
            request.holder(),
            request.digest(),
            1);
    var otherContent =
        new SubmissionRecord(
            request.requestId(),
            request.kind(),
            request.runId(),
            request.claimId(),
            request.holder(),
            new ContentDigest("b".repeat(64)),
            1);

    submissions.requests.put(request.requestId(), otherClaim);
    assertThatThrownBy(() -> once(() -> null)).isInstanceOf(ClaimNotHeldException.class);
    submissions.requests.put(request.requestId(), otherContent);
    assertThatThrownBy(() -> once(() -> null)).isInstanceOf(RequestIdReusedException.class);
  }
}
