package com.kbi.factory.adapter.in.web.dto.response;

import java.util.List;
import java.util.UUID;

/** What the browser needs to create a credential; binary values are base64url. */
public record PasskeyOptionsResponse(
    UUID challengeId,
    String challenge,
    String relyingPartyId,
    String userId,
    List<String> excludedCredentialIds) {}
