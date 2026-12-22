package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.ProjectId;

/** The wish to store a new version of a project's input. */
public record SubmitInputCommand(ProjectId projectId, Content content) {}
