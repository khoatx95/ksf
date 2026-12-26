package com.kbi.etl.bootstrap.streaming;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * How raw events are processed.
 *
 * @param stateDirectory where the IDs of the last 24 hours are kept; Kafka has a copy
 * @param threads how many partitions are worked on at the same time
 * @param checkInterval how often a processor that stopped is noticed and started anew
 */
@Validated
@ConfigurationProperties("etl.streaming")
public record StreamingProperties(
    @NotBlank String stateDirectory,
    @Min(1) @Max(16) int threads,
    @NotNull @DurationMin(millis = 100) Duration checkInterval) {}
