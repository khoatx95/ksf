package com.kbi.etl.domain.model;

import com.kbi.etl.domain.exception.InvalidRequestException;
import com.kbi.etl.domain.exception.StepFailedException;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * One version of a job: what it does and when.
 *
 * @param version for the job of a source, the version of the source
 * @param schedule a five-field cron expression in UTC; absent when dependencies or people start it
 * @param dependsOn the jobs whose completed runs it reads; it starts after each has a new one
 */
public record JobDefinition(
    JobName name,
    int version,
    JobKind kind,
    @Nullable String schedule,
    List<JobName> dependsOn,
    Map<String, String> options,
    boolean enabled) {

  private static final int MAX_DEPENDENCIES = 20;
  private static final int MAX_OPTIONS = 40;

  /** Checks what does not need other jobs. */
  public JobDefinition {
    dependsOn = List.copyOf(dependsOn);
    options = Map.copyOf(options);
    if (schedule != null && !dependsOn.isEmpty()) {
      throw invalid("A job starts on a schedule or after other jobs, not both");
    }
    if (dependsOn.contains(name)) {
      throw invalid("A job cannot depend on itself");
    }
    if (dependsOn.size() > MAX_DEPENDENCIES || options.size() > MAX_OPTIONS) {
      throw invalid("Too many dependencies or options");
    }
  }

  /** A refusal of a definition. */
  public static InvalidRequestException invalid(String message) {
    return new InvalidRequestException("INVALID_JOB", message);
  }

  /** The option as a whole number within the bounds. */
  public int option(String option, int fallback, int min, int max) {
    String text = options.get(option);
    if (text == null) {
      return fallback;
    }
    try {
      int value = Integer.parseInt(text);
      if (value >= min && value <= max) {
        return value;
      }
    } catch (NumberFormatException e) {
      throw new StepFailedException("The option " + option + " is not a number", e);
    }
    throw new StepFailedException(
        "The option " + option + " is not between " + min + " and " + max, null);
  }
}
