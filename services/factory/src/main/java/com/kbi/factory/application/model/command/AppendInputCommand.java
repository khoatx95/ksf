package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.ProjectId;
import java.time.Instant;

/** An accepted input, ready to be stored under the project's next version number. */
public record AppendInputCommand(
    ProjectId projectId,
    String author,
    Instant submittedAt,
    ContentDigest digest,
    Content content) {}
