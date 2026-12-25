package com.kbi.factory.application.port.in;

import com.kbi.factory.domain.model.RepositoryName;
import org.jspecify.annotations.Nullable;

/**
 * Takes word from the Git host that something happened (PRD-013). It never starts a run and takes
 * nothing as fact: it only has the factory look at the repository's pull requests again.
 */
public interface ReceiveWebhookUseCase {

  /** Whether the signature is the Git host's; a request that is not is counted and refused. */
  boolean accepts(byte[] body, @Nullable String signature);

  /** A webhook that was accepted; {@code repository} is null when it names none. */
  void received(@Nullable RepositoryName repository);
}
