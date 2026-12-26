package com.kbi.etl.application.port.in;

import com.kbi.etl.application.model.result.Subscription;
import com.kbi.etl.domain.model.SourceName;
import java.util.List;

/** Takes messages of a broker that a source publishes to (PRD-018 FR-003). */
public interface ReceiveMessageUseCase {

  /** What to subscribe to now; a source that cannot be used at the moment is left out. */
  List<Subscription> subscriptions();

  /** Stores a message; when the method returns, it is durable and may be acknowledged. */
  void receive(SourceName source, String body);

  /** Counts a message that can never be stored. */
  void refuse(SourceName source, String reason);
}
