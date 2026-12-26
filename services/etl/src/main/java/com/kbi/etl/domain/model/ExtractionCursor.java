package com.kbi.etl.domain.model;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * Up to which change a source has been read. Sources answer "since" inclusively and several records
 * can change at the same moment, so the cursor also knows the records of its last moment.
 *
 * @param marker the latest change that was read; absent before the first
 * @param seen the fingerprints of the records read with exactly that marker
 */
public record ExtractionCursor(@Nullable String marker, Set<String> seen) {

  public static final ExtractionCursor BEGINNING = new ExtractionCursor(null, Set.of());

  /** Beyond this many, records of the last moment are read twice rather than remembered. */
  private static final int MAX_SEEN = 150;

  /** Copies the fingerprints. */
  public ExtractionCursor {
    seen = Set.copyOf(seen);
  }

  /** Whether the record was read before or changed before the cursor. */
  public boolean covers(@Nullable String recordMarker, String fingerprint) {
    if (marker == null || recordMarker == null) {
      return false;
    }
    int order = ChangeMarkers.compare(recordMarker, marker);
    return order < 0 || (order == 0 && seen.contains(fingerprint));
  }

  /** The cursor after the record as well. */
  public ExtractionCursor after(@Nullable String recordMarker, String fingerprint) {
    return recordMarker == null
        ? this
        : merge(new ExtractionCursor(recordMarker, Set.of(fingerprint)));
  }

  /** The later of the two; the union when they end at the same moment. */
  public ExtractionCursor merge(ExtractionCursor other) {
    if (other.marker == null) {
      return this;
    }
    if (marker == null) {
      return other;
    }
    int order = ChangeMarkers.compare(marker, other.marker);
    if (order != 0) {
      return order > 0 ? this : other;
    }
    if (seen.containsAll(other.seen)) {
      return this;
    }
    Set<String> union =
        Stream.concat(seen.stream(), other.seen.stream())
            .distinct()
            .limit(MAX_SEEN)
            .collect(Collectors.toUnmodifiableSet());
    return new ExtractionCursor(marker, union);
  }
}
