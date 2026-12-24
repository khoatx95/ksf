package com.kbi.factory.application.model.result;

import java.util.Set;

/**
 * What a run's upload holds after a part was offered to it.
 *
 * @param started the submission the upload belongs to
 * @param total how many parts it has
 * @param part what it holds under the offered number; empty when the part was not taken
 * @param received the numbers of the parts it holds
 * @param bytes the size of those parts together
 */
public record UploadProgress(
    SubmissionRecord started, int total, String part, Set<Integer> received, long bytes) {

  /** Keeps its own copy. */
  public UploadProgress {
    received = Set.copyOf(received);
  }
}
