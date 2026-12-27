package com.kbi.etl.adapter.in.web.dto.response;

import java.util.List;

/** What the page of the live boards needs before anybody has signed in. */
public record BoardSettingsResponse(String issuer, String clientId, List<String> datasets) {}
