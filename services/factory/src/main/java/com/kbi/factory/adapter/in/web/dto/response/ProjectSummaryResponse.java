package com.kbi.factory.adapter.in.web.dto.response;

import java.util.UUID;

/** A project as a list shows it. */
public record ProjectSummaryResponse(UUID id, String name, boolean requiresSecondApprover) {}
