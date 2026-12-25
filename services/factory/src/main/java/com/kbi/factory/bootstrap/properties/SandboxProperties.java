package com.kbi.factory.bootstrap.properties;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The sandbox of builds (PRD-009).
 *
 * @param audience the audience of the sandbox runner's tokens
 * @param pollDelay how often a waiting step looks for the build's result
 * @param lostAfter how long the runner may be silent before its build counts as lost
 * @param longestBuild the longest a claimed build may take, above the runner's own limit
 * @param outageLimit outages of one code version after which the run pauses (NFR-003)
 * @param retryDelay the pause before a build is tried again after an outage
 */
@Validated
@ConfigurationProperties("factory.sandbox")
public record SandboxProperties(
    @NotBlank String audience,
    @NotNull @DurationMin(millis = 100) Duration pollDelay,
    @NotNull @DurationMin(seconds = 1) Duration lostAfter,
    @NotNull @DurationMin(minutes = 1) Duration longestBuild,
    @Min(1) @Max(10) int outageLimit,
    @NotNull Duration retryDelay) {}
