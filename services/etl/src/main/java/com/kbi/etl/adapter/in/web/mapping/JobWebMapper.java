package com.kbi.etl.adapter.in.web.mapping;

import com.kbi.etl.adapter.in.web.dto.request.SaveJobRequest;
import com.kbi.etl.adapter.in.web.dto.response.CursorResponse;
import com.kbi.etl.adapter.in.web.dto.response.JobResponse;
import com.kbi.etl.domain.model.Cursor;
import com.kbi.etl.domain.model.JobDefinition;
import com.kbi.etl.domain.model.JobName;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Maps jobs and cursors between the API and the use cases. */
public final class JobWebMapper {

  private JobWebMapper() {}

  /** The next version of the job; refused when it breaks a rule. */
  public static JobDefinition toDefinition(String name, SaveJobRequest request) {
    return new JobDefinition(
        new JobName(name),
        request.version() + 1,
        request.kind(),
        request.schedule(),
        Objects.requireNonNullElse(request.dependsOn(), List.<String>of()).stream()
            .map(JobName::new)
            .toList(),
        Objects.requireNonNullElse(request.options(), Map.of()),
        request.enabled());
  }

  /** The job as the API shows it. */
  public static JobResponse toResponse(JobDefinition job) {
    return new JobResponse(
        job.name().value(),
        job.version(),
        job.kind(),
        job.schedule(),
        job.dependsOn().stream().map(JobName::value).toList(),
        job.options(),
        job.enabled());
  }

  /** The cursor as the API shows it. */
  public static CursorResponse toResponse(Cursor cursor) {
    return new CursorResponse(cursor.position(), cursor.changedAt(), cursor.changedBy());
  }
}
