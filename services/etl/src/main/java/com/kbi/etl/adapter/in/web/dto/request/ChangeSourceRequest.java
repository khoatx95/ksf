package com.kbi.etl.adapter.in.web.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Body of PUT /v1/sources/{name}: the version that was read and the whole new definition. */
public record ChangeSourceRequest(
    @NotNull @Min(1) Integer version, @NotNull @Valid SourceRequest definition) {}
