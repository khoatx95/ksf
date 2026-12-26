package com.kbi.etl.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.etl.domain.exception.InvalidRequestException;
import com.kbi.etl.domain.exception.StepFailedException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** What a job may look like. */
class JobDefinitionTest {

  private static final JobName NAME = new JobName("daily-orders");

  private static JobDefinition job(
      @Nullable String schedule, List<JobName> dependsOn, Map<String, String> options) {
    return new JobDefinition(NAME, 1, JobKind.PROBE, schedule, dependsOn, options, true);
  }

  @Test
  void startsOnScheduleOrAfterJobsButNotBoth() {
    JobName other = new JobName("orders");
    assertThat(job("0 1 * * *", List.of(), Map.of()).dependsOn()).isEmpty();
    assertThat(job(null, List.of(other), Map.of()).schedule()).isNull();
    assertThatThrownBy(() -> job("0 1 * * *", List.of(other), Map.of()))
        .isInstanceOfSatisfying(
            InvalidRequestException.class, e -> assertThat(e.code()).isEqualTo("INVALID_JOB"));
    assertThatThrownBy(() -> job(null, List.of(NAME), Map.of()))
        .isInstanceOf(InvalidRequestException.class);
  }

  @Test
  void limitsDependenciesAndOptions() {
    List<JobName> many =
        IntStream.rangeClosed(1, 21).mapToObj(number -> new JobName("job-" + number)).toList();
    assertThat(job(null, many.subList(0, 20), Map.of()).dependsOn()).hasSize(20);
    assertThatThrownBy(() -> job(null, many, Map.of())).isInstanceOf(InvalidRequestException.class);
    Map<String, String> options =
        IntStream.rangeClosed(1, 41)
            .boxed()
            .collect(Collectors.toMap(number -> "o" + number, String::valueOf));
    assertThatThrownBy(() -> job(null, List.of(), options))
        .isInstanceOf(InvalidRequestException.class);
    options.remove("o41");
    assertThat(job(null, List.of(), options).options()).hasSize(40);
  }

  @Test
  void readsNumbersWithinTheirBounds() {
    JobDefinition job =
        job(null, List.of(), Map.of("low", "1", "high", "9", "over", "10", "text", "many"));
    assertThat(job.option("absent", 5, 1, 9)).isEqualTo(5);
    assertThat(job.option("low", 5, 1, 9)).isEqualTo(1);
    assertThat(job.option("high", 5, 1, 9)).isEqualTo(9);
    assertThatThrownBy(() -> job.option("over", 5, 1, 9)).isInstanceOf(StepFailedException.class);
    assertThatThrownBy(() -> job.option("low", 5, 2, 9)).isInstanceOf(StepFailedException.class);
    assertThatThrownBy(() -> job.option("text", 5, 1, 9)).isInstanceOf(StepFailedException.class);
  }

  @Test
  void namesTheJobOfSource() {
    SourceName source = new SourceName("github-issues");
    assertThat(JobName.of(source).value()).isEqualTo("extract-github-issues");
    assertThat(JobName.of(source).source()).contains(source);
    assertThat(NAME.source()).isEmpty();
    assertThatThrownBy(() -> new JobName("Daily Orders"))
        .isInstanceOf(InvalidRequestException.class);
    String longest = "a".repeat(71);
    assertThat(new JobName(longest).value()).isEqualTo(longest);
    assertThatThrownBy(() -> new JobName(longest + "a"))
        .isInstanceOf(InvalidRequestException.class);
  }

  @Test
  void boundsBackfills() {
    LocalDate day = LocalDate.of(2026, 11, 1);
    assertThat(new DateRange(day, day).to()).isEqualTo(day);
    assertThat(new DateRange(day, day.plusDays(3660)).from()).isEqualTo(day);
    assertThatThrownBy(() -> new DateRange(day, day.minusDays(1)))
        .isInstanceOf(InvalidRequestException.class);
    assertThatThrownBy(() -> new DateRange(day, day.plusDays(3661)))
        .isInstanceOf(InvalidRequestException.class);
  }
}
