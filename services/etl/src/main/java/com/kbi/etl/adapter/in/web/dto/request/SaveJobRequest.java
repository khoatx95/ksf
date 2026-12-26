package com.kbi.etl.adapter.in.web.dto.request;

import com.kbi.etl.domain.model.JobKind;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** The whole definition of a job and the version that was read; 0 creates the job. */
public record SaveJobRequest(
    @NotNull @Min(0) Integer version,
    @NotNull JobKind kind,
    @Size(max = 100) @Nullable String schedule,
    @Size(max = 20) @Nullable List<@NotNull @Size(max = 71) String> dependsOn,
    @Size(max = 40) @Nullable Map<@NotNull String, @NotNull @Size(max = 2000) String> options,
    @NotNull Boolean enabled) {}
