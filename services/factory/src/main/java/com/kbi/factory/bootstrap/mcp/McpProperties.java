package com.kbi.factory.bootstrap.mcp;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The MCP server (PRD-004); read only when {@code factory.features.mcp} is on.
 *
 * @param publicUrl the base URL agents reach this service at, without a trailing slash
 * @param audience the {@code aud} value of agent tokens, other than that of people's tokens
 * @param agentClientId the pre-registered public client agents use (DEC-020)
 * @param maxTokenLifetime the longest an agent token may live (NFR-001)
 * @param requestsPerMinute the limit per client address (NFR-003)
 */
@Validated
@ConfigurationProperties("factory.mcp")
public record McpProperties(
    @NotBlank @Pattern(regexp = "https?://[^\\s\"]*[^\\s\"/]") String publicUrl,
    @DefaultValue("factory-mcp") @NotBlank String audience,
    @DefaultValue("factory-agent") @NotBlank String agentClientId,
    @DefaultValue("60m") @NotNull @DurationMin(minutes = 1) @DurationMax(minutes = 60)
        Duration maxTokenLifetime,
    @DefaultValue("120") @Min(1) @Max(10_000) int requestsPerMinute) {}
