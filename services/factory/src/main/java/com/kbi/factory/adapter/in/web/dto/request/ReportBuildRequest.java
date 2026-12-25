package com.kbi.factory.adapter.in.web.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/** The sandbox runner's verdict on one build. */
public record ReportBuildRequest(
    @NotNull @Pattern(regexp = "PASSED|FAILED|LIBRARY_MISSING|OUTAGE") String outcome,
    @NotNull @Size(max = 100) List<@NotNull @Size(max = 1000) String> errors,
    @NotNull @Size(max = 100) List<@NotNull @Size(max = 300) String> missingLibraries,
    @NotNull @Size(max = 1048576) String log) {}
