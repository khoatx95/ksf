package com.kbi.factory.adapter.out.persistence.mapping;

import com.kbi.factory.adapter.out.persistence.entity.PasskeyChallengeEntity;
import com.kbi.factory.adapter.out.persistence.entity.PasskeyEntity;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.Decision;
import com.kbi.factory.domain.model.DecisionBinding;
import com.kbi.factory.domain.model.Passkey;
import com.kbi.factory.domain.model.PasskeyChallenge;
import com.kbi.factory.domain.model.PasskeyId;
import com.kbi.factory.domain.model.RunId;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Between passkey rows and the domain. */
public final class PasskeyMapper {

  private PasskeyMapper() {}

  /** The passkey of a row. */
  public static Passkey toPasskey(PasskeyEntity row) {
    return new Passkey(
        new PasskeyId(row.getId()),
        row.getHolderSubject(),
        row.getPasskeyName(),
        Content.wrap(row.getCredentialId().clone()),
        Content.wrap(row.getPublicKey().clone()),
        row.getSignCount(),
        row.getCreatedAt(),
        row.getLastUsedAt());
  }

  /** The challenge of a row. */
  public static PasskeyChallenge toChallenge(PasskeyChallengeEntity row) {
    return new PasskeyChallenge(
        row.getId(),
        row.getHolderSubject(),
        binding(row.getRunId(), row.getDecision(), row.getDigestSha256()),
        Content.wrap(row.getChallengeBytes().clone()),
        row.getCreatedAt(),
        row.getExpiresAt());
  }

  private static @Nullable DecisionBinding binding(
      @Nullable UUID runId, @Nullable String decision, @Nullable String digest) {
    return runId == null || decision == null || digest == null
        ? null
        : new DecisionBinding(
            new RunId(runId), Decision.valueOf(decision), new ContentDigest(digest));
  }
}
