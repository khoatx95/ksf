package com.kbi.factory.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A page of the caller's passkeys. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PasskeyPageResponse(List<PasskeyResponse> items, @Nullable String nextCursor) {}
