package com.kbi.factory.adapter.in.web.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The alarm to clear, and why it is none. */
public record ClearAlarmRequest(
    @NotBlank @Size(max = 100) String alarmId, @NotBlank @Size(max = 4000) String reason) {}
