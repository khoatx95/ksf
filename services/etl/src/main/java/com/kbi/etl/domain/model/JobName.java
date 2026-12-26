package com.kbi.etl.domain.model;

import com.kbi.etl.domain.exception.InvalidRequestException;
import java.util.Optional;

/** The unique name of a job. The job of a source is {@code extract-<source>}. */
public record JobName(String value) {

  private static final String OF_SOURCE = "extract-";
  private static final int MAX_LENGTH = SourceName.MAX_LENGTH + OF_SOURCE.length();

  /** Refuses a name that is not lowercase words joined by hyphens. */
  public JobName {
    if (value.length() > MAX_LENGTH || !SourceName.SHAPE.matcher(value).matches()) {
      throw new InvalidRequestException(
          "INVALID_JOB", "A job name is lowercase words joined by hyphens");
    }
  }

  /** The name of the job that reads the source. */
  public static JobName of(SourceName source) {
    return new JobName(OF_SOURCE + source.value());
  }

  /** The source that the job reads, when it is the job of one. */
  public Optional<SourceName> source() {
    return value.startsWith(OF_SOURCE)
        ? Optional.of(new SourceName(value.substring(OF_SOURCE.length())))
        : Optional.empty();
  }
}
