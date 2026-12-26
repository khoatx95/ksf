package com.kbi.etl.adapter.in.web.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/** One dead letter with the text of its event; absent when the event is no text. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DeadLetterDetailsResponse(DeadLetterResponse letter, @Nullable String event) {}
