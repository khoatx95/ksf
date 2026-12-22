package com.kbi.factory.adapter.in.web.mapping;

import com.kbi.factory.adapter.in.web.dto.request.CreateProjectRequest;
import com.kbi.factory.adapter.in.web.dto.request.MemberRequest;
import com.kbi.factory.adapter.in.web.dto.request.SetMembersRequest;
import com.kbi.factory.adapter.in.web.dto.request.UpdateProjectRequest;
import com.kbi.factory.adapter.in.web.dto.response.MemberResponse;
import com.kbi.factory.adapter.in.web.dto.response.ProjectPageResponse;
import com.kbi.factory.adapter.in.web.dto.response.ProjectResponse;
import com.kbi.factory.adapter.in.web.dto.response.ProjectSummaryResponse;
import com.kbi.factory.application.model.command.CreateProjectCommand;
import com.kbi.factory.application.model.command.SetProjectMembersCommand;
import com.kbi.factory.application.model.command.UpdateProjectSettingsCommand;
import com.kbi.factory.application.model.result.ProjectPage;
import com.kbi.factory.domain.model.Member;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.ProjectName;
import java.util.List;
import java.util.UUID;

/** Maps validated request bodies to commands and results to response bodies. */
public final class ProjectWebMapper {

  private ProjectWebMapper() {}

  /** The command a request body asks for. */
  public static CreateProjectCommand toCommand(CreateProjectRequest request) {
    return new CreateProjectCommand(
        new ProjectName(request.name()), Boolean.TRUE.equals(request.requiresSecondApprover()));
  }

  /** The command a request body asks for. */
  public static UpdateProjectSettingsCommand toCommand(UUID id, UpdateProjectRequest request) {
    return new UpdateProjectSettingsCommand(
        new ProjectId(id), request.version(), request.requiresSecondApprover());
  }

  /** The command a request body asks for. */
  public static SetProjectMembersCommand toCommand(UUID id, SetMembersRequest request) {
    List<Member> members = request.members().stream().map(ProjectWebMapper::toMember).toList();
    return new SetProjectMembersCommand(new ProjectId(id), request.version(), members);
  }

  /** The response body of a result. */
  public static ProjectResponse toResponse(Project project) {
    return new ProjectResponse(
        project.id().value(),
        project.name().value(),
        project.requiresSecondApprover(),
        project.version(),
        project.members().stream()
            .map(member ->
                new MemberResponse(member.subject(), member.roles().stream().sorted().toList()))
            .toList());
  }

  /** The response body of a result. */
  public static ProjectPageResponse toResponse(ProjectPage page) {
    String next = page.nextAfterName();
    return new ProjectPageResponse(
        page.items().stream()
            .map(item ->
                new ProjectSummaryResponse(
                    item.id().value(), item.name().value(), item.requiresSecondApprover()))
            .toList(),
        next == null ? null : CursorCodec.encode(next));
  }

  private static Member toMember(MemberRequest member) {
    return new Member(member.subject(), member.roles());
  }
}
