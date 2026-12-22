package com.kbi.factory.adapter.in.web.dto.response;

import java.util.List;
import java.util.UUID;

/** A project with its members. */
public record ProjectResponse(
    UUID id,
    String name,
    boolean requiresSecondApprover,
    long version,
    List<MemberResponse> members) {}
