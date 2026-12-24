package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.Content;

/** A credential whose registration was verified. */
public record VerifiedCredential(Content credentialId, Content publicKey, long signCount) {}
