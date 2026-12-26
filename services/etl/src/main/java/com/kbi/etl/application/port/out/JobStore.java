package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.JobDefinition;
import com.kbi.etl.domain.model.JobName;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** Every job: those of the sources and those that administrators define. */
public interface JobStore {

  /** The job in its current version. */
  Optional<JobDefinition> find(JobName name);

  /** One version of a job. */
  Optional<JobDefinition> findVersion(JobName name, int version);

  /** At most {@code limit} jobs in name order, after the name. */
  List<JobDefinition> list(int limit, @Nullable String after);

  /** Adds a version of a job that administrators define; refused when it is not the next one. */
  void save(JobDefinition definition, AuditEvent event);
}
