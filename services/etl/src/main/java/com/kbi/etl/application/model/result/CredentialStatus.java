package com.kbi.etl.application.model.result;

import java.time.Instant;

/** Whether Vault holds the credential of a source, and which version of it is in use. */
public record CredentialStatus(int version, Instant readAt) {}
