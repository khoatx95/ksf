package com.kbi.etl.adapter.in.web.dto.response;

import java.util.List;

/** A run with its history, oldest first. */
public record RunDetailsResponse(RunResponse run, List<RunTransitionResponse> history) {}
