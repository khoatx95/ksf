package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.command.CodeUploadCommand;
import com.kbi.factory.application.model.result.UploadProgress;
import com.kbi.factory.domain.model.RunId;
import java.time.Instant;
import java.util.List;

/** Keeps the parts of changes until they are complete. A run has at most one upload. */
public interface CodeUploadStore {

  /**
   * Offers a part to the run's upload. An upload of another request ID is discarded first. The part
   * is taken when the upload is of the same submission and size and holds nothing under its number.
   */
  UploadProgress add(CodeUploadCommand upload, int number, String data);

  /** The parts of the run's upload, in the order of their numbers. */
  List<String> parts(RunId runId);

  /** Removes the run's upload, if it has one. */
  void discard(RunId runId);

  /** Removes the uploads started before the instant; returns how many. */
  int discardStartedBefore(Instant cutoff);
}
