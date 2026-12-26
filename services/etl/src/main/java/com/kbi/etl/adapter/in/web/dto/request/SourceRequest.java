package com.kbi.etl.adapter.in.web.dto.request;

import com.kbi.etl.domain.model.Classification;
import com.kbi.etl.domain.model.SourceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** The definition of a source, to register or to change it. */
public record SourceRequest(
    @NotNull SourceType type,
    @Size(max = 2000) @Nullable String endpoint,
    @NotBlank @Size(max = 63) String dataset,
    @Size(max = 100) @Nullable String schedule,
    @NotBlank @Size(max = 255) String owner,
    @Size(min = 1, max = 200) @Nullable String orderingKey,
    @NotNull Classification classification,
    @Size(max = 200) @Nullable String credentialPath,
    @Nullable Map<@NotNull String, @NotNull @Size(max = 2000) String> options,
    @NotNull Boolean enabled) {}
