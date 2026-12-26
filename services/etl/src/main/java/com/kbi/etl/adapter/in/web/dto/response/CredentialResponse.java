package com.kbi.etl.adapter.in.web.dto.response;

import java.time.Instant;

/** Which version of a source's credential is in use, never the credential. */
public record CredentialResponse(int version, Instant readAt) {}
