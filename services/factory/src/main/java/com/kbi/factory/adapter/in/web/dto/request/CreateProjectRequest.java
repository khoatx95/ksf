package com.kbi.factory.adapter.in.web.dto.request;

import com.kbi.factory.domain.model.ProjectName;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.jspecify.annotations.Nullable;

/** The body that creates a project. */
public record CreateProjectRequest(
    @NotNull @Pattern(regexp = ProjectName.PATTERN) String name,
    @Nullable Boolean requiresSecondApprover) {}
