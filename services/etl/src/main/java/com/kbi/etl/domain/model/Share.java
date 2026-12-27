package com.kbi.etl.domain.model;

import java.time.LocalDate;
import java.util.Set;

/**
 * Published data that a recipient may read for a time (PRD-026 FR-005).
 *
 * @param recipient the client of the recipient in Keycloak
 * @param endsOn the first day without access
 */
public record Share(
    String name,
    String recipient,
    Set<DatasetName> datasets,
    String purpose,
    String owner,
    LocalDate startsOn,
    LocalDate endsOn) {

  /** After so many days somebody has to look at a share again (NFR-003). */
  public static final long MAX_DAYS = 365;

  private static final int MAX_TEXT = 255;

  /** Refuses a share that nobody could review. */
  public Share {
    datasets = Set.copyOf(datasets);
    if (!SourceName.SHAPE.matcher(name).matches()
        || !SourceName.SHAPE.matcher(recipient).matches()
        || Math.max(name.length(), recipient.length()) > SourceName.MAX_LENGTH) {
      throw refused(name, "names are lowercase words joined by hyphens");
    }
    if (datasets.isEmpty()) {
      throw refused(name, "a share names its datasets");
    }
    if (purpose.isBlank() || owner.isBlank() || purpose.length() > MAX_TEXT) {
      throw refused(name, "a share tells its purpose and its owner");
    }
    if (!endsOn.isAfter(startsOn) || startsOn.plusDays(MAX_DAYS).isBefore(endsOn)) {
      throw refused(name, "a share ends within " + MAX_DAYS + " days");
    }
  }

  private static IllegalArgumentException refused(String name, String reason) {
    return new IllegalArgumentException("Share " + name + ": " + reason);
  }

  /** Whether the recipient may read on the day. */
  public boolean isActive(LocalDate day) {
    return !day.isBefore(startsOn) && day.isBefore(endsOn);
  }
}
