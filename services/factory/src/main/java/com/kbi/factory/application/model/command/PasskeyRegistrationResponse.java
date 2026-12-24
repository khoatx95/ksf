package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.Content;

/** What an authenticator answers when it creates a credential. */
public record PasskeyRegistrationResponse(
    Content credentialId, Content clientDataJson, Content attestationObject) {}
