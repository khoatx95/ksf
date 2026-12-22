package com.kbi.factory.adapter.in.web.controller;

import com.kbi.factory.adapter.in.web.dto.request.CreateProjectRequest;
import com.kbi.factory.adapter.in.web.dto.request.SetMembersRequest;
import com.kbi.factory.adapter.in.web.dto.request.UpdateProjectRequest;
import com.kbi.factory.adapter.in.web.dto.response.ProjectPageResponse;
import com.kbi.factory.adapter.in.web.dto.response.ProjectResponse;
import com.kbi.factory.adapter.in.web.mapping.CursorCodec;
import com.kbi.factory.adapter.in.web.mapping.ProjectWebMapper;
import com.kbi.factory.adapter.in.web.security.CallerResolver;
import com.kbi.factory.application.model.query.ListProjectsQuery;
import com.kbi.factory.application.port.in.CreateProjectUseCase;
import com.kbi.factory.application.port.in.GetProjectUseCase;
import com.kbi.factory.application.port.in.ListProjectsUseCase;
import com.kbi.factory.application.port.in.SetProjectMembersUseCase;
import com.kbi.factory.application.port.in.UpdateProjectSettingsUseCase;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The project API of PRD-001, present only when {@code factory.features.projects} is on. */
@RestController
@RequestMapping(path = "/v1/projects", produces = MediaType.APPLICATION_JSON_VALUE)
public class ProjectController {

  private final CreateProjectUseCase createProject;
  private final GetProjectUseCase getProject;
  private final ListProjectsUseCase listProjects;
  private final UpdateProjectSettingsUseCase updateSettings;
  private final SetProjectMembersUseCase setMembers;

  /** Serves the projects API with the use cases. */
  public ProjectController(
      CreateProjectUseCase createProject,
      GetProjectUseCase getProject,
      ListProjectsUseCase listProjects,
      UpdateProjectSettingsUseCase updateSettings,
      SetProjectMembersUseCase setMembers) {
    this.createProject = createProject;
    this.getProject = getProject;
    this.listProjects = listProjects;
    this.updateSettings = updateSettings;
    this.setMembers = setMembers;
  }

  /** POST /v1/projects. */
  @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<ProjectResponse> create(
      Authentication authentication, @Valid @RequestBody CreateProjectRequest request) {
    Project project =
        createProject.create(
            CallerResolver.resolve(authentication), ProjectWebMapper.toCommand(request));
    return ResponseEntity.created(URI.create("/v1/projects/" + project.id().value()))
        .body(ProjectWebMapper.toResponse(project));
  }

  /** GET /v1/projects. */
  @GetMapping
  public ProjectPageResponse list(
      Authentication authentication,
      @RequestParam(defaultValue = "" + ListProjectsQuery.DEFAULT_LIMIT)
          @Min(1)
          @Max(ListProjectsQuery.MAX_LIMIT)
          int limit,
      @RequestParam(required = false) @Size(min = 1, max = 600) @Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    String after =
        cursor == null
            ? null
            : CursorCodec.decode(cursor)
                .orElseThrow(
                    () -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid cursor"));
    return ProjectWebMapper.toResponse(
        listProjects.list(
            CallerResolver.resolve(authentication), new ListProjectsQuery(limit, after)));
  }

  /** GET /v1/projects/{projectId}. */
  @GetMapping("/{projectId}")
  public ProjectResponse get(Authentication authentication, @PathVariable UUID projectId) {
    return ProjectWebMapper.toResponse(
        getProject.get(CallerResolver.resolve(authentication), new ProjectId(projectId)));
  }

  /** PATCH /v1/projects/{projectId}. */
  @PatchMapping(path = "/{projectId}", consumes = MediaType.APPLICATION_JSON_VALUE)
  public ProjectResponse update(
      Authentication authentication,
      @PathVariable UUID projectId,
      @Valid @RequestBody UpdateProjectRequest request) {
    return ProjectWebMapper.toResponse(
        updateSettings.updateSettings(
            CallerResolver.resolve(authentication),
            ProjectWebMapper.toCommand(projectId, request)));
  }

  /** PUT /v1/projects/{projectId}/members. */
  @PutMapping(path = "/{projectId}/members", consumes = MediaType.APPLICATION_JSON_VALUE)
  public ProjectResponse replaceMembers(
      Authentication authentication,
      @PathVariable UUID projectId,
      @Valid @RequestBody SetMembersRequest request) {
    return ProjectWebMapper.toResponse(
        setMembers.setMembers(
            CallerResolver.resolve(authentication),
            ProjectWebMapper.toCommand(projectId, request)));
  }
}
