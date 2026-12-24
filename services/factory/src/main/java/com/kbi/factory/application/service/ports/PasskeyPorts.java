package com.kbi.factory.application.service.ports;

import com.kbi.factory.application.port.out.ContentDigester;
import com.kbi.factory.application.port.out.PasskeyStore;
import com.kbi.factory.application.port.out.PasskeyVerifier;

/** What the passkey use cases store and verify. */
public record PasskeyPorts(
    PasskeyStore store, PasskeyVerifier verifier, ContentDigester digester) {}
