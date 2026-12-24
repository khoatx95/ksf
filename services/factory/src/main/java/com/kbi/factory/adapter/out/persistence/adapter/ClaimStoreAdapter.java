package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.mapping.RunMapper;
import com.kbi.factory.adapter.out.persistence.repository.RunClaimRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunLateClaimRepository;
import com.kbi.factory.application.model.command.ClaimRenewalCommand;
import com.kbi.factory.application.port.out.ClaimStore;
import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunClaim;
import com.kbi.factory.domain.model.RunId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/** Reads and renews the claims in PostgreSQL. */
public final class ClaimStoreAdapter implements ClaimStore {

  private final RunClaimRepository claims;
  private final RunLateClaimRepository lateClaims;
  private final TransactionOperations transactions;

  /** Reads claims from the repository. */
  public ClaimStoreAdapter(
      RunClaimRepository claims,
      RunLateClaimRepository lateClaims,
      TransactionOperations transactions) {
    this.lateClaims = lateClaims;
    this.claims = claims;
    this.transactions = transactions;
  }

  @Override
  public Optional<RunClaim> find(RunId runId) {
    return claims.findByRunId(runId.value()).map(RunMapper::toClaim);
  }

  @Override
  public Optional<RunClaim> findById(ProjectId projectId, ClaimId claimId) {
    return claims
        .findByProjectIdAndClaimId(projectId.value(), claimId.value())
        .map(RunMapper::toClaim);
  }

  @Override
  public void renew(ClaimRenewalCommand renewal) {
    ClaimId claimId = renewal.claimId();
    transactions.executeWithoutResult(status ->
        claims.renew(
            renewal.projectId().value(),
            renewal.holder(),
            renewal.session(),
            claimId == null ? null : claimId.value(),
            renewal.now(),
            renewal.until()));
  }

  @Override
  public boolean maySendLate(RunId runId, ClaimId claimId, String holder) {
    return lateClaims.countLatest(runId.value(), claimId.value(), holder) > 0;
  }

  @Override
  public List<RunClaim> expired(Instant now, int limit) {
    return claims.findByExpiresAtLessThanEqualOrderByExpiresAt(now, Limit.of(limit)).stream()
        .map(RunMapper::toClaim)
        .toList();
  }
}
