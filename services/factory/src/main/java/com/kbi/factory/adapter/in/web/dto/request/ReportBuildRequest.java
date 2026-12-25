package com.kbi.factory.adapter.in.web.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** The sandbox runner's verdict on one build, with its review when the build asked for one. */
public record ReportBuildRequest(
    @NotNull @Pattern(regexp = "PASSED|FAILED|LIBRARY_MISSING|OUTAGE") String outcome,
    @NotNull @Size(max = 100) List<@NotNull @Size(max = 1000) String> errors,
    @NotNull @Size(max = 100) List<@NotNull @Size(max = 300) String> missingLibraries,
    @NotNull @Size(max = 1048576) String log,
    @Valid @Nullable Review review) {

  /** What the scanners found and what the tests of each rule did (PRD-010). */
  public record Review(
      @NotNull @Size(max = 500) List<@Valid @NotNull Finding> findings,
      @NotNull @Size(max = 200) List<@Valid @NotNull Rule> rules) {}

  /** One finding of a scanner. */
  public record Finding(
      @NotNull @Pattern(regexp = "SECRET|SECURITY") String kind,
      @NotNull @Size(max = 200) String rule,
      @NotNull @Pattern(regexp = "CRITICAL|HIGH|MEDIUM|LOW") String severity,
      @NotNull @Size(max = 300) String path,
      @Min(0) int line,
      @NotNull @Size(max = 500) String message) {}

  /** What the tests tagged with one rule did to the mutants. */
  public record Rule(
      @NotNull @Pattern(regexp = "BR-[0-9]{3,9}") String rule,
      @Min(0) int covered,
      @Min(0) int detected) {}
}
