package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.Content;
import java.util.List;
import java.util.UUID;

/** What the console needs to create a credential. */
public record PasskeyRegistrationOptions(
    UUID challengeId,
    Content challenge,
    String relyingPartyId,
    Content userHandle,
    List<Content> excluded) {

  /** Keeps its own copy of the list. */
  public PasskeyRegistrationOptions {
    excluded = List.copyOf(excluded);
  }
}
