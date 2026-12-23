package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.command.ClaimRenewalCommand;
import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunClaim;
import com.kbi.factory.domain.model.RunId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Reads and renews claims. A run change grants and ends them, through {@link RunStore}. */
public interface ClaimStore {

  /** The claim on the run, which may have expired. */
  Optional<RunClaim> find(RunId runId);

  /** The claim with this ID in this project. */
  Optional<RunClaim> findById(ProjectId projectId, ClaimId claimId);

  /** Extends the claims the call renews. */
  void renew(ClaimRenewalCommand renewal);

  /** At most {@code limit} claims that expired by now, the longest expired first. */
  List<RunClaim> expired(Instant now, int limit);
}
