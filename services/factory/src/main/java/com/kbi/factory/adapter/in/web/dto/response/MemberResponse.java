package com.kbi.factory.adapter.in.web.dto.response;

import com.kbi.factory.domain.model.ProjectRole;
import java.util.List;

/** One member and their roles. */
public record MemberResponse(String subject, List<ProjectRole> roles) {}
