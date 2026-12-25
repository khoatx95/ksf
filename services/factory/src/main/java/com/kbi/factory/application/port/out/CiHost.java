package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.result.CheckResult;
import com.kbi.factory.application.model.result.RerunOutcome;
import com.kbi.factory.domain.model.RepositoryName;
import java.util.List;

/** The CI checks of the Git host's commits. The factory runs none; it reads and reruns them. */
public interface CiHost {

  /** Every run of a check on the commit that failed, earlier runs of rerun checks included. */
  List<CheckResult> failed(RepositoryName repository, String commit);

  /** Asks the host to run again what the key names. */
  RerunOutcome rerun(RepositoryName repository, String rerunKey);
}
