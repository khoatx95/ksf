package com.kbi.factory.application.service;

import com.kbi.factory.domain.model.MainSnapshot;
import com.kbi.factory.domain.model.Run;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** What a run does with {@code main} of its project's repository (PRD-014). */
public interface ProductMain {

  /** Without {@code factory.features.brownfield}: a run takes nothing from {@code main}. */
  ProductMain NONE =
      new ProductMain() {
        @Override
        public Optional<String> prepare(Run run) {
          return Optional.empty();
        }

        @Override
        public Start start(Run run) {
          return new Start(null, null);
        }
      };

  /**
   * Brings a run that an agent is about to take up to date with {@code main}. Returns why the run
   * has to pause instead; empty when the agent may take it.
   */
  Optional<String> prepare(Run run);

  /** What a run about to be scaffolded starts from. */
  Start start(Run run);

  /**
   * What scaffolding starts from.
   *
   * @param product the product on {@code main} to change; null to start a new one
   * @param changed why the run has to pause instead; null when it need not
   */
  record Start(@Nullable MainSnapshot product, @Nullable String changed) {}
}
