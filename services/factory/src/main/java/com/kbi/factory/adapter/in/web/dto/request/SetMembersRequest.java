package com.kbi.factory.adapter.in.web.dto.request;

import com.kbi.factory.domain.model.Project;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;

/** The body that replaces the members. */
public record SetMembersRequest(
    @NotNull @PositiveOrZero Long version,
    @NotEmpty @Size(max = Project.MAX_MEMBERS) List<@NotNull @Valid MemberRequest> members) {}
