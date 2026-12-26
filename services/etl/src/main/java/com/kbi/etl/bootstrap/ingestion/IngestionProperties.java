package com.kbi.etl.bootstrap.ingestion;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * How events are taken.
 *
 * @param registryUrl the schema registry
 * @param replicas on how many brokers each topic is kept
 * @param topicInterval how often the topics are compared with the contract
 * @param subscriptionInterval how often the MQTT sources are looked for, and a lost connection
 *     tried again
 * @param sslBundle the certificates to trust instead of the public ones, as a Spring SSL bundle
 */
@Validated
@ConfigurationProperties("etl.ingestion")
public record IngestionProperties(
    @NotNull URI registryUrl,
    @Min(1) @Max(5) int replicas,
    @NotNull @DurationMin(millis = 100) Duration topicInterval,
    @NotNull @DurationMin(millis = 100) Duration subscriptionInterval,
    @Nullable String sslBundle) {}
