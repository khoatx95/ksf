package com.kbi.etl.bootstrap.sharing;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

/**
 * Who reads the published data besides the data API (PRD-026).
 *
 * @param boardClientId the client with which people sign in to the live boards
 * @param applyInterval how often the shares are compared with the rights of their recipients
 * @param analysts the names in the directory of those who get a workspace
 * @param workspaceLimit how much a workspace may take
 */
@Validated
@ConfigurationProperties("etl.sharing")
public record SharingProperties(
    @NotBlank String boardClientId,
    @NotNull @DurationMin(millis = 100) @DurationMax(minutes = 30) Duration applyInterval,
    @DefaultValue List<@Pattern(regexp = "[a-z][a-z0-9.-]{1,39}") String> analysts,
    @NotNull DataSize workspaceLimit,
    @Valid @Nullable Keycloak keycloak) {

  /** Copies the names. */
  public SharingProperties {
    analysts = List.copyOf(analysts);
  }

  /**
   * The account of the service in Keycloak, which may manage clients.
   *
   * @param adminUri the Admin REST API of the realm
   */
  public record Keycloak(
      @NotNull URI tokenUri,
      @NotNull URI adminUri,
      @NotBlank String clientId,
      @NotBlank String clientSecret) {

    /** Leaves the secret out. */
    @Override
    public String toString() {
      return "Keycloak[adminUri=" + adminUri + "]";
    }
  }
}
