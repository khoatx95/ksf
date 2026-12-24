package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.Content;
import java.util.List;
import java.util.UUID;

/** What the console needs to have a decision signed. */
public record DecisionOptions(
    UUID challengeId, Content challenge, String relyingPartyId, List<Content> allowed) {

  /** Keeps its own copy of the list. */
  public DecisionOptions {
    allowed = List.copyOf(allowed);
  }
}
