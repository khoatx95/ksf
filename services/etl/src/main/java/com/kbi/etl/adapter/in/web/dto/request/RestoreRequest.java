package com.kbi.etl.adapter.in.web.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Which version of a table is brought back. */
public record RestoreRequest(@NotNull @Min(0) Long version) {}
