package com.kbi.etl.bootstrap.serving;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Where the data API reads and what it allows.
 *
 * @param url the JDBC URL of the warehouse
 * @param password the password of the role {@code etl_api}
 * @param queryLimit how long a query in the warehouse may take
 * @param requestsPerMinute how many requests a client may send (PRD-024 NFR-003)
 * @param maxDepth how many levels a GraphQL query may have (NFR-002)
 * @param maxCost how many values a GraphQL query may ask for
 */
@Validated
@ConfigurationProperties("etl.data-api")
public record ServingProperties(
    @NotBlank String url,
    @NotBlank String password,
    @NotNull @DurationMin(millis = 100) Duration queryLimit,
    @Positive int requestsPerMinute,
    @Positive int maxDepth,
    @Positive int maxCost) {

  /** Leaves the password out. */
  @Override
  public String toString() {
    return "ServingProperties[url=" + url + "]";
  }
}
