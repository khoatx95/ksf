package com.kbi.etl.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kbi.etl.domain.model.Classification;
import com.kbi.etl.domain.model.SourceType;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** The definition of a source; a credential is only ever a path. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SourceDefinitionResponse(
    SourceType type,
    @Nullable String endpoint,
    String dataset,
    @Nullable String schedule,
    String owner,
    @Nullable String orderingKey,
    Classification classification,
    @Nullable String credentialPath,
    Map<String, String> options,
    boolean enabled) {}
