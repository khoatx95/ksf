package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.result.PurgeResult;

/** Deletes the content of every expired artifact, keeping its metadata and digest. */
public interface PurgeExpiredArtifactsUseCase {

  /** Deletes what is due now. */
  PurgeResult purgeExpired();
}
