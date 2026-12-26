package com.kbi.etl.bootstrap.quality;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.Name;
import org.springframework.validation.annotation.Validated;

/**
 * How the data is watched and deleted (PRD-023).
 *
 * @param checkInterval how often the state of the data is looked at
 * @param isDeleting whether expired and erased data is deleted, and not only reported
 * @param retention how long received records are kept in files, tables and the warehouse
 * @param expireInterval how often expired data is looked for
 * @param eraseInterval how often requests to erase a person are looked for
 * @param searchInterval how long after a search for a person the next one follows
 */
@Validated
@ConfigurationProperties("etl.data-quality")
public record QualityProperties(
    @NotNull @DurationMin(millis = 100) @DurationMax(minutes = 1) Duration checkInterval,
    @Name("delete") boolean isDeleting,
    @NotNull @DurationMin(days = 1) Duration retention,
    @NotNull @DurationMin(millis = 100) @DurationMax(days = 1) Duration expireInterval,
    @NotNull @DurationMin(millis = 100) @DurationMax(days = 1) Duration eraseInterval,
    @NotNull @DurationMin(millis = 100) @DurationMax(days = 2) Duration searchInterval) {}
