package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import java.util.UUID;

/**
 * A rejection of the version with this digest, with its reason, confirmed with a passkey. With
 * {@code designWrong} a rejection of code says that the design is at fault (PRD-011 FR-003).
 */
public record RejectCommand(
    ProjectId projectId,
    RunId runId,
    ContentDigest digest,
    String reason,
    UUID challengeId,
    PasskeyAssertion assertion,
    boolean designWrong) {}
