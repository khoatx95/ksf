package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Publication;
import com.kbi.factory.domain.model.RepositoryName;
import com.kbi.factory.domain.model.RunId;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** When each open pull request is looked at, and what the look found beside the run's state. */
public interface PublicationWatch {

  /**
   * The publications of unfinished runs that have a pull request and were either marked since the
   * last look or last looked at before {@code staleBefore}; the longest waiting first.
   */
  List<Publication> due(Instant staleBefore, int limit);

  /** Marks the publications of the repository to be looked at soon. */
  void markDue(RepositoryName repository, Instant now);

  /** Notes a look. */
  void looked(RunId runId, Instant now);

  /** Notes the commit that the team has to review, or that there is none any more. */
  void unreviewed(RunId runId, @Nullable String commit, @Nullable AuditEvent event);
}
