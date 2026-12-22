package com.kbi.factory.adapter.in.web.dto.response;

import java.time.Instant;

/** One entry of a run's history. */
public record RunTransitionResponse(
    long number, String from, String event, String to, String actor, Instant occurredAt) {}
