package com.kbi.factory.bootstrap.mcp;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The factory's account at the identity provider, with which it prepares agent access.
 *
 * @param tokenUri the token endpoint of the realm
 * @param adminUri the Admin REST API of the realm
 * @param clientId the factory's confidential client
 * @param clientSecret its secret
 */
@Validated
@ConfigurationProperties("factory.identity")
public record IdentityProperties(
    @NotBlank String tokenUri,
    @NotBlank String adminUri,
    @DefaultValue("factory-provisioner") @NotBlank String clientId,
    @NotBlank String clientSecret) {

  /** Leaves the secret out. */
  @Override
  public String toString() {
    return "IdentityProperties[adminUri=" + adminUri + "]";
  }
}
