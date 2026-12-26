package com.kbi.etl.bootstrap.lakehouse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

/**
 * How the tables of the lake are made.
 *
 * @param engines the engine of each dataset that the {@code transform-worker} does not transform
 *     (PRD-021 FR-006)
 * @param workDirectory where copies of files are while they are read or written
 * @param memory how much one transform holds in memory outside of the heap, such as 512MB
 * @param archiveInterval how long events wait before they are stored together
 * @param archiveSize how many bytes of events are stored sooner than that
 * @param retention how long versions that were replaced can be restored
 * @param spark the container that runs Spark
 */
@Validated
@ConfigurationProperties("etl.lakehouse")
public record LakehouseProperties(
    Map<String, String> engines,
    @NotNull Path workDirectory,
    @NotNull @Pattern(regexp = "[1-9][0-9]*(MB|GB)") String memory,
    @NotNull @DurationMin(millis = 100) @DurationMax(minutes = 9) Duration archiveInterval,
    @NotNull DataSize archiveSize,
    @NotNull @DurationMin(days = 7) Duration retention,
    @Valid @NotNull Spark spark) {

  /**
   * Where Spark is.
   *
   * @param url absent when no dataset uses it
   */
  public record Spark(@Nullable URI url, @Nullable String password) {

    /** Leaves the password out. */
    @Override
    public String toString() {
      return "Spark[url=" + url + "]";
    }
  }
}
