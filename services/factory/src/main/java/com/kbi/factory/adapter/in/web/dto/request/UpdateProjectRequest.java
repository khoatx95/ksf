package com.kbi.factory.adapter.in.web.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** The body that changes the settings. */
public record UpdateProjectRequest(
    @NotNull @PositiveOrZero Long version, @NotNull Boolean requiresSecondApprover) {}
