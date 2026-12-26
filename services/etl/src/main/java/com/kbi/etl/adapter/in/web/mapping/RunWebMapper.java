package com.kbi.etl.adapter.in.web.mapping;

import com.kbi.etl.adapter.in.web.dto.response.RunDetailsResponse;
import com.kbi.etl.adapter.in.web.dto.response.RunResponse;
import com.kbi.etl.adapter.in.web.dto.response.RunTransitionResponse;
import com.kbi.etl.application.model.result.RunDetails;
import com.kbi.etl.domain.model.DateRange;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunProgress;

/** Shows runs as the API does. */
public final class RunWebMapper {

  private RunWebMapper() {}

  /** One run. */
  public static RunResponse toResponse(Run run) {
    DateRange range = run.range();
    RunProgress progress = run.progress();
    return new RunResponse(
        run.id(),
        run.job().value(),
        run.definitionVersion(),
        run.trigger(),
        range == null ? null : range.from(),
        range == null ? null : range.to(),
        run.state(),
        progress.committedSteps(),
        progress.attempts(),
        progress.failure(),
        run.scheduledFor(),
        run.createdAt(),
        run.startedAt(),
        run.finishedAt());
  }

  /** One run with its history. */
  public static RunDetailsResponse toResponse(RunDetails details) {
    return new RunDetailsResponse(
        toResponse(details.run()),
        details.history().stream()
            .map(entry ->
                new RunTransitionResponse(
                    entry.from(),
                    entry.event(),
                    entry.to(),
                    entry.actor(),
                    entry.note(),
                    entry.at()))
            .toList());
  }
}
