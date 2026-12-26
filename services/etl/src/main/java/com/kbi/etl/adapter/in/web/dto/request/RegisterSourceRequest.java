package com.kbi.etl.adapter.in.web.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Body of POST /v1/sources. */
public record RegisterSourceRequest(
    @NotBlank @Size(max = 63) String name, @NotNull @Valid SourceRequest definition) {}
