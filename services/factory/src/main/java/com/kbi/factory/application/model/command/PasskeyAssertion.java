package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.Content;

/** What an authenticator answers when it signs a challenge. */
public record PasskeyAssertion(
    Content credentialId, Content clientDataJson, Content authenticatorData, Content signature) {}
