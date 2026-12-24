package com.kbi.factory.bootstrap.console;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The web console (PRD-006).
 *
 * @param publicUrl where people open the factory; passkeys are bound to its host, which has to be a
 *     name such as {@code localhost}, not an IP address
 * @param clientId the provider's client of the console; only its tokens decide and hold passkeys
 */
@Validated
@ConfigurationProperties("factory.console")
public record ConsoleProperties(
    @NotNull URI publicUrl, @DefaultValue("factory-console") @NotBlank String clientId) {}
