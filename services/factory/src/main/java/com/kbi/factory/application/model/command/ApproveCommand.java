package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import java.util.UUID;

/** An approval of the version with this digest, confirmed with a passkey. */
public record ApproveCommand(
    ProjectId projectId,
    RunId runId,
    ContentDigest digest,
    UUID challengeId,
    PasskeyAssertion assertion) {}
