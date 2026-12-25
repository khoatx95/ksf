package com.kbi.sandbox.bootstrap;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

/**
 * The runner's settings.
 *
 * @param factoryUrl where the factory answers
 * @param identity the runner's account at the identity provider
 * @param pollInterval how often it asks for work and shows it is alive
 * @param http how long a call to the factory, the identity provider or the mirror may take
 * @param concurrency builds at once
 * @param scope names this runner's sandboxes
 * @param docker the engine and what runs on it
 * @param mirror the library mirror
 * @param limits what a build may take
 */
@Validated
@ConfigurationProperties("sandbox.runner")
record RunnerProperties(
    @NotNull URI factoryUrl,
    @NotNull @Valid Identity identity,
    @NotNull @DurationMin(millis = 100) @DurationMax(seconds = 30) Duration pollInterval,
    @NotNull @Valid Http http,
    @Min(1) @Max(8) int concurrency,
    @NotBlank @Pattern(regexp = "[a-z0-9][a-z0-9_.-]{0,40}") String scope,
    @NotNull @Valid Docker docker,
    @NotNull @Valid Mirror mirror,
    @NotNull @Valid Limits limits) {

  /**
   * The client the runner signs in with.
   *
   * @param tokenUri the token endpoint
   * @param clientId the client
   * @param clientSecret its secret
   */
  record Identity(@NotNull URI tokenUri, @NotBlank String clientId, @NotBlank String clientSecret) {

    @Override
    public String toString() {
      return "Identity[" + clientId + "]";
    }
  }

  /**
   * The bounds of an HTTP call.
   *
   * @param connectTimeout to reach the other side
   * @param readTimeout to hear its answer
   */
  record Http(
      @NotNull @DurationMin(millis = 100) @DurationMax(seconds = 30) Duration connectTimeout,
      @NotNull @DurationMin(millis = 100) @DurationMax(minutes = 2) Duration readTimeout) {}

  /**
   * The container engine.
   *
   * @param host its socket
   * @param runtime the container runtime; empty for the engine's default
   * @param buildImage the image that builds, pinned by digest
   * @param databaseImage the image of the throwaway database, pinned by digest
   * @param buildCommand the script that builds the project
   * @param testCommand the script that runs the API tests
   * @param artifact what the build hands to the tests
   * @param gitleaksImage the image of the secret scanner, pinned by digest
   * @param semgrepImage the image of the security scanner, pinned by digest
   * @param gitleaksCommand the script that looks for secrets
   * @param semgrepCommand the script that looks for security defects
   * @param mutationCommand the script that mutation tests each rule
   */
  record Docker(
      @NotNull URI host,
      @DefaultValue("") String runtime,
      @NotBlank String buildImage,
      @NotBlank String databaseImage,
      @NotBlank String buildCommand,
      @NotBlank String testCommand,
      @NotBlank String artifact,
      @NotBlank String gitleaksImage,
      @NotBlank String semgrepImage,
      @NotBlank String gitleaksCommand,
      @NotBlank String semgrepCommand,
      @NotBlank String mutationCommand) {}

  /**
   * The library mirror.
   *
   * @param url where the runner asks it
   * @param container its container, which joins each sandbox's network
   * @param sandboxUrl where a build finds it
   */
  record Mirror(@NotNull URI url, @NotBlank String container, @NotNull URI sandboxUrl) {}

  /**
   * What one build may take.
   *
   * @param time the longest a build may run (PRD-009 NFR-001)
   * @param memory of each container
   * @param cpus of each container
   * @param processes of each container, threads included
   * @param databaseStart how long the throwaway database may take to start
   * @param reviewTime the longest a review of built code may run (PRD-010 NFR-001)
   */
  record Limits(
      @NotNull @DurationMin(seconds = 1) @DurationMax(minutes = 15) Duration time,
      @NotNull DataSize memory,
      @Min(1) @Max(16) int cpus,
      @Min(64) int processes,
      @NotNull @DurationMin(seconds = 1) Duration databaseStart,
      @NotNull @DurationMin(seconds = 1) @DurationMax(minutes = 10) Duration reviewTime) {}
}
