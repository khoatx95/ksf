package com.kbi.factory.adapter.out.persistence.mapping;

import com.kbi.factory.adapter.out.persistence.entity.SubmissionRequestEntity;
import com.kbi.factory.application.model.result.SubmissionRecord;
import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.SubmissionKind;

/** Between submission rows and the application's records. */
public final class SubmissionMapper {

  private SubmissionMapper() {}

  /** The record of a request. */
  public static SubmissionRecord toRecord(SubmissionRequestEntity row) {
    return new SubmissionRecord(
        row.getId().requestId(),
        SubmissionKind.valueOf(row.getSubmissionKind()),
        new RunId(row.getRunId()),
        new ClaimId(row.getClaimId()),
        row.getCreatedBy(),
        new ContentDigest(row.getPayloadSha256()),
        row.getVersionNumber());
  }
}
