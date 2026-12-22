package com.kbi.factory.bootstrap.properties;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Object storage and the limits of what it and the database keep (PRD-002, DEC-017).
 *
 * @param endpoint address of the S3 API
 * @param region region that requests are signed for
 * @param bucket the bucket of the artifacts, created by the deployment
 * @param accessKey access key of the service
 * @param secretKey secret key of the service
 * @param maxInputBytes the largest input version accepted
 * @param maxArtifactBytes the largest artifact accepted
 * @param purgeCron when expired content is deleted, in UTC
 */
@Validated
@ConfigurationProperties("factory.storage")
public record StorageProperties(
    @NotNull URI endpoint,
    @NotBlank String region,
    @NotBlank String bucket,
    @NotBlank String accessKey,
    @NotBlank String secretKey,
    @Min(1) @Max(16_777_216) int maxInputBytes,
    @Min(1) @Max(134_217_728) int maxArtifactBytes,
    @NotBlank String purgeCron) {

  /** Leaves the credentials out. */
  @Override
  public String toString() {
    return "StorageProperties[endpoint=" + endpoint + ", bucket=" + bucket + "]";
  }
}
