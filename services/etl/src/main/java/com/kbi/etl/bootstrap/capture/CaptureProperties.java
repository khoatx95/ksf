package com.kbi.etl.bootstrap.capture;

import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * How databases and partner streams are captured.
 *
 * @param connectUrl the REST API of Kafka Connect
 * @param checkInterval how soon a changed source or a failed connector is noticed
 * @param caFile the certificates to trust for PostgreSQL instead of the public ones
 */
@Validated
@ConfigurationProperties("etl.change-capture")
public record CaptureProperties(
    @NotNull URI connectUrl,
    @NotNull @DurationMin(millis = 100) @DurationMax(minutes = 5) Duration checkInterval,
    @Nullable String caFile) {}
