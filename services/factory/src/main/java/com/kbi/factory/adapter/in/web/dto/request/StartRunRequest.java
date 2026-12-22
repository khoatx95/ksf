package com.kbi.factory.adapter.in.web.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** The body that starts a run from a stored input version. */
public record StartRunRequest(@NotNull @Min(1) Integer inputVersion) {}
