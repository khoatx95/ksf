package com.kbi.factory.adapter.in.web.dto.request;

import com.kbi.factory.domain.model.Member;
import com.kbi.factory.domain.model.ProjectRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;

/** One member and their roles. */
public record MemberRequest(
    @NotBlank @Size(max = Member.MAX_SUBJECT_LENGTH) String subject,
    @NotEmpty Set<@NotNull ProjectRole> roles) {}
