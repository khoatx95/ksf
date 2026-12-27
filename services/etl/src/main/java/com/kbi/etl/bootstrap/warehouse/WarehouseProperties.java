package com.kbi.etl.bootstrap.warehouse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

/**
 * Where the warehouse is and what it may take.
 *
 * @param url its JDBC URL
 * @param owner the user that migrates it and gives the roles their passwords
 * @param diskLimit how large it may become; an alert comes at 80% (PRD-022 FR-007)
 * @param queryLimit how long a query of a reader may take (NFR-003)
 * @param dbt the container that builds the marts
 */
@Validated
@ConfigurationProperties("etl.warehouse")
public record WarehouseProperties(
    @NotBlank String url,
    @NotBlank String owner,
    @Valid @NotNull Passwords passwords,
    @NotNull DataSize diskLimit,
    @NotNull @DurationMin(seconds = 1) Duration queryLimit,
    @NotNull @DurationMin(millis = 100) Duration checkInterval,
    @Valid @NotNull Dbt dbt) {

  /** The passwords of the owner and of the roles. */
  public record Passwords(
      @NotBlank String owner,
      @NotBlank String sink,
      @NotBlank String dbt,
      @NotBlank String reader,
      @NotBlank String api,
      @NotBlank String dashboards) {

    /** Leaves the passwords out. */
    @Override
    public String toString() {
      return "Passwords[]";
    }
  }

  /** Where dbt is. */
  public record Dbt(@NotNull URI url, @NotBlank String password) {

    /** Leaves the password out. */
    @Override
    public String toString() {
      return "Dbt[url=" + url + "]";
    }
  }
}
