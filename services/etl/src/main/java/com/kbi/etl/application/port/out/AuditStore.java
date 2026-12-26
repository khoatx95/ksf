package com.kbi.etl.application.port.out;

import com.kbi.etl.domain.model.AuditEvent;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** The append-only audit trail. */
public interface AuditStore {

  /** Adds the event of a change that has no store of its own. */
  void append(AuditEvent event);

  /** The events before the position {@code before}, newest first. */
  List<AuditEvent> list(int limit, @Nullable String before);

  /** The position of an event in the trail. */
  String position(AuditEvent event);
}
