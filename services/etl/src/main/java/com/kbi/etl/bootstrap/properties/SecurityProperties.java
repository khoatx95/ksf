package com.kbi.etl.bootstrap.properties;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The single sign-on provider whose access tokens this service accepts (DEC-016).
 *
 * @param issuer the exact {@code iss} claim of a token
 * @param jwkSetUri where the provider publishes its signing keys
 * @param audience the {@code aud} value that names this service
 */
@Validated
@ConfigurationProperties("etl.security")
public record SecurityProperties(
    @NotBlank String issuer, @NotBlank String jwkSetUri, @NotBlank String audience) {}
