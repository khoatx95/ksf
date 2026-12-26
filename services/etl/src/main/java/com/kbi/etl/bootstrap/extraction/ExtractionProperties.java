package com.kbi.etl.bootstrap.extraction;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

/**
 * How sources are read.
 *
 * @param parallelPartitions how many partitions of one source are read at the same time
 * @param chunkSize how much text a part holds before it is compressed (PRD-017 NFR-003)
 * @param retryDelay the pause after the first failed request; it doubles
 * @param sslBundle the certificates to trust instead of the public ones, as a Spring SSL bundle
 */
@Validated
@ConfigurationProperties("etl.extraction")
public record ExtractionProperties(
    @Min(1) @Max(16) int parallelPartitions,
    @NotNull DataSize chunkSize,
    @NotNull @DurationMin(millis = 1) @DurationMax(seconds = 60) Duration retryDelay,
    @Nullable String sslBundle) {

  private static final DataSize LARGEST = DataSize.ofMegabytes(128);

  /** Compressed text can be a little larger than the text, never this much. */
  @AssertTrue(message = "a chunk is at most 96 MB and one answer of 32 MB more")
  public boolean isChunkSmallEnough() {
    return chunkSize.toBytes() + DataSize.ofMegabytes(32).toBytes() <= LARGEST.toBytes();
  }
}
