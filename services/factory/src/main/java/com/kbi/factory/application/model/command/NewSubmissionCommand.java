package com.kbi.factory.application.model.command;

import com.kbi.factory.application.model.result.SubmissionRecord;
import com.kbi.factory.domain.model.ProjectId;
import java.time.Instant;

/**
 * A submission to store: what identifies the request and who made it. The version of the record is
 * assigned when it is stored.
 */
public record NewSubmissionCommand(ProjectId projectId, SubmissionRecord request, Instant at) {}
