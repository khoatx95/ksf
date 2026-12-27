package com.kbi.etl.application.port.out;

import com.kbi.etl.application.model.result.ShareState;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.Share;
import java.time.Instant;
import java.util.List;

/** Remembers which shares were applied, so that one whose file is gone can be ended. */
public interface ShareStore {

  /** All shares that ever were, by name. */
  List<ShareState> list();

  /** Adds a share or takes over changes of its file; a revoked one stays revoked. */
  void save(Share share, Instant now);

  /** Ends a share with the audit event; false when it was revoked before. */
  boolean revoke(String name, AuditEvent event);
}
