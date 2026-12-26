package com.kbi.etl.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kbi.etl.domain.model.JobKind;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** A job in its current version. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record JobResponse(
    String name,
    int version,
    JobKind kind,
    @Nullable String schedule,
    List<String> dependsOn,
    Map<String, String> options,
    boolean enabled) {}
