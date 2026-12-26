package com.kbi.etl.adapter.in.web.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** A GraphQL query as the specification of GraphQL over HTTP has it. */
public record GraphQlRequest(
    @NotBlank @Size(max = 20_000) String query,
    @Size(max = 200) @Nullable String operationName,
    @Nullable Map<String, @Nullable Object> variables,
    @Nullable Map<String, @Nullable Object> extensions) {}
