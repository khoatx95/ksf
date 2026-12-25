package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.CheckFailure;
import com.kbi.factory.domain.model.RunId;
import java.time.Instant;
import java.util.List;

/** The failures of CI checks on the commits the factory published. */
public interface CheckFailureStore {

  /** The known failures of the run's commit. */
  List<CheckFailure> on(RunId runId, String commit);

  /** Adds a failure that is not known yet. */
  void add(CheckFailure failure, Instant now);

  /** Notes that nothing is left to ask for the check on the commit, with the audit event. */
  void rerunAsked(RunId runId, String commit, String check, AuditEvent event);
}
