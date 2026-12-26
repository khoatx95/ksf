package com.kbi.etl.bootstrap.properties;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Where the credentials of the sources are (PRD-015 FR-004).
 *
 * @param mount the key-value engine, version 2
 * @param refreshAfter how long a credential that was read is reused, at most 5 minutes
 */
@Validated
@ConfigurationProperties("etl.vault")
public record VaultProperties(
    @NotNull URI url,
    @NotBlank String mount,
    @NotBlank String roleId,
    @NotBlank String secretId,
    @NotNull @DurationMin(millis = 1) @DurationMax(minutes = 5) Duration refreshAfter) {

  /** Leaves the credentials out. */
  @Override
  public String toString() {
    return "VaultProperties[url=" + url + "]";
  }
}
