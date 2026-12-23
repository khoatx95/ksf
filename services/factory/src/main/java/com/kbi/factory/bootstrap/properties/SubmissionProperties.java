package com.kbi.factory.bootstrap.properties;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The limits of what agents submit (PRD-005).
 *
 * @param maxBytes the largest spec, or contract and migrations together
 */
@Validated
@ConfigurationProperties("factory.submissions")
public record SubmissionProperties(@Min(1) @Max(4_194_304) int maxBytes) {}
