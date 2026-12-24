package com.kbi.factory.adapter.in.web.dto.response;

import java.util.List;
import java.util.UUID;

/** What the browser needs to have a decision signed; binary values are base64url. */
public record DecisionOptionsResponse(
    UUID challengeId, String challenge, String relyingPartyId, List<String> allowedCredentialIds) {}
