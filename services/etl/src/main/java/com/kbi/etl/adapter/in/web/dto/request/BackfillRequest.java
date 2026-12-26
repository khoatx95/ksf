package com.kbi.etl.adapter.in.web.dto.request;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/** The first and the last day to read again. */
public record BackfillRequest(@NotNull LocalDate from, @NotNull LocalDate to) {}
