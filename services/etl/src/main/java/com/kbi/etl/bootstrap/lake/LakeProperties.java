package com.kbi.etl.bootstrap.lake;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Where the lake is.
 *
 * @param endpoint the S3 API
 */
@Validated
@ConfigurationProperties("etl.lake")
public record LakeProperties(
    @NotNull URI endpoint,
    @NotBlank String region,
    @NotBlank String bucket,
    @NotBlank String accessKey,
    @NotBlank String secretKey) {

  /** Leaves the keys out. */
  @Override
  public String toString() {
    return "LakeProperties[endpoint=" + endpoint + ", bucket=" + bucket + "]";
  }
}
